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

// 进程启动即初始化数据库连接池：wsTicketService/sessionService 直接使用 getDb()，
// 而 pool 是懒初始化的——若不在此显式初始化，冷启动窗口内首个 ?ticket= 象棋连接
// 会拿到 null 抛 TypeError，经 fire-and-forget 的 handleChessConnection 成为
// unhandledRejection 崩掉进程（与 socketio-server.js 同类问题，同法修复）
require('./database/pool').initDatabase();

const WS_PORT = Number(process.env.WS_PORT || 9091);
const WS_HOST = process.env.WS_HOST || '127.0.0.1';
// 绑定地址与连接地址分离：容器部署时 ws 服务需 bind 0.0.0.0 才能被 http 容器
// 经 docker 网络访问，而 WS_HOST 仍表示 http 侧"连接目标"（服务名）。
// 默认回落到 WS_HOST，保持裸机（127.0.0.1）行为不变。
const WS_BIND_HOST = process.env.WS_BIND_HOST || WS_HOST;

const server = http.createServer((req, res) => {
  // 本进程只服务 WebSocket upgrade；普通 HTTP 请求返回 426
  res.writeHead(426, { 'Content-Type': 'application/json' });
  res.end(JSON.stringify({ success: false, message: 'WS-only endpoint' }));
});

// maxPayload 默认 100MiB，单帧即可打爆内存；64KB 足够象棋协议消息
const wss = new WebSocket.Server({ noServer: true, maxPayload: 64 * 1024 });

server.on('upgrade', (req, socket, head) => {
  // 畸形 URL（恶意/异常请求行）会让 new URL 抛 TypeError，未捕获会崩掉整个 WS 进程
  let url;
  try {
    url = new URL(req.url, `http://${req.headers.host}`);
  } catch (err) {
    socket.write('HTTP/1.1 400 Bad Request\r\n\r\n');
    socket.destroy();
    return;
  }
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

server.listen(WS_PORT, WS_BIND_HOST, () => {
  console.log(`♟️  Chess WS 进程已启动: bind=${WS_BIND_HOST}:${WS_PORT} path=/ws/chess/{roomId}`);
});

process.on('SIGTERM', () => {
  console.log('WS 收到 SIGTERM，关闭中...');
  wss.clients.forEach((c) => c.close(1001, 'server restart'));
  server.close(() => process.exit(0));
  setTimeout(() => process.exit(0), 3000).unref();
});
process.on('SIGINT', () => process.exit(0));
