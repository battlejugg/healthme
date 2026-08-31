const express = require('express');
const cors = require('cors');
const helmet = require('helmet');
const morgan = require('morgan');
const http = require('http');
const WebSocket = require('ws');
require('dotenv').config();

const { testConnection } = require('./database/pool');
const { handleChessConnection } = require('./websocket/chessHandler');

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

    // 创建 WebSocket 服务器
    const wss = new WebSocket.Server({ server });

    // WebSocket 连接处理
    wss.on('connection', (ws, req) => {
      const url = new URL(req.url, `http://${req.headers.host}`);
      const pathParts = url.pathname.split('/'); // /ws/chess/roomId -> ['', 'ws', 'chess', 'roomId']
      const gameType = pathParts[2]; // 获取 'chess'

      if (gameType === 'chess') {
        handleChessConnection(ws, req);
      } else {
        ws.send(JSON.stringify({ type: 'error', message: '不支持的游戏类型: ' + gameType }));
        ws.close();
      }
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
      console.log(`  WebSocket: ws://localhost:${PORT}/chess/{roomId}\n`);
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
