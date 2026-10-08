/**
 * PM2 进程编排（Windows 下 PM2 仅做守护/日志/开机拉起，不用其 cluster_mode）
 * 用法：pm2 startOrReload ecosystem.config.js && pm2 save
 */
module.exports = {
  apps: [
    {
      name: 'healthme-http',
      script: 'src/cluster-master.js',
      cwd: __dirname,
      instances: 1, // 多进程由内部 Node cluster 负责
      exec_mode: 'fork', // 关键：不能用 PM2 cluster 模式（NODE_UNIQUE_ID 会让内部 cluster 失效）
      autorestart: true,
      max_memory_restart: '400M',
      out_file: 'logs/pm2-http.log',
      error_file: 'logs/pm2-http.err.log',
      time: true,
    },
    {
      name: 'healthme-ws',
      script: 'src/ws-server.js',
      cwd: __dirname,
      instances: 1, // 象棋房间内存态，必须单实例
      exec_mode: 'fork',
      autorestart: true,
      max_memory_restart: '300M',
      out_file: 'logs/pm2-ws.log',
      error_file: 'logs/pm2-ws.err.log',
      time: true,
    },
    {
      name: 'healthme-socketio',
      script: 'src/socketio-server.js',
      cwd: __dirname,
      instances: 1, // 掼蛋/24点房间内存态，必须单实例
      exec_mode: 'fork',
      autorestart: true,
      max_memory_restart: '300M',
      out_file: 'logs/pm2-socketio.log',
      error_file: 'logs/pm2-socketio.err.log',
      time: true,
    },
  ],
};
