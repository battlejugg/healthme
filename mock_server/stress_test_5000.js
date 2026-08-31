/**
 * HealthMe 5000 用户并发压力测试
 * 测试集群架构下的性能表现
 * 
 * 用法: node stress_test_5000.js [worker_ports]
 * 示例: node stress_test_5000.js 9090,9091,9092,9093
 */

const { io } = require('socket.io-client');
const fs = require('fs');

const WORKER_PORTS = (process.argv[2] || '9090,9091,9092,9093').split(',').map(Number);
const TOTAL_USERS = 5000;
const BATCH_SIZE = 100;
const BATCH_INTERVAL = 100;
const CONNECT_TIMEOUT = 10000; // 连接超时 10 秒

// 强制刷新 stdout
function log(msg) {
  process.stdout.write(msg + '\n');
}

// 统计指标
const stats = {
  connected: 0,
  authenticated: 0,
  roomsCreated: 0,
  gamesStarted: 0,
  cardsPlayed: 0,
  passTurns: 0,
  chatSent: 0,
  errors: 0,
  connectionTimes: [],
  operationLatencies: []
};

// 模拟掼蛋用户
function simulateGuandanUser(userId) {
  const connectStart = Date.now();
  const workerPort = WORKER_PORTS[userId % WORKER_PORTS.length];
  const socket = io(`http://localhost:${workerPort}`, {
    transports: ['websocket'],
    reconnection: false,
    timeout: CONNECT_TIMEOUT
  });

  return new Promise((resolve) => {
    let resolved = false;
    const safeResolve = () => {
      if (!resolved) {
        resolved = true;
        socket.disconnect();
        resolve();
      }
    };

    // 超时保护：防止 Promise 永远不 resolve
    const timeout = setTimeout(() => {
      stats.errors++;
      safeResolve();
    }, CONNECT_TIMEOUT + 2000);

    socket.on('connect', () => {
      stats.connected++;
      stats.connectionTimes.push(Date.now() - connectStart);
      socket.emit('authenticate', {
        userId: `guandan_${userId}`,
        username: `掼蛋玩家${userId}`,
        token: `token_${userId}`
      });
    });

    socket.on('authenticated', () => {
      stats.authenticated++;

      // 创建房间
      setTimeout(() => {
        if (userId % 4 === 0) {
          socket.emit('create_room');
          stats.roomsCreated++;
        }
      }, Math.random() * 500);

      // 聊天
      setTimeout(() => {
        socket.emit('send_chat', { message: `用户${userId}加入游戏` });
        stats.chatSent++;
      }, Math.random() * 1000 + 500);

      // 准备
      setTimeout(() => {
        socket.emit('toggle_ready');
      }, Math.random() * 1500 + 1000);

      // 开始游戏
      setTimeout(() => {
        if (userId % 4 === 0) {
          socket.emit('start_game', { roomId: `room_${userId}` });
          stats.gamesStarted++;
        }
      }, Math.random() * 2000 + 1500);

      // 出牌
      setTimeout(() => {
        if (Math.random() > 0.5) {
          socket.emit('play_cards', {
            roomId: `room_${userId}`,
            cards: [{ suit: 'SPADES', rank: 14, isJoker: false, isBigJoker: false }]
          });
          stats.cardsPlayed++;
        } else {
          socket.emit('pass_turn');
          stats.passTurns++;
        }
      }, Math.random() * 2000 + 2500);

      // 断开连接
      setTimeout(() => {
        clearTimeout(timeout);
        safeResolve();
      }, 4000 + Math.random() * 1000);
    });

    socket.on('connect_error', (err) => {
      clearTimeout(timeout);
      stats.errors++;
      safeResolve();
    });

    socket.on('error', () => {
      // 忽略非致命错误
    });
  });
}

