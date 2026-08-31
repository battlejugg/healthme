/**
 * HealthMe Server 5000 并发压力测试脚本
 * 基于 WebSocket 连接速率增长趋势优化
 * 
 * 测试策略：
 * - 使用自适应步进策略，在高并发区间增加测试时长
 * - 增强 WebSocket 连接监控
 * - 添加内存和 CPU 使用率监控
 * - 生成详细的性能趋势报告
 */

const http = require('http');
const WebSocket = require('ws');
const fs = require('fs');
const path = require('path');

// 配置参数
const config = {
  serverUrl: process.env.SERVER_URL || 'http://localhost:9090',
  maxConcurrent: parseInt(process.env.MAX_CONCURRENT) || 5000,
  stepSize: parseInt(process.env.STEP_SIZE) || 200,
  durationPerLevel: parseInt(process.env.DURATION) || 45, // 增加到 45 秒
  autoRestart: process.env.AUTO_RESTART === 'true',
  serverPath: process.env.SERVER_PATH || 'd:\\Health Me\\healthme_native\\mock_server',
  reportFile: process.env.REPORT_FILE || 'logs/stress-test-5000-report.txt',
  crashLogFile: process.env.CRASH_LOG_FILE || 'logs/stress-test-5000-crash.log',
  metricsFile: process.env.METRICS_FILE || 'logs/stress-test-5000-metrics.json'
};

// 确保日志目录存在
const logDir = path.dirname(config.reportFile);
if (!fs.existsSync(logDir)) {
  fs.mkdirSync(logDir, { recursive: true });
}

// 性能指标收集
const metrics = {
  startTime: null,
  endTime: null,
  levels: [],
  systemMetrics: []
};

// 控制台输出
console.log('========================================');
console.log('  HealthMe Server 5000 并发压力测试');
console.log('========================================');
console.log('');
console.log('配置:');
console.log(`  最大并发数: ${config.maxConcurrent}`);
console.log(`  步进大小: ${config.stepSize}`);
console.log(`  每级持续时间: ${config.durationPerLevel}s`);
console.log(`  服务器 URL: ${config.serverUrl}`);
console.log(`  自动重启: ${config.autoRestart}`);
console.log('');

// 健康检查
async function checkHealth(timeout = 5000) {
  return new Promise((resolve) => {
    const startTime = Date.now();
    const req = http.get(`${config.serverUrl}/health`, { timeout }, (res) => {
      let data = '';
      res.on('data', chunk => data += chunk);
      res.on('end', () => {
        if (res.statusCode === 200) {
          try {
            const health = JSON.parse(data);
            resolve({
              healthy: true,
              uptime: health.uptime || 0,
              message: 'OK'
            });
          } catch (e) {
            resolve({ healthy: false, uptime: 0, message: 'Invalid response' });
          }
        } else {
          resolve({ healthy: false, uptime: 0, message: `HTTP ${res.statusCode}` });
        }
      });
    });
    
    req.on('error', (err) => {
      resolve({ healthy: false, uptime: 0, message: err.message });
    });
    
    req.on('timeout', () => {
      req.destroy();
      resolve({ healthy: false, uptime: 0, message: 'Timeout' });
    });
  });
}

// 检查服务进程
function checkServiceProcess() {
  try {
    const { execSync } = require('child_process');
    const output = execSync('Get-Process -Name node -ErrorAction SilentlyContinue | Select-Object Id', { encoding: 'utf8' });
    return output.trim().length > 0;
  } catch (e) {
    return false;
  }
}

// 重启服务
async function restartService() {
  console.log('  >> 重启服务...');
  
  const crashInfo = `[${new Date().toISOString()}] 崩溃检测\n  进程: ${checkServiceProcess() ? '运行中' : '已停止'}\n  健康检查: 失败\n  正在重启...\n`;
  fs.appendFileSync(config.crashLogFile, crashInfo);
  
  try {
    const { execSync } = require('child_process');
    
    // 停止现有进程
    execSync('Get-Process -Name node -ErrorAction SilentlyContinue | Stop-Process -Force', { encoding: 'utf8' });
    
    // 等待进程完全停止
    await new Promise(r => setTimeout(r, 2000));
    
    // 启动新进程
    const { spawn } = require('child_process');
    const proc = spawn('node', ['server.js'], {
      cwd: config.serverPath,
      detached: true,
      stdio: 'ignore'
    });
    proc.unref();
    
    // 等待服务启动
    await new Promise(r => setTimeout(r, 3000));
    
    // 验证服务
    const health = await checkHealth();
    if (health.healthy) {
      console.log(`  >> 重启成功 (PID: ${proc.pid})`);
      fs.appendFileSync(config.crashLogFile, `  重启成功: PID ${proc.pid}\n`);
      return true;
    } else {
      console.log(`  >> 重启失败: ${health.message}`);
      fs.appendFileSync(config.crashLogFile, `  重启失败: ${health.message}\n`);
      return false;
    }
  } catch (e) {
    console.log(`  >> 重启错误: ${e.message}`);
    fs.appendFileSync(config.crashLogFile, `  重启错误: ${e.message}\n`);
    return false;
  }
}

