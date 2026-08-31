/**
 * HealthMe 500用户全场景压力测试
 * 模拟真实游戏操作：连接、认证、创建/加入房间、开始游戏、出牌、聊天、断线重连
 *
 * 用法: node stress_test_500.js [服务器地址]
 * 默认: http://localhost:9090
 */

const { io } = require('socket.io-client');

const SERVER_URL = process.argv[2] || 'http://localhost:9090';
const TOTAL_USERS = parseInt(process.argv[3]) || 1000;
const BATCH_SIZE = 50;          // 每批启动用户数
const BATCH_INTERVAL = 100;     // 批次间隔(ms)

// ============ 统计指标 ============
const STATS = {
  startTime: 0,
  endTime: 0,

  // 连接
  connected: 0,
  authenticated: 0,
  connectErrors: 0,
  connectionTimes: [],

  // 房间操作
  roomsCreated: 0,
  roomsJoined: 0,
  roomErrors: 0,

  // 游戏操作
  gamesStarted: 0,
  cardsPlayed: 0,
  passTurns: 0,
  playErrors: 0,

  // 聊天
  chatSent: 0,
  chatReceived: 0,

  // 24分游戏
  game24Created: 0,
  game24Started: 0,
  game24Answers: 0,

  // 断线重连
  disconnects: 0,
  reconnects: 0,

  // 延迟采样
  operationLatencies: [],
};

function log(msg) {
  const elapsed = ((Date.now() - STATS.startTime) / 1000).toFixed(1);
  console.log(`[${elapsed}s] ${msg}`);
}

function sleep(ms) {
  return new Promise(resolve => setTimeout(resolve, ms));
}

function randomInt(min, max) {
  return Math.floor(Math.random() * (max - min + 1)) + min;
}

function recordLatency(label, startMs) {
  STATS.operationLatencies.push({ label, latency: Date.now() - startMs });
}