// 模拟24分游戏用户
function simulateGame24User(userId) {
  const connectStart = Date.now();
  const workerPort = WORKER_PORTS[userId % WORKER_PORTS.length];
  const socket = io(`http://localhost:${workerPort}/game24`, {
    transports: ['websocket'],
    reconnection: false,
    timeout: CONNECT_TIMEOUT
  });

  return new Promise((resolve) => {
    let resolved = false;
    const safeResolve = () => {
      if (!resolved) {
        resolved = true;
        socket.disconnect();
        resolve();
      }
    };

    const timeout = setTimeout(() => {
      stats.errors++;
      safeResolve();
    }, CONNECT_TIMEOUT + 2000);

    socket.on('connect', () => {
      stats.connected++;
      stats.connectionTimes.push(Date.now() - connectStart);
      socket.emit('authenticate', {
        userId: `game24_${userId}`,
        username: `24分玩家${userId}`
      });
    });

    socket.on('authenticated', () => {
      stats.authenticated++;

      // 创建房间
      setTimeout(() => {
        if (userId % 4 === 0) {
          socket.emit('create_room');
          stats.roomsCreated++;
        }
      }, Math.random() * 500);

      // 提交答案
      setTimeout(() => {
        socket.emit('submit_answer', { roomId: `game24_${userId}`, answer: '3*8*1*1' });
      }, Math.random() * 1000 + 500);

      // 断开连接
      setTimeout(() => {
        clearTimeout(timeout);
        safeResolve();
      }, 3000 + Math.random() * 1000);
    });

    socket.on('connect_error', (err) => {
      clearTimeout(timeout);
      stats.errors++;
      safeResolve();
    });
  });
}

