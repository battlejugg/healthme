module.exports = {
  apps: [
    // 实例 1: 端口 9090
    {
      name: 'healthme-9090',
      script: 'server.js',
      instances: 1,
      autorestart: true,
      watch: false,
      max_memory_restart: '8G',
      env: {
        NODE_ENV: 'production',
        PORT: 9090,
        NODE_OPTIONS: '--max-old-space-size=8192',
        MAX_CONNECTIONS: 10000
      },
      error_file: './logs/error-9090.log',
      out_file: './logs/out-9090.log',
      log_date_format: 'YYYY-MM-DD HH:mm:ss',
      merge_logs: true,
      min_uptime: '10s',
      max_restarts: 10,
      restart_delay: 4000,
      kill_timeout: 5000,
      listen_timeout: 8000,
      source_map_support: true,
      wait_ready: false
    },
    // 实例 2: 端口 9091
    {
      name: 'healthme-9091',
      script: 'server.js',
      instances: 1,
      autorestart: true,
      watch: false,
      max_memory_restart: '8G',
      env: {
        NODE_ENV: 'production',
        PORT: 9091,
        NODE_OPTIONS: '--max-old-space-size=8192',
        MAX_CONNECTIONS: 10000
      },
      error_file: './logs/error-9091.log',
      out_file: './logs/out-9091.log',
      log_date_format: 'YYYY-MM-DD HH:mm:ss',
      merge_logs: true,
      min_uptime: '10s',
      max_restarts: 10,
      restart_delay: 4000,
      kill_timeout: 5000,
      listen_timeout: 8000,
      source_map_support: true,
      wait_ready: false
    },
    // 实例 3: 端口 9092
    {
      name: 'healthme-9092',
      script: 'server.js',
      instances: 1,
      autorestart: true,
      watch: false,
      max_memory_restart: '8G',
      env: {
        NODE_ENV: 'production',
        PORT: 9092,
        NODE_OPTIONS: '--max-old-space-size=8192',
        MAX_CONNECTIONS: 10000
      },
      error_file: './logs/error-9092.log',
      out_file: './logs/out-9092.log',
      log_date_format: 'YYYY-MM-DD HH:mm:ss',
      merge_logs: true,
      min_uptime: '10s',
      max_restarts: 10,
      restart_delay: 4000,
      kill_timeout: 5000,
      listen_timeout: 8000,
      source_map_support: true,
      wait_ready: false
    },
    // 实例 4: 端口 9093
    {
      name: 'healthme-9093',
      script: 'server.js',
      instances: 1,
      autorestart: true,
      watch: false,
      max_memory_restart: '8G',
      env: {
        NODE_ENV: 'production',
        PORT: 9093,
        NODE_OPTIONS: '--max-old-space-size=8192',
        MAX_CONNECTIONS: 10000
      },
      error_file: './logs/error-9093.log',
      out_file: './logs/out-9093.log',
      log_date_format: 'YYYY-MM-DD HH:mm:ss',
      merge_logs: true,
      min_uptime: '10s',
      max_restarts: 10,
      restart_delay: 4000,
      kill_timeout: 5000,
      listen_timeout: 8000,
      source_map_support: true,
      wait_ready: false
    },
    // 实例 5: 端口 9094
    {
      name: 'healthme-9094',
      script: 'server.js',
      instances: 1,
      autorestart: true,
      watch: false,
      max_memory_restart: '8G',
      env: {
        NODE_ENV: 'production',
        PORT: 9094,
        NODE_OPTIONS: '--max-old-space-size=8192',
        MAX_CONNECTIONS: 10000
      },
      error_file: './logs/error-9094.log',
      out_file: './logs/out-9094.log',
      log_date_format: 'YYYY-MM-DD HH:mm:ss',
      merge_logs: true,
      min_uptime: '10s',
      max_restarts: 10,
      restart_delay: 4000,
      kill_timeout: 5000,
      listen_timeout: 8000,
      source_map_support: true,
      wait_ready: false
    },
    // 实例 6: 端口 9095
    {
      name: 'healthme-9095',
      script: 'server.js',
      instances: 1,
      autorestart: true,
      watch: false,
      max_memory_restart: '8G',
      env: {
        NODE_ENV: 'production',
        PORT: 9095,
        NODE_OPTIONS: '--max-old-space-size=8192',
        MAX_CONNECTIONS: 10000
      },
      error_file: './logs/error-9095.log',
      out_file: './logs/out-9095.log',
      log_date_format: 'YYYY-MM-DD HH:mm:ss',
      merge_logs: true,
      min_uptime: '10s',
      max_restarts: 10,
      restart_delay: 4000,
      kill_timeout: 5000,
      listen_timeout: 8000,
      source_map_support: true,
      wait_ready: false
    },
    // 实例 7: 端口 9096
    {
      name: 'healthme-9096',
      script: 'server.js',
      instances: 1,
      autorestart: true,
      watch: false,
      max_memory_restart: '8G',
      env: {
        NODE_ENV: 'production',
        PORT: 9096,
        NODE_OPTIONS: '--max-old-space-size=8192',
        MAX_CONNECTIONS: 10000
      },
      error_file: './logs/error-9096.log',
      out_file: './logs/out-9096.log',
      log_date_format: 'YYYY-MM-DD HH:mm:ss',
      merge_logs: true,
      min_uptime: '10s',
      max_restarts: 10,
      restart_delay: 4000,
      kill_timeout: 5000,
      listen_timeout: 8000,
      source_map_support: true,
      wait_ready: false
    },
    // 实例 8: 端口 9097
    {
      name: 'healthme-9097',
      script: 'server.js',
      instances: 1,
      autorestart: true,
      watch: false,
      max_memory_restart: '8G',
      env: {
        NODE_ENV: 'production',
        PORT: 9097,
        NODE_OPTIONS: '--max-old-space-size=8192',
        MAX_CONNECTIONS: 10000
      },
      error_file: './logs/error-9097.log',
      out_file: './logs/out-9097.log',
      log_date_format: 'YYYY-MM-DD HH:mm:ss',
      merge_logs: true,
      min_uptime: '10s',
      max_restarts: 10,
      restart_delay: 4000,
      kill_timeout: 5000,
      listen_timeout: 8000,
      source_map_support: true,
      wait_ready: false
    }
  ]
};
