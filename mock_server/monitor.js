#!/usr/bin/env node

/**
 * HealthMe 性能监控脚本
 * 定期检查服务性能指标并发送告警
 */

const http = require('http');
const fs = require('fs');
const path = require('path');

// 配置
const config = {
  serverUrl: process.env.SERVER_URL || 'http://localhost:9090',
  checkInterval: parseInt(process.env.CHECK_INTERVAL) || 30000, // 30秒
  logFile: path.join(__dirname, 'logs', 'monitor.log'),
  alertFile: path.join(__dirname, 'logs', 'alerts.log'),
  
  // 告警阈值
  thresholds: {
    memoryHeapUsed: 1500, // MB
    memoryRss: 2000, // MB
    connections: 8000,
    errorRate: 5, // %
    requestRate: 10000 // req/min
  }
};

// 确保日志目录存在
const logDir = path.dirname(config.logFile);
if (!fs.existsSync(logDir)) {
  fs.mkdirSync(logDir, { recursive: true });
}

// 日志函数
function log(message, level = 'INFO') {
  const timestamp = new Date().toISOString();
  const logEntry = `[${timestamp}] [${level}] ${message}\n`;
  console.log(logEntry.trim());
  fs.appendFileSync(config.logFile, logEntry);
}

function alert(message, severity = 'WARNING') {
  const timestamp = new Date().toISOString();
  const alertEntry = `[${timestamp}] [${severity}] ${message}\n`;
  console.log(`🚨 ${alertEntry.trim()}`);
  fs.appendFileSync(config.alertFile, alertEntry);
  
  // 这里可以添加其他告警方式（邮件、Slack、钉钉等）
  // sendEmailAlert(message, severity);
  // sendSlackAlert(message, severity);
}

// 获取性能指标
function getMetrics() {
  return new Promise((resolve, reject) => {
    const req = http.get(`${config.serverUrl}/metrics`, (res) => {
      let data = '';
      res.on('data', chunk => data += chunk);
      res.on('end', () => {
        try {
          resolve(JSON.parse(data));
        } catch (e) {
          reject(new Error(`解析指标失败: ${e.message}`));
        }
      });
    });
    
    req.on('error', reject);
    req.setTimeout(5000, () => {
      req.destroy();
      reject(new Error('请求超时'));
    });
  });
}

// 检查指标并发送告警
function checkMetrics(metrics) {
  const alerts = [];
  
  // 检查内存使用
  const heapUsed = parseInt(metrics.memory.heapUsed);
  if (heapUsed > config.thresholds.memoryHeapUsed) {
    alerts.push({
      type: 'MEMORY_HEAP',
      message: `堆内存使用过高: ${heapUsed}MB (阈值: ${config.thresholds.memoryHeapUsed}MB)`,
      severity: 'CRITICAL'
    });
  }
  
  const rss = parseInt(metrics.memory.rss);
  if (rss > config.thresholds.memoryRss) {
    alerts.push({
      type: 'MEMORY_RSS',
      message: `RSS 内存使用过高: ${rss}MB (阈值: ${config.thresholds.memoryRss}MB)`,
      severity: 'WARNING'
    });
  }
  
  // 检查连接数
  if (metrics.connections.current > config.thresholds.connections) {
    alerts.push({
      type: 'CONNECTIONS',
      message: `连接数过高: ${metrics.connections.current} (阈值: ${config.thresholds.connections})`,
      severity: 'WARNING'
    });
  }
  
  // 检查错误率
  const errorRate = parseFloat(metrics.errorRate);
  if (errorRate > config.thresholds.errorRate) {
    alerts.push({
      type: 'ERROR_RATE',
      message: `错误率过高: ${errorRate}% (阈值: ${config.thresholds.errorRate}%)`,
      severity: 'CRITICAL'
    });
  }
  
  // 发送告警
  alerts.forEach(a => alert(`${a.type}: ${a.message}`, a.severity));
  
  return alerts;
}

// 主监控循环
async function monitor() {
  try {
    const metrics = await getMetrics();
    
    // 记录当前状态
    log(`Worker ${metrics.worker} | 连接: ${metrics.connections.current}/${metrics.connections.max} | ` +
        `内存: ${metrics.memory.heapUsed}/${metrics.memory.heapTotal} | ` +
        `请求: ${metrics.requests} | 错误率: ${metrics.errorRate}`);
    
    // 检查并告警
    const alerts = checkMetrics(metrics);
    
    if (alerts.length > 0) {
      log(`发现 ${alerts.length} 个告警`, 'WARNING');
    }
    
  } catch (error) {
    log(`监控检查失败: ${error.message}`, 'ERROR');
    alert(`服务不可达: ${error.message}`, 'CRITICAL');
  }
}

// 启动监控
log('========================================');
log('HealthMe 性能监控启动');
log(`监控地址: ${config.serverUrl}`);
log(`检查间隔: ${config.checkInterval}ms`);
log('========================================');

// 立即执行一次
monitor();

// 定期执行
setInterval(monitor, config.checkInterval);

// 优雅关闭
process.on('SIGTERM', () => {
  log('收到 SIGTERM 信号，监控停止');
  process.exit(0);
});

process.on('SIGINT', () => {
  log('收到 SIGINT 信号，监控停止');
  process.exit(0);
});