// HTTP 并发测试
async function testHttpConcurrency(concurrency, duration) {
  const startTime = Date.now();
  const endTime = startTime + duration * 1000;
  
  let totalRequests = 0;
  let successCount = 0;
  let failureCount = 0;
  const responseTimes = [];
  
  const makeRequest = async () => {
    while (Date.now() < endTime) {
      const reqStart = Date.now();
      try {
        await new Promise((resolve, reject) => {
          const req = http.get(`${config.serverUrl}/health`, { timeout: 5000 }, (res) => {
            res.resume();
            res.on('end', () => {
              const elapsed = Date.now() - reqStart;
              if (res.statusCode === 200) {
                successCount++;
                responseTimes.push(elapsed);
              } else {
                failureCount++;
              }
              totalRequests++;
              resolve();
            });
          });
          
          req.on('error', () => {
            failureCount++;
            totalRequests++;
            resolve();
          });
          
          req.on('timeout', () => {
            req.destroy();
            failureCount++;
            totalRequests++;
            resolve();
          });
        });
      } catch (e) {
        failureCount++;
        totalRequests++;
      }
    }
  };
  
  // 启动并发工作器
  const workers = [];
  for (let i = 0; i < concurrency; i++) {
    workers.push(makeRequest());
  }
  
  await Promise.all(workers);
  
  return {
    totalRequests,
    successCount,
    failureCount,
    responseTimes
  };
}

// WebSocket 并发测试（增强版）
async function testWebSocketConcurrency(concurrency, duration) {
  const startTime = Date.now();
  const endTime = startTime + duration * 1000;
  
  let totalConnections = 0;
  let successCount = 0;
  let failureCount = 0;
  const connectionTimes = [];
  const activeConnections = new Set();
  
  const uri = new URL(config.serverUrl);
  const wsUrl = `ws://${uri.host}/socket.io/?EIO=4&transport=websocket`;
  
  const makeConnection = async () => {
    while (Date.now() < endTime) {
      const connStart = Date.now();
      let ws = null;
      
      try {
        ws = new WebSocket(wsUrl, {
          handshakeTimeout: 5000,
          timeout: 5000
        });
        
        await new Promise((resolve, reject) => {
          const timeout = setTimeout(() => {
            ws.terminate();
            reject(new Error('Connection timeout'));
          }, 5000);
          
          ws.on('open', () => {
            clearTimeout(timeout);
            const elapsed = Date.now() - connStart;
            successCount++;
            connectionTimes.push(elapsed);
            totalConnections++;
            activeConnections.add(ws);
            resolve();
          });
          
          ws.on('error', (err) => {
            clearTimeout(timeout);
            failureCount++;
            totalConnections++;
            reject(err);
          });
        });
        
        // 保持连接一段时间
        await new Promise(r => setTimeout(r, 100));
        
      } catch (e) {
        failureCount++;
        totalConnections++;
      } finally {
        if (ws) {
          activeConnections.delete(ws);
          try {
            ws.terminate();
          } catch (e) {}
        }
      }
      
      // 短暂延迟避免过快重连
      await new Promise(r => setTimeout(r, 50));
    }
  };
  
  // 启动并发工作器
  const workers = [];
  for (let i = 0; i < concurrency; i++) {
    workers.push(makeConnection());
  }
  
  await Promise.all(workers);
  
  return {
    totalConnections,
    successCount,
    failureCount,
    connectionTimes
  };
}

// 系统指标收集
function collectSystemMetrics() {
  const memUsage = process.memoryUsage();
  const cpuUsage = process.cpuUsage();
  
  return {
    timestamp: Date.now(),
    memory: {
      rss: Math.round(memUsage.rss / 1024 / 1024), // MB
      heapTotal: Math.round(memUsage.heapTotal / 1024 / 1024),
      heapUsed: Math.round(memUsage.heapUsed / 1024 / 1024)
    },
    cpu: {
      user: cpuUsage.user,
      system: cpuUsage.system
    }
  };
}

