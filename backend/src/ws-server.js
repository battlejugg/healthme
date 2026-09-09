/**
 * 象棋 WebSocket 独立进程
 *
 * 房间状态是进程内内存（Map），必须单实例承载，因此从 HTTP 服务中拆出：
 * - 仅监听 127.0.0.1:WS_PORT，由 HTTP 层把 /ws/* 的 upgrade 隧道转发进来
 *   （App 端仍连 ws://host:9090/ws/chess/{roomId}，零改动）
 * - 这样 HTTP 可以多进程 cluster 扩容，而房间始终收敛在这一个进程
 */

const http = require('http');
const WebSocket = require('ws');
require('dotenv').config();

const { handleChessConnection } = require('./websocket/chessHandler');

const WS_PORT = Number(process.env.WS_PORT || 9091);
const WS_HOST = process.env.WS_HOST || '127.0.0.1';

const server = http.createServer((req, res) => {
  // 本进程只服务 WebSocket upgrade；普通 HTTP 请求返回 426
  res.writeHead(426, { 'Content-Type': 'application/json' });
  res.end(JSON.stringify({ success: false, message: 'WS-only endpoint' }));
});

const wss = new WebSocket.Server({ noServer: true });

server.on('upgrade', (req, socket, head) => {
  const url = new URL(req.url, `http://${req.headers.host}`);
  const pathParts = url.pathname.split('/'); // /ws/chess/roomId -> ['', 'ws', 'chess', 'roomId']
  const gameType = pathParts[2];

  if (gameType !== 'chess') {
    socket.write('HTTP/1.1 404 Not Found\r\n\r\n');
    socket.destroy();
    return;
  }

  wss.handleUpgrade(req, socket, head, (ws) => {
    handleChessConnection(ws, req);
  });
});

server.listen(WS_PORT, WS_HOST, () => {
  console.log(`♟️  Chess WS 进程已启动: ws://${WS_HOST}:${WS_PORT}/ws/chess/{roomId}`);
});

process.on('SIGTERM', () => {
  console.log('WS 收到 SIGTERM，关闭中...');
  wss.clients.forEach((c) => c.close(1001, 'server restart'));
  server.close(() => process.exit(0));
  setTimeout(() => process.exit(0), 3000).unref();
});
process.on('SIGINT', () => process.exit(0));