// 主测试函数
async function runStressTest() {
  log('='.repeat(70));
  log('  HealthMe 5000 用户并发压力测试');
  log('='.repeat(70));
  log(`Worker 端口: ${WORKER_PORTS.join(', ')}`);
  log(`总用户数: ${TOTAL_USERS}`);
  log(`批次大小: ${BATCH_SIZE}`);
  log(`批次间隔: ${BATCH_INTERVAL}ms`);
  log('');

  // 先检测服务器是否可达
  log('[预检] 检测服务器连接...');
  const testSocket = io(`http://localhost:${WORKER_PORTS[0]}`, {
    transports: ['websocket'],
    reconnection: false,
    timeout: 5000
  });

  const serverReachable = await new Promise((resolve) => {
    testSocket.on('connect', () => {
      log('[预检] 服务器可达 ✓');
      testSocket.disconnect();
      resolve(true);
    });
    testSocket.on('connect_error', () => {
      log(`[预检] 无法连接到 localhost:${WORKER_PORTS[0]} ✗`);
      log('[预检] 请先启动集群: node cluster.js');
      testSocket.disconnect();
      resolve(false);
    });
    setTimeout(() => {
      log('[预检] 连接超时 ✗');
      testSocket.disconnect();
      resolve(false);
    }, 6000);
  });

  if (!serverReachable) {
    log('\n测试终止：服务器不可达');
    process.exit(1);
  }

  const startTime = Date.now();

  // 分批启动用户
  for (let i = 0; i < TOTAL_USERS; i += BATCH_SIZE) {
    const batch = [];
    const batchEnd = Math.min(i + BATCH_SIZE, TOTAL_USERS);

    for (let j = i; j < batchEnd; j++) {
      if (j < TOTAL_USERS * 0.7) {
        batch.push(simulateGuandanUser(j));
      } else {
        batch.push(simulateGame24User(j));
      }
    }

    // 不等待用户完成生命周期，只等待连接建立
    // 使用 Promise.allSettled 确保即使个别失败也不阻塞
    await Promise.allSettled(batch);

    const progress = ((batchEnd / TOTAL_USERS) * 100).toFixed(1);
    log(`进度: ${progress}% (${batchEnd}/${TOTAL_USERS}) - 已连接: ${stats.connected}, 错误: ${stats.errors}`);

    if (batchEnd < TOTAL_USERS) {
      await new Promise(resolve => setTimeout(resolve, BATCH_INTERVAL));
    }
  }

  // 等待所有用户完成操作并断开
  log('\n[等待] 等待所有用户完成操作...');
  await new Promise(resolve => setTimeout(resolve, 5000));

  const endTime = Date.now();
  const totalDuration = (endTime - startTime) / 1000;

  // 计算统计指标
  const avgConnTime = stats.connectionTimes.length > 0
    ? stats.connectionTimes.reduce((a, b) => a + b, 0) / stats.connectionTimes.length
    : 0;

  const sortedConnTimes = [...stats.connectionTimes].sort((a, b) => a - b);
  const p50 = sortedConnTimes[Math.floor(sortedConnTimes.length * 0.50)] || 0;
  const p90 = sortedConnTimes[Math.floor(sortedConnTimes.length * 0.90)] || 0;
  const p95 = sortedConnTimes[Math.floor(sortedConnTimes.length * 0.95)] || 0;
  const p99 = sortedConnTimes[Math.floor(sortedConnTimes.length * 0.99)] || 0;
  const maxConn = sortedConnTimes[sortedConnTimes.length - 1] || 0;

  const avgOpLatency = stats.operationLatencies.length > 0
    ? stats.operationLatencies.reduce((a, b) => a + b, 0) / stats.operationLatencies.length
    : 0;
  const maxOpLatency = Math.max(...stats.operationLatencies, 0);

  // 输出结果
  log('');
  log('='.repeat(70));
  log('  测试结果');
  log('='.repeat(70));
  log(`测试时长: ${totalDuration.toFixed(2)}s`);
  log('');
  log('--- 连接性能 ---');
  log(`成功连接: ${stats.connected}/${TOTAL_USERS}`);
  log(`认证成功: ${stats.authenticated}/${TOTAL_USERS}`);
  log(`连接错误: ${stats.errors}`);
  log(`平均延迟: ${avgConnTime.toFixed(0)}ms`);
  log(`最大延迟: ${maxConn}ms`);
  log(`P50: ${p50}ms`);
  log(`P90: ${p90}ms`);
  log(`P95: ${p95}ms`);
  log(`P99: ${p99}ms`);
  log('');
  log('--- 操作统计 ---');
  log(`创建房间: ${stats.roomsCreated}`);
  log(`开始游戏: ${stats.gamesStarted}`);
  log(`出牌操作: ${stats.cardsPlayed}`);
  log(`Pass操作: ${stats.passTurns}`);
  log(`聊天消息: ${stats.chatSent}`);
  log('');

  // 评级
  let grade = 'S';
  const issues = [];

  if (stats.errors > TOTAL_USERS * 0.01) {
    issues.push(`存在 ${stats.errors} 个连接错误 (${(stats.errors / TOTAL_USERS * 100).toFixed(1)}%)`);
    grade = 'B';
  }
  if (avgConnTime > 100) {
    issues.push(`平均连接延迟 ${avgConnTime.toFixed(0)}ms 偏高`);
    grade = 'C';
  }
  if (p99 > 200) {
    issues.push(`P99 延迟 ${p99}ms 过高`);
    grade = 'D';
  }
  if (maxConn > 500) {
    issues.push(`最大延迟 ${maxConn}ms 过高`);
    grade = 'D';
  }

  log('--- 综合评级 ---');
  log(`评级: ${grade}`);
  if (issues.length > 0) {
    log('问题:');
    issues.forEach(issue => log(`  - ${issue}`));
  } else {
    log('无问题，集群表现优秀！');
  }
  log('='.repeat(70));

  // 保存报告
  const report = {
    testTime: new Date().toISOString(),
    totalUsers: TOTAL_USERS,
    workerPorts: WORKER_PORTS,
    duration: `${totalDuration.toFixed(2)}s`,
    connections: {
      successful: stats.connected,
      authenticated: stats.authenticated,
      errors: stats.errors,
      avgLatency: `${avgConnTime.toFixed(0)}ms`,
      maxLatency: `${maxConn}ms`,
      p50: `${p50}ms`,
      p90: `${p90}ms`,
      p95: `${p95}ms`,
      p99: `${p99}ms`
    },
    operations: {
      roomsCreated: stats.roomsCreated,
      gamesStarted: stats.gamesStarted,
      cardsPlayed: stats.cardsPlayed,
      passTurns: stats.passTurns,
      chatSent: stats.chatSent
    },
    grade,
    issues
  };

  const reportPath = __dirname + '/stress_test_5000_report.json';
  fs.writeFileSync(reportPath, JSON.stringify(report, null, 2));
  log(`\n详细报告已保存到 ${reportPath}`);
}

runStressTest().catch(err => {
  log(`\n测试异常: ${err.message}`);
  log(err.stack);
  process.exit(1);
});
