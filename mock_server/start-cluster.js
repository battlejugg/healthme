/**
 * 简单的 Node.js 集群启动脚本
 * 启动 8 个实例，绑定到 9090-9097 端口
 */

const { spawn } = require('child_process');
const path = require('path');

const INSTANCES = 8;
const START_PORT = 9090;
const serverPath = __dirname;

console.log('========================================');
console.log('  HealthMe Server 集群启动器');
console.log('========================================');
console.log(`实例数量: ${INSTANCES}`);
console.log(`端口范围: ${START_PORT}-${START_PORT + INSTANCES - 1}`);
console.log('');

const processes = [];

function startInstance(port, index) {
  return new Promise((resolve, reject) => {
    console.log(`[${index + 1}/${INSTANCES}] 启动实例在端口 ${port}...`);
    
    const proc = spawn('node', ['server.js'], {
      cwd: serverPath,
      env: {
        ...process.env,
        PORT: port.toString()
      },
      stdio: 'inherit'
    });
    
    proc.on('error', (err) => {
      console.error(`实例 ${port} 启动失败:`, err.message);
      reject(err);
    });
    
    proc.on('exit', (code) => {
      console.log(`实例 ${port} 已退出，代码: ${code}`);
    });
    
    processes.push({ port, process: proc });
    
    // 等待实例启动
    setTimeout(() => {
      console.log(`✓ 实例 ${port} 已启动 (PID: ${proc.pid})`);
      resolve(proc);
    }, 1000);
  });
}

async function startAll() {
  try {
    for (let i = 0; i < INSTANCES; i++) {
      await startInstance(START_PORT + i, i);
    }
    
    console.log('');
    console.log('========================================');
    console.log('  所有实例已启动');
    console.log('========================================');
    console.log('');
    console.log('实例列表:');
    processes.forEach(({ port, process }) => {
      console.log(`  端口 ${port} - PID: ${process.pid}`);
    });
    console.log('');
    console.log('按 Ctrl+C 停止所有实例');
    
    // 处理退出信号
    process.on('SIGINT', () => {
      console.log('\n正在停止所有实例...');
      processes.forEach(({ port, process }) => {
        console.log(`停止实例 ${port} (PID: ${process.pid})...`);
        process.kill('SIGTERM');
      });
      
      setTimeout(() => {
        console.log('所有实例已停止');
        process.exit(0);
      }, 2000);
    });
    
  } catch (error) {
    console.error('启动失败:', error.message);
    processes.forEach(({ process }) => process.kill());
    process.exit(1);
  }
}

startAll();
