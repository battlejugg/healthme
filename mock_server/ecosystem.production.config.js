// PM2 生产环境配置
module.exports = {
  apps: [{
    name: 'healthme-server',
    script: 'server.js',
    instances: 1, // 单机模式使用 1 个实例
    exec_mode: 'fork',
    
    // 环境变量
    env: {
      NODE_ENV: 'production',
      PORT: 9090
    },
    
    // 日志配置
    log_date_format: 'YYYY-MM-DD HH:mm:ss',
    error_file: './logs/error.log',
    out_file: './logs/output.log',
    log_file: './logs/combined.log',
    
    // 自动重启配置
    watch: false,
    max_memory_restart: '1G',
    
    // 重启延迟
    restart_delay: 4000,
    
    // 崩溃重启
    autorestart: true,
    exp_backoff_restart_delay: 100,
    
    // 进程杀死超时
    kill_timeout: 5000,
    
    // 监听信号
    listen_timeout: 8000
  }]
};