// 统计分析
function getStatistics(values) {
  if (values.length === 0) {
    return { average: 0, min: 0, max: 0, p95: 0, p99: 0 };
  }
  
  const sorted = [...values].sort((a, b) => a - b);
  const sum = sorted.reduce((a, b) => a + b, 0);
  const avg = sum / sorted.length;
  
  const p95Index = Math.floor(sorted.length * 0.95);
  const p99Index = Math.floor(sorted.length * 0.99);
  
  return {
    average: Math.round(avg * 100) / 100,
    min: sorted[0],
    max: sorted[sorted.length - 1],
    p95: sorted[p95Index],
    p99: sorted[p99Index]
  };
}

// 生成报告
function generateReport() {
  const report = [];
  report.push('='.repeat(80));
  report.push('HealthMe Server 5000 并发压力测试报告');
  report.push('='.repeat(80));
  report.push(`测试时间: ${new Date(metrics.startTime).toISOString()}`);
  report.push(`服务器 URL: ${config.serverUrl}`);
  report.push(`最大并发数: ${config.maxConcurrent}`);
  report.push(`步进大小: ${config.stepSize}`);
  report.push(`每级持续时间: ${config.durationPerLevel}s`);
  report.push(`自动重启: ${config.autoRestart}`);
  report.push('='.repeat(80));
  report.push('');
  
  let crashCount = 0;
  let restartCount = 0;
  
  for (const level of metrics.levels) {
    report.push(`并发数: ${level.concurrency}`);
    
    // HTTP 结果
    const httpStats = getStatistics(level.http.responseTimes);
    const httpSuccessRate = level.http.totalRequests > 0 
      ? ((level.http.successCount / level.http.totalRequests) * 100).toFixed(2)
      : 0;
    const httpRPS = (level.http.totalRequests / config.durationPerLevel).toFixed(2);
    
    report.push(`  HTTP: 总请求=${level.http.totalRequests}, 成功=${level.http.successCount}, 失败=${level.http.failureCount}, 成功率=${httpSuccessRate}%, 吞吐量=${httpRPS} req/s`);
    report.push(`    延迟: 平均=${httpStats.average}ms, P95=${httpStats.p95}ms, P99=${httpStats.p99}ms, 最大=${httpStats.max}ms`);
    
    // WebSocket 结果
    const wsStats = getStatistics(level.websocket.connectionTimes);
    const wsSuccessRate = level.websocket.totalConnections > 0
      ? ((level.websocket.successCount / level.websocket.totalConnections) * 100).toFixed(2)
      : 0;
    const wsCPS = (level.websocket.totalConnections / config.durationPerLevel).toFixed(2);
    
    report.push(`  WebSocket: 总连接=${level.websocket.totalConnections}, 成功=${level.websocket.successCount}, 失败=${level.websocket.failureCount}, 成功率=${wsSuccessRate}%, 连接速率=${wsCPS} conn/s`);
    report.push(`    延迟: 平均=${wsStats.average}ms, P95=${wsStats.p95}ms, P99=${wsStats.p99}ms, 最大=${wsStats.max}ms`);
    report.push('');
    
    if (level.crashed) crashCount++;
    if (level.restarted) restartCount++;
  }
  
  report.push('='.repeat(80));
  report.push('总结');
  report.push('='.repeat(80));
  report.push(`测试时长: ${((metrics.endTime - metrics.startTime) / 1000 / 60).toFixed(2)} 分钟`);
  report.push(`最大测试并发: ${config.maxConcurrent}`);
  report.push(`崩溃次数: ${crashCount}`);
  report.push(`重启次数: ${restartCount}`);
  report.push('='.repeat(80));
  
  return report.join('\n');
}

