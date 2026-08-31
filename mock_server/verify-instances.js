/**
 * 验证 8 个后端实例是否正常工作
 */

const http = require('http');

const ports = [9090, 9091, 9092, 9093, 9094, 9095, 9096, 9097];

console.log('========================================');
console.log('  验证 8 个后端实例');
console.log('========================================');
console.log('');

async function checkInstance(port) {
  return new Promise((resolve) => {
    const startTime = Date.now();
    
    const req = http.get(`http://localhost:${port}/health`, { timeout: 3000 }, (res) => {
      let data = '';
      res.on('data', chunk => data += chunk);
      res.on('end', () => {
        const elapsed = Date.now() - startTime;
        
        if (res.statusCode === 200) {
          try {
            const health = JSON.parse(data);
            resolve({
              port,
              status: '✓ 正常',
              responseTime: elapsed,
              uptime: health.uptime || 0,
              wsConnections: health.wsConnections || 0
            });
          } catch (e) {
            resolve({
              port,
              status: '⚠ 响应异常',
              responseTime: elapsed,
              error: 'Invalid JSON'
            });
          }
        } else {
          resolve({
            port,
            status: '✗ HTTP ' + res.statusCode,
            responseTime: elapsed
          });
        }
      });
    });
    
    req.on('error', (err) => {
      const elapsed = Date.now() - startTime;
      resolve({
        port,
        status: '✗ 连接失败',
        responseTime: elapsed,
        error: err.message
      });
    });
    
    req.on('timeout', () => {
      req.destroy();
      const elapsed = Date.now() - startTime;
      resolve({
        port,
        status: '✗ 超时',
        responseTime: elapsed
      });
    });
  });
}

async function verifyAll() {
  const results = [];
  
  for (const port of ports) {
    const result = await checkInstance(port);
    results.push(result);
    
    // 显示实时结果
    const statusIcon = result.status.startsWith('✓') ? '✓' : '✗';
    const color = statusIcon === '✓' ? '\x1b[32m' : '\x1b[31m';
    const reset = '\x1b[0m';
    
    process.stdout.write(`[${port}] ${color}${result.status}${reset}`);
    
    if (result.uptime !== undefined) {
      process.stdout.write(` (运行时间: ${Math.round(result.uptime)}s, WS连接: ${result.wsConnections})`);
    }
    
    process.stdout.write(` - ${result.responseTime}ms\n`);
  }
  
  console.log('');
  console.log('========================================');
  
  const successCount = results.filter(r => r.status.startsWith('✓')).length;
  const failCount = results.length - successCount;
  
  console.log(`总计: ${successCount} 正常, ${failCount} 失败`);
  console.log('========================================');
  
  if (successCount === results.length) {
    console.log('\x1b[32m✓ 所有实例工作正常\x1b[0m');
  } else {
    console.log('\x1b[31m✗ 部分实例异常\x1b[0m');
  }
}

verifyAll();