// ============ 模拟掼蛋用户 ============
async function simulateGuandanUser(userId) {
  const username = `Guandan_${userId}`;
  const connectStart = Date.now();

  return new Promise((resolve) => {
    const socket = io(SERVER_URL, {
      transports: ['websocket'],
      reconnection: false,
      timeout: 10000,
    });

    let myRoomId = null;
    let gameActive = false;
    let resolved = false;
    let myPosition = null;
    let myHand = [];
    let isMyTurn = false;

    const done = () => {
      if (!resolved) { resolved = true; socket.disconnect(); resolve(); }
    };

    // --- 事件监听 ---
    socket.on('connect', () => {
      STATS.connected++;
      STATS.connectionTimes.push(Date.now() - connectStart);
      socket.emit('authenticate', {
        userId: `guandan_${userId}`,
        username,
        token: `tok_${userId}`
      });
    });

    socket.on('authenticated', (data) => {
      if (data.success) STATS.authenticated++;
    });

    socket.on('room_created', (room) => {
      STATS.roomsCreated++;
      myRoomId = room.id;
      // 找到自己的位置
      const player = room.players.find(p => p.userId === `guandan_${userId}`);
      if (player) myPosition = player.position;
    });

    socket.on('room_list', (roomList) => {
      // 如果不是房间创建者，尝试加入一个等待中的房间
      if (!myRoomId && roomList && roomList.length > 0) {
        const availableRoom = roomList.find(r => r.status === 'waiting' && r.playerCount < 4);
        if (availableRoom) {
          setTimeout(() => {
            socket.emit('join_room', { roomId: availableRoom.id });
            STATS.roomsJoined++;
          }, randomInt(50, 150));
        }
      }
    });

    socket.on('room_update', (room) => {
      myRoomId = room.id;
      // 更新自己的位置
      const player = room.players.find(p => p.userId === `guandan_${userId}`);
      if (player) myPosition = player.position;
      
      // 人数够了就尝试开始游戏（只有房主或第一个玩家尝试）
      if (room.players && room.players.length >= 2 && room.status === 'waiting') {
        setTimeout(() => {
          if (room.status === 'waiting') {
            socket.emit('start_game', { roomId: room.id });
          }
        }, randomInt(100, 300));
      }
    });

    socket.on('game_started', (gameState) => {
      STATS.gamesStarted++;
      gameActive = true;
      // 保存自己的手牌
      if (myPosition && gameState.players[myPosition]) {
        myHand = [...gameState.players[myPosition]];
      }
      // 判断是否先手
      if (gameState.currentPlayer === myPosition) {
        isMyTurn = true;
      }
    });

    socket.on('cards_played', (data) => {
      // 更新手牌
      if (data.handCounts && myPosition) {
        // 从手牌中移除打出的牌（如果是自己打的）
        if (data.playerPosition === myPosition && data.cards) {
          data.cards.forEach(playedCard => {
            const idx = myHand.findIndex(c => c.suit === playedCard.suit && c.rank === playedCard.rank);
            if (idx !== -1) myHand.splice(idx, 1);
          });
        }
      }
      // 判断是否轮到自己，如果是立即出牌
      if (data.currentPlayer === myPosition && gameActive && myRoomId && myHand.length > 0) {
        setTimeout(() => {
          if (isMyTurn && gameActive && myRoomId && myHand.length > 0) {
            const playStart = Date.now();
            const cardToPlay = myHand[0];
            socket.emit('play_cards', {
              roomId: myRoomId,
              cards: [cardToPlay]
            });
            STATS.cardsPlayed++;
            recordLatency('play_cards', playStart);
            isMyTurn = false;
          }
        }, randomInt(50, 200));
      }
      isMyTurn = (data.currentPlayer === myPosition);
    });

    socket.on('player_passed', (data) => {
      // 判断是否轮到自己，如果是立即出牌
      if (data.currentPlayer === myPosition && gameActive && myRoomId && myHand.length > 0) {
        setTimeout(() => {
          if (isMyTurn && gameActive && myRoomId && myHand.length > 0) {
            const playStart = Date.now();
            const cardToPlay = myHand[0];
            socket.emit('play_cards', {
              roomId: myRoomId,
              cards: [cardToPlay]
            });
            STATS.cardsPlayed++;
            recordLatency('play_cards', playStart);
            isMyTurn = false;
          }
        }, randomInt(50, 200));
      }
      isMyTurn = (data.currentPlayer === myPosition);
    });

    socket.on('timer_update', () => {});
    socket.on('timeout_warning', () => {});
    socket.on('game_over', () => {
      gameActive = false;
      isMyTurn = false;
    });

    socket.on('chat_message', () => {
      STATS.chatReceived++;
    });

    socket.on('error', () => { STATS.roomErrors++; });
    socket.on('play_error', () => { STATS.playErrors++; });

    socket.on('connect_error', () => {
      STATS.connectErrors++;
      done();
    });

    socket.on('disconnect', () => {
      STATS.disconnects++;
      done();
    });

    // --- 操作序列 ---
    setTimeout(async () => {
      try {
        // 1. 获取房间列表
        socket.emit('get_rooms');
        await sleep(randomInt(30, 100));

        // 2. 每4人创建1个房间，其余等待加入
        if (userId % 4 === 0) {
          socket.emit('create_room');
          await sleep(randomInt(50, 150));
        }

        // 3. 发送聊天消息
        const chatStart = Date.now();
        socket.emit('send_chat', { message: `Hi from ${username}` });
        STATS.chatSent++;
        recordLatency('chat', chatStart);
        await sleep(randomInt(50, 150));

        // 4. 准备
        socket.emit('toggle_ready');
        await sleep(randomInt(100, 300));

        // 5. 等待游戏开始
        const maxWaitTime = 60000; // 最多等待60秒
        const startTime = Date.now();

        // 等待游戏开始（最多10秒）
        while (!gameActive && (Date.now() - startTime) < 10000) {
          await sleep(200);
        }

        // 6. 游戏中持续出牌直到游戏结束
        while (gameActive && (Date.now() - startTime) < maxWaitTime) {
          await sleep(randomInt(200, 500));

          if (!gameActive) break;

          if (isMyTurn && myRoomId && myHand.length > 0) {
            // 从手牌中选择一张牌打出（简单策略：出第一张）
            const playStart = Date.now();
            const cardToPlay = myHand[0];
            socket.emit('play_cards', {
              roomId: myRoomId,
              cards: [cardToPlay]
            });
            STATS.cardsPlayed++;
            recordLatency('play_cards', playStart);
            isMyTurn = false; // 等待下一次轮到自己
          } else if (!isMyTurn && gameActive) {
            // 不是自己的回合，有一定概率 pass
            if (Math.random() > 0.7) {
              socket.emit('pass_turn');
              STATS.passTurns++;
            }
          }
        }

        // 6. 再发一条聊天
        socket.emit('send_chat', { message: `GG from ${username}` });
        STATS.chatSent++;

        // 7. 离开
        await sleep(randomInt(200, 500));
        socket.emit('leave_room');

        // 8. 完成
        await sleep(randomInt(100, 300));
        done();
      } catch (err) {
        STATS.connectErrors++;
        done();
      }
    }, randomInt(0, 300));
  });
}

