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

const app = express();
const PORT = process.env.PORT || 3000;

// 中间件
app.use(helmet()); // 安全头
app.use(cors()); // 跨域
app.use(morgan('dev')); // 日志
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

    // WebSocket 隧道：象棋房间状态是进程内内存，已拆到独立 WS 进程（ws-server.js）。
    // 这里把 /ws/* 的 HTTP upgrade 原样转发到本机 WS 端口，App 端仍连 ws://host:PORT/ws/...，零改动。
    const WS_PORT = Number(process.env.WS_PORT || 9091);
    const WS_HOST = process.env.WS_HOST || '127.0.0.1';
    server.on('upgrade', (req, clientSocket, head) => {
      if (!req.url || !req.url.startsWith('/ws/')) {
        clientSocket.destroy();
        return;
      }
      let established = false;
      const upstream = net.connect(WS_PORT, WS_HOST, () => {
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
      console.log(`  WebSocket: ws://localhost:${PORT}/ws/chess/{roomId}（隧道转发至 ${WS_HOST}:${WS_PORT}）\n`);
    });
  } catch (error) {
    console.error('启动服务器失败:', error);
    process.exit(1);
  }
}

// 优雅关闭
process.on('SIGTERM', () => {
  console.log('收到 SIGTERM 信号，正在关闭服务器...');
  process.exit(0);
});

process.on('SIGINT', () => {
  console.log('收到 SIGINT 信号，正在关闭服务器...');
  process.exit(0);
});

// 启动服务器
startServer();

module.exports = app;
