const express = require('express');
const cors = require('cors');
const helmet = require('helmet');
const morgan = require('morgan');
const http = require('http');
const net = require('net');
require('dotenv').config();

const { testConnection } = require('./database/pool');

// 导入路由
const authRoutes = require('./routes/auth');
const healthRoutes = require('./routes/health');
const socialRoutes = require('./routes/social');
const gameRoutes = require('./routes/game');
const moduleRoutes = require('./routes/modules');
const chatRoutes = require('./routes/chat');
const exportRoutes = require('./routes/export');
const pointsRoutes = require('./routes/points');
const adminRoutes = require('./routes/admin');
const messagesRoutes = require('./routes/messages');
const downloadRoutes = require('./routes/download');

const app = express();
const PORT = process.env.PORT || 3000;

// 信任第一跳反向代理（nginx）：req.ip 取代理追加的真实客户端 IP，
// 防止客户端伪造 X-Forwarded-For 首段绕过 IP 限速/拉黑
app.set('trust proxy', 1);

// 中间件
app.use(helmet()); // 安全头

// 跨域：默认拒绝浏览器跨域（原生 App/curl 不带 Origin，不受影响）；
// 需要放行特定 Web 来源时用 CORS_ALLOWED_ORIGINS 逗号分隔配置
const corsAllowedOrigins = (process.env.CORS_ALLOWED_ORIGINS || '')
  .split(',')
  .map((s) => s.trim())
  .filter(Boolean);
app.use(cors({
  origin(origin, cb) {
    if (!origin) return cb(null, true); // 非浏览器客户端
    if (corsAllowedOrigins.includes(origin)) return cb(null, true);
    return cb(new Error('CORS not allowed'));
  }
}));

// 日志：生产用精简 combined；WS 隧道/Socket.IO 握手 URL 可能带 token，跳过不记
app.use(morgan(process.env.NODE_ENV === 'production' ? 'combined' : 'dev', {
  skip: (req) => req.url.startsWith('/ws') || req.url.startsWith('/socket.io')
}));
// 掼蛋/24点 socket.io：房间状态是进程内内存，已拆到独立进程（socketio-server.js）。
// HTTP 轮询请求代理转发到本机 socket.io 端口（与 /ws/* 隧道同理），
// App 端仍连 http://host:PORT（path=/socket.io），零改动。
// 注意：必须用 http.request 解析上游响应（状态行/头/体分离），
// 不能把原始字节直接 pipe 给 res，否则响应被双层包裹导致客户端解析失败。
// 必须注册在 express.json/urlencoded 之前：否则 POST 报文体被解析器消费，
// 隧道 pipe 到的是空流，socket.io 命名空间连接会永久挂起。
const SIO_PORT = Number(process.env.SOCKETIO_PORT || 9092);
const SIO_HOST = process.env.SOCKETIO_HOST || '127.0.0.1';
app.use('/socket.io', (req, res) => {
  const proxyReq = http.request({
    host: SIO_HOST,
    port: SIO_PORT,
    method: req.method,
    path: req.originalUrl,
    headers: req.headers,
  }, (proxyRes) => {
    res.writeHead(proxyRes.statusCode, proxyRes.headers);
    proxyRes.pipe(res);
  });
  proxyReq.on('error', () => {
    if (!res.headersSent) res.status(502).end();
    else res.destroy();
  });
  req.pipe(proxyReq); // POST 轮询携带的报文
});

app.use(express.json()); // JSON 解析
app.use(express.urlencoded({ extended: true })); // URL 编码解析

// 健康检查端点
app.get('/health', (req, res) => {
  res.json({
    success: true,
    message: 'HealthMe API is running',
    timestamp: new Date().toISOString()
  });
});

// API 版本前缀
const API_PREFIX = `/api/${process.env.API_VERSION || 'v1'}`;

// 注册路由
app.use(`${API_PREFIX}/auth`, authRoutes);
app.use(`${API_PREFIX}/health`, healthRoutes);
app.use(`${API_PREFIX}/social`, socialRoutes);
app.use(`${API_PREFIX}/game`, gameRoutes);
app.use(`${API_PREFIX}/modules`, moduleRoutes);
app.use(`${API_PREFIX}/chat`, chatRoutes);
app.use(`${API_PREFIX}/export`, exportRoutes);
app.use(`${API_PREFIX}/points`, pointsRoutes);
app.use(`${API_PREFIX}/admin`, adminRoutes);
app.use(`${API_PREFIX}/messages`, messagesRoutes);
app.use(`${API_PREFIX}/download`, downloadRoutes);

// 管理后台 Web 静态页（页面本身无敏感数据，所有数据走需 JWT 的 /api/v1/admin/*）
// 保留 CSP 但去掉 upgrade-insecure-requests：LAN 内 http 访问下该指令会把
// 同源 http 的 API 调用升级到 https 而失败；脚本/样式均为本站可控静态文件。
const path = require('path');
app.use('/admin-web', helmet({
  contentSecurityPolicy: {
    directives: {
      ...helmet.contentSecurityPolicy.getDefaultDirectives(),
      'upgrade-insecure-requests': null,
    },
  },
}), express.static(path.join(__dirname, '../admin-web')));

// 404 处理
app.use((req, res) => {
  res.status(404).json({
    success: false,
    message: '接口不存在'
  });
});

