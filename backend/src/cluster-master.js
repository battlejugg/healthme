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

// Windows 关键：cluster.fork(env) 的参数是环境变量而非 fork 选项，windowsHide
// 实际取自 cluster.settings.windowsHide（Node 源码 internal/cluster/primary.js
// 的 createWorkerProcess）。默认 undefined → worker 被 Windows 分配新控制台，
// PM2 master 无控制台时每个 worker 弹一个 "node ...cluster-master.js" 黑框。
// 注意：worker 侧的 cluster 是 child 模块（无 settings），只能在 primary 分支设置。

const numWorkers = Number(process.env.HTTP_WORKERS) || Math.min(os.cpus().length, 4);

if (cluster.isPrimary) {
  cluster.settings.windowsHide = true; // 必须在首次 fork 前
  console.log(`🧩 HTTP cluster master pid=${process.pid} workers=${numWorkers}`);
  for (let i = 0; i < numWorkers; i++) cluster.fork();

  // 重启退避：防"fork 即崩"风暴（如端口冲突/DB 异常时 worker 秒退，
  // 无脑 1s 重启会 CPU 空转 + 日志爆量）。worker 存活超 60s 视为健康，重置退避。
  const birth = new Map(); // pid -> fork 时间
  let fastExits = 0; // 连续"秒退"次数（新 worker pid 每次不同，退避须全局计数而非按 pid）

  cluster.on('online', (worker) => {
    birth.set(worker.process.pid, Date.now());
  });

  // 优雅退出：docker stop / PM2 reload 发来的 SIGTERM 只到 master，
  // 必须显式转发给每个 worker（worker 自身有优雅退出逻辑），
  // 并停掉重启逻辑，否则 worker 被杀后会被当作异常退出重新 fork
  let shuttingDown = false;
  for (const sig of ['SIGTERM', 'SIGINT']) {
    process.on(sig, () => {
      if (shuttingDown) return;
      shuttingDown = true;
      const workers = Object.values(cluster.workers || {});
      console.log(`收到 ${sig}，转发给 ${workers.length} 个 worker 优雅退出`);
      for (const w of workers) w.process.kill('SIGTERM');
      // 兜底：15s 后仍未退出的 worker 强制回收，master 退出
      setTimeout(() => {
        for (const w of Object.values(cluster.workers || {})) w.process.kill('SIGKILL');
        process.exit(0);
      }, 15000);
    });
  }

  cluster.on('exit', (worker, code, signal) => {
    if (shuttingDown) return; // 关停期间的 worker 退出不视为故障
    const pid = worker.process.pid;
    const lifetime = Date.now() - (birth.get(pid) || 0);
    birth.delete(pid);

    let delay;
    if (lifetime < 60 * 1000) {
      fastExits += 1;
      delay = Math.min(1000 * 2 ** fastExits, 30 * 1000); // 2s→4s→8s…封顶 30s
      console.error(`worker ${pid} 存活 ${lifetime}ms 即退出 (code=${code} signal=${signal})，第 ${fastExits} 次快速失败，${delay / 1000}s 后重启`);
    } else {
      fastExits = 0;
      delay = 1000;
      console.error(`worker ${pid} 退出 (code=${code} signal=${signal})，1s 后重启`);
    }
    setTimeout(() => cluster.fork(), delay);
  });
} else {
  require('./app');
}