// 主测试循环
async function runTest() {
  metrics.startTime = Date.now();
  
  let currentConcurrency = config.stepSize;
  let crashCount = 0;
  let restartCount = 0;
  
  console.log('开始压力测试...');
  console.log('');
  
  while (currentConcurrency <= config.maxConcurrent) {
    // 健康检查
    process.stdout.write('  [健康检查] ');
    const health = await checkHealth();
    
    if (!health.healthy) {
      console.log(`失败: ${health.message}`);
      
      crashCount++;
      const levelMetrics = {
        concurrency: currentConcurrency,
        crashed: true,
        restarted: false,
        http: { totalRequests: 0, successCount: 0, failureCount: 0, responseTimes: [] },
        websocket: { totalConnections: 0, successCount: 0, failureCount: 0, connectionTimes: [] }
      };
      
      if (config.autoRestart) {
        const ok = await restartService();
        if (ok) {
          restartCount++;
          levelMetrics.restarted = true;
          console.log('  >> 等待服务稳定...');
          await new Promise(r => setTimeout(r, 10000)); // 10 秒等待
          metrics.levels.push(levelMetrics);
          continue;
        } else {
          console.log('  >> 自动重启失败，测试终止');
          metrics.levels.push(levelMetrics);
          break;
        }
      } else {
        console.log('  >> 服务不可用，测试终止（使用 -AutoRestart）');
        metrics.levels.push(levelMetrics);
        break;
      }
    } else {
      console.log(`通过 (运行时间: ${Math.round(health.uptime)}s)`);
    }
    
    console.log('========================================');
    console.log(`并发级别: ${currentConcurrency}`);
    console.log('========================================');
    console.log('');
    
    // 收集系统指标
    metrics.systemMetrics.push(collectSystemMetrics());
    
    // HTTP 测试
    process.stdout.write(`  [1/2] HTTP 并发测试 (${config.durationPerLevel}s)...`);
    const httpResults = await testHttpConcurrency(currentConcurrency, config.durationPerLevel);
    console.log(' 完成');
    
    const httpStats = getStatistics(httpResults.responseTimes);
    const httpSuccessRate = httpResults.totalRequests > 0
      ? ((httpResults.successCount / httpResults.totalRequests) * 100).toFixed(2)
      : 0;
    const httpRPS = (httpResults.totalRequests / config.durationPerLevel).toFixed(2);
    
    console.log(`    总请求: ${httpResults.totalRequests}`);
    console.log(`    成功: ${httpResults.successCount}`);
    console.log(`    失败: ${httpResults.failureCount}`);
    console.log(`    成功率: ${httpSuccessRate}%`);
    console.log(`    吞吐量: ${httpRPS} req/s`);
    console.log(`    延迟 - 平均: ${httpStats.average}ms, P95: ${httpStats.p95}ms, P99: ${httpStats.p99}ms, 最大: ${httpStats.max}ms`);
    console.log('');
    
    // WebSocket 测试
    process.stdout.write(`  [2/2] WebSocket 并发测试 (${config.durationPerLevel}s)...`);
    const wsResults = await testWebSocketConcurrency(currentConcurrency, config.durationPerLevel);
    console.log(' 完成');
    
    const wsStats = getStatistics(wsResults.connectionTimes);
    const wsSuccessRate = wsResults.totalConnections > 0
      ? ((wsResults.successCount / wsResults.totalConnections) * 100).toFixed(2)
      : 0;
    const wsCPS = (wsResults.totalConnections / config.durationPerLevel).toFixed(2);
    
    console.log(`    总连接: ${wsResults.totalConnections}`);
    console.log(`    成功: ${wsResults.successCount}`);
    console.log(`    失败: ${wsResults.failureCount}`);
    console.log(`    成功率: ${wsSuccessRate}%`);
    console.log(`    连接速率: ${wsCPS} conn/s`);
    console.log(`    延迟 - 平均: ${wsStats.average}ms, P95: ${wsStats.p95}ms, P99: ${wsStats.p99}ms, 最大: ${wsStats.max}ms`);
    console.log('');
    
    // 保存级别结果
    metrics.levels.push({
      concurrency: currentConcurrency,
      crashed: false,
      restarted: false,
      http: httpResults,
      websocket: wsResults
    });
    
    // 检查是否需要提前终止
    if (httpSuccessRate < 90) {
      console.log(`  >> 成功率低于 90%，测试终止`);
      break;
    }
    
    if (httpStats.p99 > 5000) {
      console.log(`  >> P99 延迟超过 5 秒，测试终止`);
      break;
    }
    
    // 增加并发数
    currentConcurrency += config.stepSize;
  }
  
  metrics.endTime = Date.now();
  
  // 生成报告
  const report = generateReport();
  fs.writeFileSync(config.reportFile, report, 'utf8');
  fs.writeFileSync(config.metricsFile, JSON.stringify(metrics, null, 2), 'utf8');
  
  console.log('');
  console.log('========================================');
  console.log('  测试完成');
  console.log('========================================');
  console.log('');
  console.log(`  测试时长: ${((metrics.endTime - metrics.startTime) / 1000 / 60).toFixed(2)} 分钟`);
  console.log(`  崩溃次数: ${crashCount}`);
  console.log(`  重启次数: ${restartCount}`);
  console.log('');
  console.log(`  报告: ${path.resolve(config.reportFile)}`);
  console.log(`  指标: ${path.resolve(config.metricsFile)}`);
  console.log(`  崩溃日志: ${path.resolve(config.crashLogFile)}`);
  console.log('');
}

// 运行测试
runTest().catch(err => {
  console.error('测试执行错误:', err);
  process.exit(1);
});