// 错误处理中间件
app.use((err, req, res, next) => {
  console.error('服务器错误:', err);
  
  // 开发环境返回详细错误信息
  if (process.env.NODE_ENV === 'development') {
    res.status(500).json({
      success: false,
      message: err.message,
      stack: err.stack
    });
  } else {
    // 生产环境返回通用错误信息
    res.status(500).json({
      success: false,
      message: '服务器内部错误'
    });
  }
});

// HTTP 服务器引用（供信号处理做真正的收尾关闭）
let httpServerRef = null;

// 启动服务器
async function startServer() {
  try {
    // 测试数据库连接
    const dbConnected = await testConnection();
    if (!dbConnected) {
      console.error('数据库连接失败，服务器无法启动');
      process.exit(1);
    }

    // 创建 HTTP 服务器
    const server = http.createServer(app);
    httpServerRef = server;

    // WebSocket 隧道：象棋房间状态是进程内内存，已拆到独立 WS 进程（ws-server.js）；
    // 掼蛋/24点走 socket.io 独立进程（socketio-server.js）。
    // 这里把 HTTP upgrade 原样转发到对应本机端口，App 端仍连 ws://host:PORT/...，零改动。
    const WS_PORT = Number(process.env.WS_PORT || 9091);
    const WS_HOST = process.env.WS_HOST || '127.0.0.1';
    server.on('upgrade', (req, clientSocket, head) => {
      if (!req.url) {
        clientSocket.destroy();
        return;
      }
      let upstreamPort = 0;
      let upstreamHost = WS_HOST;
      if (req.url.startsWith('/ws/')) upstreamPort = WS_PORT;
      else if (req.url.startsWith('/socket.io')) { upstreamPort = SIO_PORT; upstreamHost = SIO_HOST; }
      else {
        clientSocket.destroy();
        return;
      }
      let established = false;
      const upstream = net.connect(upstreamPort, upstreamHost, () => {
        established = true;
        upstream.setTimeout(0); // 连接已建立：取消空闲超时（WS 长连接可能长时间静默，如下棋思考）
        // 重建原始 HTTP 请求行 + 头部，转发给 WS 进程
        const lines = [`${req.method} ${req.url} HTTP/1.1`];
        for (let i = 0; i < req.rawHeaders.length; i += 2) {
          lines.push(`${req.rawHeaders[i]}: ${req.rawHeaders[i + 1]}`);
        }
        upstream.write(lines.join('\r\n') + '\r\n\r\n');
        if (head && head.length) upstream.write(head);
        // 握手完成后双向透传字节
        upstream.pipe(clientSocket);
        clientSocket.pipe(upstream);
      });
      // 关键：任一侧 error/close 都要同时销毁两侧 socket。
      // pipe() 只在源 end 时传播关闭，客户端被 RST（App 被杀/断网）时
      // clientSocket 是 destroy 而非 end，若不显式销毁 upstream，
      // WS 进程收不到 close → 象棋房间残留幽灵玩家、槽位永不释放。
      const cleanup = () => {
        clientSocket.destroy();
        upstream.destroy();
      };
      upstream.setTimeout(10000, () => {
        if (!established) cleanup(); // 仅握手挂起保护
      });
      upstream.on('error', cleanup);
      upstream.on('close', cleanup);
      clientSocket.on('error', cleanup);
      clientSocket.on('close', cleanup);
    });

    // 启动服务器
    server.listen(PORT, () => {
      console.log(`\n🚀 HealthMe 后端服务已启动`);
      console.log(`📍 服务器地址: http://localhost:${PORT}`);
      console.log(`🔌 WebSocket 地址: ws://localhost:${PORT}`);
      console.log(`🔌 API 版本: ${API_PREFIX}`);
      console.log(`🌍 环境: ${process.env.NODE_ENV || 'development'}\n`);
      
      console.log('📋 可用接口:');
      console.log(`  认证相关: ${API_PREFIX}/auth/*`);
      console.log(`  健康数据: ${API_PREFIX}/health/*`);
      console.log(`  社交功能: ${API_PREFIX}/social/*`);
      console.log(`  游戏记录: ${API_PREFIX}/game/*`);
      console.log(`  模块管理: ${API_PREFIX}/modules/*`);
      console.log(`  聊天消息: ${API_PREFIX}/chat/*`);
      console.log(`  数据导出: ${API_PREFIX}/export/*`);
      console.log(`  积分功能: ${API_PREFIX}/points/*`);
      console.log(`  WebSocket: ws://localhost:${PORT}/ws/chess/{roomId}（隧道转发至 ${WS_HOST}:${WS_PORT}）\n`);
    });
  } catch (error) {
    console.error('启动服务器失败:', error);
    process.exit(1);
  }
}

// 优雅关闭：先停止接收新连接并等待在途请求完成，5s 兜底强退（pm2/系统重启不再丢请求）
function gracefulExit(signal) {
  console.log(`收到 ${signal} 信号，正在关闭服务器...`);
  if (!httpServerRef) {
    process.exit(0);
    return;
  }
  httpServerRef.close(() => {
    console.log('HTTP 服务器已关闭');
    process.exit(0);
  });
  setTimeout(() => process.exit(0), 5000).unref();
}

process.on('SIGTERM', () => gracefulExit('SIGTERM'));
process.on('SIGINT', () => gracefulExit('SIGINT'));

// 启动服务器
startServer();

module.exports = app;
