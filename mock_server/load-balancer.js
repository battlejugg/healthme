/**
 * HealthMe Server Node.js 负载均衡器
 * 替代 Nginx，用于分发请求到多个后端实例
 */

const http = require('http');
const httpProxy = require('http-proxy');
const cluster = require('cluster');
const os = require('os');

// 配置
const config = {
  port: process.env.LB_PORT || 8080,
  backends: [
    { host: '127.0.0.1', port: 9090, weight: 1 },
    { host: '127.0.0.1', port: 9091, weight: 1 },
    { host: '127.0.0.1', port: 9092, weight: 1 },
    { host: '127.0.0.1', port: 9093, weight: 1 }
  ],
  // 负载均衡策略: 'round-robin', 'least-connections', 'ip-hash'
  strategy: process.env.LB_STRATEGY || 'round-robin',
  // 健康检查间隔（毫秒）
  healthCheckInterval: 5000,
  // 连接超时（毫秒）
  timeout: 30000
};

// 后端状态
const backendStats = config.backends.map(backend => ({
  ...backend,
  activeConnections: 0,
  totalRequests: 0,
  failedRequests: 0,
  healthy: true,
  lastCheck: Date.now()
}));

// 轮询索引
let roundRobinIndex = 0;

// IP 哈希映射
const ipHashMap = new Map();

/**
 * 获取下一个后端（轮询策略）
 */
function getNextBackendRoundRobin() {
  const healthyBackends = backendStats.filter(b => b.healthy);
  if (healthyBackends.length === 0) {
    return null;
  }
  
  const backend = healthyBackends[roundRobinIndex % healthyBackends.length];
  roundRobinIndex++;
  
  return backend;
}

/**
 * 获取下一个后端（最少连接策略）
 */
function getNextBackendLeastConnections() {
  const healthyBackends = backendStats.filter(b => b.healthy);
  if (healthyBackends.length === 0) {
    return null;
  }
  
  // 找到活跃连接最少的后端
  return healthyBackends.reduce((min, backend) => 
    backend.activeConnections < min.activeConnections ? backend : min
  );
}

/**
 * 获取下一个后端（IP 哈希策略）
 */
function getNextBackendIpHash(clientIp) {
  const healthyBackends = backendStats.filter(b => b.healthy);
  if (healthyBackends.length === 0) {
    return null;
  }
  
  // 简单的 IP 哈希
  let hash = 0;
  for (let i = 0; i < clientIp.length; i++) {
    hash = ((hash << 5) - hash) + clientIp.charCodeAt(i);
    hash = hash & hash; // Convert to 32bit integer
  }
  
  const index = Math.abs(hash) % healthyBackends.length;
  return healthyBackends[index];
}

/**
 * 根据策略选择后端
 */
function selectBackend(clientIp) {
  switch (config.strategy) {
    case 'least-connections':
      return getNextBackendLeastConnections();
    case 'ip-hash':
      return getNextBackendIpHash(clientIp);
    case 'round-robin':
    default:
      return getNextBackendRoundRobin();
  }
}

/**
 * 健康检查
 */
async function healthCheck() {
  for (const backend of backendStats) {
    try {
      const response = await fetch(`http://${backend.host}:${backend.port}/health`, {
        timeout: 3000
      });
      
      backend.healthy = response.ok;
      backend.lastCheck = Date.now();
      
      if (!backend.healthy) {
        console.log(`[WARN] Backend ${backend.port} is unhealthy`);
      }
    } catch (error) {
      backend.healthy = false;
      backend.lastCheck = Date.now();
      console.log(`[ERROR] Backend ${backend.port} health check failed: ${error.message}`);
    }
  }
}

/**
 * 打印统计信息
 */
function printStats() {
  console.log('\n=== Load Balancer Statistics ===');
  console.log(`Strategy: ${config.strategy}`);
  console.log(`Total Backends: ${backendStats.length}`);
  console.log(`Healthy Backends: ${backendStats.filter(b => b.healthy).length}`);
  console.log('\nBackend Details:');
  
  backendStats.forEach(backend => {
    console.log(`  Port ${backend.port}:`);
    console.log(`    Healthy: ${backend.healthy ? '✓' : '✗'}`);
    console.log(`    Active Connections: ${backend.activeConnections}`);
    console.log(`    Total Requests: ${backend.totalRequests}`);
    console.log(`    Failed Requests: ${backend.failedRequests}`);
  });
  console.log('================================\n');
}

// 创建代理
const proxy = httpProxy.createProxyServer({
  ws: true,
  xfwd: true
});

// 代理错误处理
proxy.on('error', (err, req, res) => {
  console.error(`[ERROR] Proxy error: ${err.message}`);
  
  if (res.writeHead) {
    res.writeHead(502, { 'Content-Type': 'application/json' });
  }
  if (res.end) {
    res.end(JSON.stringify({ error: 'Bad Gateway', message: err.message }));
  }
});

// 创建 HTTP 服务器
const server = http.createServer((req, res) => {
  const clientIp = req.headers['x-forwarded-for'] || req.connection.remoteAddress;
  const backend = selectBackend(clientIp);
  
  if (!backend) {
    res.writeHead(503, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ error: 'Service Unavailable', message: 'No healthy backends' }));
    return;
  }
  
  // 更新统计
  backend.activeConnections++;
  backend.totalRequests++;
  
  // 代理请求
  proxy.web(req, res, {
    target: `http://${backend.host}:${backend.port}`,
    timeout: config.timeout
  }, (err) => {
    backend.activeConnections--;
    if (err) {
      backend.failedRequests++;
    }
  });
  
  // 监听响应完成
  res.on('finish', () => {
    backend.activeConnections--;
  });
});

// WebSocket 支持
server.on('upgrade', (req, socket, head) => {
  const clientIp = req.headers['x-forwarded-for'] || req.connection.remoteAddress;
  const backend = selectBackend(clientIp);
  
  if (!backend) {
    socket.destroy();
    return;
  }
  
  backend.activeConnections++;
  backend.totalRequests++;
  
  proxy.ws(req, socket, head, {
    target: `ws://${backend.host}:${backend.port}`
  }, (err) => {
    backend.activeConnections--;
    if (err) {
      backend.failedRequests++;
    }
  });
});

// 启动健康检查
setInterval(healthCheck, config.healthCheckInterval);

// 定期打印统计信息
setInterval(printStats, 30000);

// 优雅关闭
process.on('SIGTERM', () => {
  console.log('\n[INFO] Shutting down load balancer...');
  server.close(() => {
    console.log('[INFO] Load balancer stopped');
    process.exit(0);
  });
});

// 启动服务器
server.listen(config.port, () => {
  console.log('========================================');
  console.log('  HealthMe Load Balancer');
  console.log('========================================');
  console.log(`Port: ${config.port}`);
  console.log(`Strategy: ${config.strategy}`);
  console.log(`Backends:`);
  backendStats.forEach(b => {
    console.log(`  - ${b.host}:${b.port} (weight: ${b.weight})`);
  });
  console.log('========================================');
  console.log(`\nLoad balancer is running on http://localhost:${config.port}`);
  console.log('\nPress Ctrl+C to stop\n');
});

// 导出统计信息供外部访问
module.exports = {
  getStats: () => backendStats,
  getHealthyBackends: () => backendStats.filter(b => b.healthy)
};
