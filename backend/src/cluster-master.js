/**
 * HTTP 多进程入口（Node 原生 cluster）
 *
 * 为什么不用 PM2 cluster_mode：PM2 的 cluster 模式在 Windows 不支持，
 * 因此在单个 PM2 进程内跑 Node cluster，master 负责 fork/重启 worker。
 *
 * 端口：所有 worker 共享 PORT（9090），OS/master 分发连接。
 * WS：不 fork——象棋房间是进程内内存态，由 ws-server.js 单进程承载，
 *     worker 里的 HTTP upgrade 隧道统一转发过去（见 app.js）。
 */

const os = require('os');
const cluster = require('cluster');
require('dotenv').config();

const numWorkers = Number(process.env.HTTP_WORKERS) || Math.min(os.cpus().length, 4);

if (cluster.isPrimary) {
  console.log(`🧩 HTTP cluster master pid=${process.pid} workers=${numWorkers}`);
  for (let i = 0; i < numWorkers; i++) cluster.fork();

  cluster.on('exit', (worker, code, signal) => {
    console.error(`worker ${worker.process.pid} 退出 (code=${code} signal=${signal})，1s 后重启`);
    setTimeout(() => cluster.fork(), 1000);
  });
} else {
  require('./app');
}