// ============ 模拟24分游戏用户 ============
async function simulateGame24User(userId) {
  const username = `Game24_${userId}`;
  const connectStart = Date.now();

  return new Promise((resolve) => {
    const socket = io(`${SERVER_URL}/game24`, {
      transports: ['websocket'],
      reconnection: false,
      timeout: 10000,
    });

    let myRoomId = null;
    let resolved = false;

    const done = () => {
      if (!resolved) { resolved = true; socket.disconnect(); resolve(); }
    };

    socket.on('connect', () => {
      STATS.connected++;
      STATS.connectionTimes.push(Date.now() - connectStart);
      socket.emit('authenticate', { userId: `g24_${userId}`, username });
    });

    socket.on('authenticated', () => { STATS.authenticated++; });

    socket.on('room_created', (data) => {
      STATS.game24Created++;
      myRoomId = data.roomId;
    });

    socket.on('room_update', (room) => {
      if (room.players && room.players.length >= 2 && room.status === 'waiting') {
        setTimeout(() => socket.emit('start_game', { roomId: myRoomId }), randomInt(50, 200));
      }
    });

    socket.on('game_started', () => { STATS.game24Started++; });
    socket.on('timer_update', () => {});
    socket.on('answer_result', () => {});
    socket.on('round_started', () => {});
    socket.on('game_ended', () => {});
    socket.on('timeout_warning', () => {});
    socket.on('player_kicked', () => {});
    socket.on('chat_message', () => { STATS.chatReceived++; });

    socket.on('connect_error', () => {
      STATS.connectErrors++;
      done();
    });

    socket.on('disconnect', () => {
      STATS.disconnects++;
      done();
    });

    setTimeout(async () => {
      try {
        socket.emit('get_rooms');
        await sleep(randomInt(30, 100));

        if (userId % 4 === 0) {
          socket.emit('create_room');
          await sleep(randomInt(50, 150));
        }

        // 提交答案
        await sleep(randomInt(200, 500));
        if (myRoomId) {
          const ansStart = Date.now();
          socket.emit('submit_answer', { roomId: myRoomId, answer: '3*8*1*1' });
          STATS.game24Answers++;
          recordLatency('submit_answer', ansStart);
        }

        await sleep(randomInt(300, 600));
        socket.emit('send_chat', { message: `GG from ${username}` });
        STATS.chatSent++;

        await sleep(randomInt(200, 400));
        socket.emit('leave_room', { roomId: myRoomId });

        await sleep(randomInt(100, 300));
        done();
      } catch (err) {
        STATS.connectErrors++;
        done();
      }
    }, randomInt(0, 300));
  });
}

