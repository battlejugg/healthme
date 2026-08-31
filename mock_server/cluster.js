/**
 * HealthMe 集群入口文件
 * 使用 Node.js cluster 模块实现多进程架构
 * 针对高并发优化
 */

const cluster = require('cluster');
const os = require('os');

// 优化：根据 CPU 核心数动态调整 worker 数量
// 对于 I/O 密集型应用，worker 数量可以等于 CPU 核心数
const numCPUs = os.cpus().length;
const numWorkers = Math.min(numCPUs, 8); // 最多 8 个 worker，避免上下文切换开销

// 内存优化配置
const MAX_OLD_SPACE_SIZE = process.env.MAX_OLD_SPACE_SIZE || '4096';
const MAX_SEMI_SPACE_SIZE = process.env.MAX_SEMI_SPACE_SIZE || '64';

if (cluster.isMaster) {
  console.log(`[Master] ========================================`);
  console.log(`[Master] HealthMe 集群启动`);
  console.log(`[Master] ========================================`);
  console.log(`[Master] CPU 核心数: ${numCPUs}`);
  console.log(`[Master] Worker 数量: ${numWorkers}`);
  console.log(`[Master] Master PID: ${process.pid}`);
  console.log(`[Master] Node.js 版本: ${process.version}`);
  console.log(`[Master] 内存限制: ${MAX_OLD_SPACE_SIZE}MB`);
  console.log(`[Master] ========================================`);

  // 设置 V8 参数（Master 进程）
  const v8 = require('v8');
  v8.setFlagsFromString(`--max-old-space-size=${MAX_OLD_SPACE_SIZE}`);
  v8.setFlagsFromString(`--max-semi-space-size=${MAX_SEMI_SPACE_SIZE}`);

  // 启动 Worker 进程
  const workers = [];
  for (let i = 0; i < numWorkers; i++) {
    const worker = cluster.fork();
    workers.push(worker);
    console.log(`[Master] Worker ${worker.id} 已启动，PID: ${worker.process.pid}`);
  }

  // 监听 Worker 退出事件，自动重启
  cluster.on('exit', (worker, code, signal) => {
    console.log(`[Master] Worker ${worker.id} 退出 (PID: ${worker.process.pid}, code: ${code}, signal: ${signal})`);
    
    // 如果不是手动退出（code !== 0），则重启
    if (code !== 0 && !worker.exitedAfterDisconnect) {
      console.log(`[Master] 正在重启 Worker...`);
      const newWorker = cluster.fork();
      console.log(`[Master] 新 Worker ${newWorker.id} 已启动，PID: ${newWorker.process.pid}`);
    }
  });

  // 监听 Worker 消息
  cluster.on('message', (worker, message) => {
    if (message.type === 'stats') {
      console.log(`[Master] Worker ${worker.id} 状态: ${JSON.stringify(message.data)}`);
    } else {
      console.log(`[Master] 收到 Worker ${worker.id} 的消息:`, message);
    }
  });

  // 优雅关闭
  const gracefulShutdown = (signal) => {
    console.log(`[Master] 收到 ${signal} 信号，正在关闭集群...`);
    
    // 先通知所有 worker 准备关闭
    for (const id in cluster.workers) {
      const worker = cluster.workers[id];
      if (worker) {
        worker.send({ type: 'shutdown' });
        // 给 worker 5 秒时间处理完当前请求
        setTimeout(() => {
          try {
            worker.process.kill('SIGTERM');
          } catch (e) {
            // Worker 可能已经退出
          }
        }, 5000);
      }
    }
    
    // 10 秒后强制退出
    setTimeout(() => {
      console.log('[Master] 强制退出');
      process.exit(0);
    }, 10000);
  };

  process.on('SIGTERM', () => gracefulShutdown('SIGTERM'));
  process.on('SIGINT', () => gracefulShutdown('SIGINT'));

  // 定期监控 worker 状态
  setInterval(() => {
    const memUsage = process.memoryUsage();
    console.log(`[Master] 内存使用: RSS=${Math.round(memUsage.rss / 1024 / 1024)}MB, Heap=${Math.round(memUsage.heapUsed / 1024 / 1024)}MB`);
  }, 60000);

} else {
  // Worker 进程：启动服务器
  console.log(`[Worker ${cluster.worker.id}] 启动，PID: ${process.pid}`);
  
  // 设置 V8 参数（Worker 进程）
  const v8 = require('v8');
  v8.setFlagsFromString(`--max-old-space-size=${MAX_OLD_SPACE_SIZE}`);
  v8.setFlagsFromString(`--max-semi-space-size=${MAX_SEMI_SPACE_SIZE}`);
  
  // 启用增量垃圾回收
  v8.setFlagsFromString('--incremental-marking');
  v8.setFlagsFromString('--concurrent-marking');
  
  // 启动服务器
  require('./server.js');
}