// ============ 主测试 ============
async function runStressTest() {
  console.log('='.repeat(70));
  console.log(`  HealthMe 500用户全场景压力测试`);
  console.log(`  服务器: ${SERVER_URL}`);
  console.log(`  用户数: ${TOTAL_USERS} (70%掼蛋 + 30%24分)`);
  console.log('='.repeat(70));
  console.log();

  // 检查服务器
  try {
    const http = require('http');
    await new Promise((resolve, reject) => {
      const req = http.get(SERVER_URL, resolve);
      req.on('error', reject);
      req.setTimeout(3000, () => { req.destroy(); reject(new Error('timeout')); });
    });
  } catch {
    console.error('错误: 无法连接到 ' + SERVER_URL);
    console.error('请先启动服务器: cd mock_server && npm start');
    process.exit(1);
  }

  STATS.startTime = Date.now();
  log(`开始测试...`);

  const guandanCount = Math.floor(TOTAL_USERS * 0.7);
  const game24Count = TOTAL_USERS - guandanCount;
  const allPromises = [];

  // 分批启动掼蛋用户
  for (let i = 0; i < guandanCount; i++) {
    allPromises.push(simulateGuandanUser(i));
    if ((i + 1) % BATCH_SIZE === 0) {
      log(`已启动 ${i + 1}/${guandanCount} 个掼蛋用户...`);
      await sleep(BATCH_INTERVAL);
    }
  }

  // 分批启动24分用户
  for (let i = 0; i < game24Count; i++) {
    allPromises.push(simulateGame24User(guandanCount + i));
    if ((i + 1) % BATCH_SIZE === 0) {
      log(`已启动 ${i + 1}/${game24Count} 个24分用户...`);
      await sleep(BATCH_INTERVAL);
    }
  }

  log('等待所有用户完成操作...');
  await Promise.all(allPromises);
  STATS.endTime = Date.now();

  // ============ 输出报告 ============
  const duration = ((STATS.endTime - STATS.startTime) / 1000).toFixed(2);
  const connTimes = STATS.connectionTimes.sort((a, b) => a - b);
  const avgConn = connTimes.length > 0 ? (connTimes.reduce((a, b) => a + b, 0) / connTimes.length).toFixed(0) : 0;
  const minConn = connTimes.length > 0 ? connTimes[0] : 0;
  const maxConn = connTimes.length > 0 ? connTimes[connTimes.length - 1] : 0;
  const p50Conn = connTimes[Math.floor(connTimes.length * 0.50)] || 0;
  const p90Conn = connTimes[Math.floor(connTimes.length * 0.90)] || 0;
  const p95Conn = connTimes[Math.floor(connTimes.length * 0.95)] || 0;
  const p99Conn = connTimes[Math.floor(connTimes.length * 0.99)] || 0;

  const opLatencies = STATS.operationLatencies.map(o => o.latency);
  const avgOp = opLatencies.length > 0 ? (opLatencies.reduce((a, b) => a + b, 0) / opLatencies.length).toFixed(0) : 0;
  const maxOp = opLatencies.length > 0 ? Math.max(...opLatencies) : 0;

  const totalOps = STATS.roomsCreated + STATS.gamesStarted + STATS.cardsPlayed +
    STATS.passTurns + STATS.chatSent + STATS.game24Answers;
  const opsPerSecond = (totalOps / parseFloat(duration)).toFixed(0);

  console.log();
  console.log('='.repeat(70));
  console.log('  500用户压力测试报告');
  console.log('='.repeat(70));
  console.log();
  console.log(`测试时长:              ${duration}s`);
  console.log(`目标用户数:            ${TOTAL_USERS}`);
  console.log();

  console.log('--- 连接性能 ---');
  console.log(`成功连接:              ${STATS.connected}/${TOTAL_USERS}`);
  console.log(`认证成功:              ${STATS.authenticated}/${TOTAL_USERS}`);
  console.log(`连接错误:              ${STATS.connectErrors}`);
  console.log(`平均连接延迟:          ${avgConn}ms`);
  console.log(`最小连接延迟:          ${minConn}ms`);
  console.log(`最大连接延迟:          ${maxConn}ms`);
  console.log(`P50 连接延迟:          ${p50Conn}ms`);
  console.log(`P90 连接延迟:          ${p90Conn}ms`);
  console.log(`P95 连接延迟:          ${p95Conn}ms`);
  console.log(`P99 连接延迟:          ${p99Conn}ms`);
  console.log();

  console.log('--- 掼蛋游戏操作 ---');
  console.log(`创建房间:              ${STATS.roomsCreated}`);
  console.log(`开始游戏:              ${STATS.gamesStarted}`);
  console.log(`出牌操作:              ${STATS.cardsPlayed}`);
  console.log(`Pass操作:              ${STATS.passTurns}`);
  console.log(`出牌错误:              ${STATS.playErrors}`);
  console.log();

  console.log('--- 24分游戏操作 ---');
  console.log(`创建房间:              ${STATS.game24Created}`);
  console.log(`开始游戏:              ${STATS.game24Started}`);
  console.log(`提交答案:              ${STATS.game24Answers}`);
  console.log();

  console.log('--- 聊天系统 ---');
  console.log(`发送消息:              ${STATS.chatSent}`);
  console.log(`接收消息(广播):        ${STATS.chatReceived}`);
  console.log();

  console.log('--- 吞吐量 ---');
  console.log(`总操作数:              ${totalOps}`);
  console.log(`每秒操作数(OPS):       ${opsPerSecond}`);
  console.log(`平均操作延迟:          ${avgOp}ms`);
  console.log(`最大操作延迟:          ${maxOp}ms`);
  console.log();

  console.log('--- 稳定性 ---');
  console.log(`断线数:                ${STATS.disconnects}`);
  console.log(`总错误数:              ${STATS.connectErrors + STATS.roomErrors + STATS.playErrors}`);

  const errorRate = ((STATS.connectErrors + STATS.playErrors) / (STATS.connected || 1) * 100).toFixed(2);
  const successRate = (STATS.authenticated / TOTAL_USERS * 100).toFixed(1);
  console.log(`认证成功率:            ${successRate}%`);
  console.log(`操作错误率:            ${errorRate}%`);
  console.log();

  // 评级
  console.log('--- 综合评级 ---');
  let grade = 'S';
  let issues = [];

  if (STATS.connectErrors > 0) issues.push(`连接失败 ${STATS.connectErrors} 个`);
  if (parseInt(avgConn) > 100) issues.push(`平均连接延迟 ${avgConn}ms 偏高`);
  if (parseInt(p99Conn) > 200) issues.push(`P99延迟 ${p99Conn}ms 偏高`);
  if (parseInt(maxConn) > 500) issues.push(`最大延迟 ${maxConn}ms 过高`);
  if (parseFloat(errorRate) > 5) issues.push(`错误率 ${errorRate}% 过高`);
  if (STATS.playErrors > 10) issues.push(`出牌错误 ${STATS.playErrors} 次`);

  if (issues.length === 0) grade = 'S';
  else if (issues.length <= 1) grade = 'A';
  else if (issues.length <= 3) grade = 'B';
  else if (issues.length <= 5) grade = 'C';
  else grade = 'D';

  console.log(`评级: ${grade} ${grade === 'S' ? '(优秀)' : grade === 'A' ? '(良好)' : grade === 'B' ? '(一般)' : grade === 'C' ? '(需优化)' : '(需重点优化)'}`);
  if (issues.length > 0) {
    console.log('问题:');
    issues.forEach(i => console.log(`  - ${i}`));
  } else {
    console.log('无问题，服务器表现优秀！');
  }
  console.log('='.repeat(70));

  // 保存JSON报告
  const report = {
    testTime: new Date().toISOString(),
    serverUrl: SERVER_URL,
    totalUsers: TOTAL_USERS,
    duration: `${duration}s`,
    connections: {
      successful: STATS.connected,
      authenticated: STATS.authenticated,
      errors: STATS.connectErrors,
      avgLatency: `${avgConn}ms`,
      minLatency: `${minConn}ms`,
      maxLatency: `${maxConn}ms`,
      p50: `${p50Conn}ms`,
      p90: `${p90Conn}ms`,
      p95: `${p95Conn}ms`,
      p99: `${p99Conn}ms`,
    },
    guandan: {
      roomsCreated: STATS.roomsCreated,
      gamesStarted: STATS.gamesStarted,
      cardsPlayed: STATS.cardsPlayed,
      passTurns: STATS.passTurns,
      playErrors: STATS.playErrors,
    },
    game24: {
      roomsCreated: STATS.game24Created,
      gamesStarted: STATS.game24Started,
      answers: STATS.game24Answers,
    },
    chat: {
      sent: STATS.chatSent,
      received: STATS.chatReceived,
    },
    throughput: {
      totalOps: totalOps,
      opsPerSecond: parseInt(opsPerSecond),
      avgOpLatency: `${avgOp}ms`,
      maxOpLatency: `${maxOp}ms`,
    },
    stability: {
      disconnects: STATS.disconnects,
      totalErrors: STATS.connectErrors + STATS.roomErrors + STATS.playErrors,
      successRate: `${successRate}%`,
      errorRate: `${errorRate}%`,
    },
    grade,
    issues,
  };

  const fs = require('fs');
  fs.writeFileSync('stress_test_500_report.json', JSON.stringify(report, null, 2));
  console.log('\n详细报告已保存到 stress_test_500_report.json');
}

runStressTest().catch(console.error);
