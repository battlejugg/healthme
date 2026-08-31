const express = require('express');
const http = require('http');
const { Server } = require('socket.io');
const cors = require('cors');
const cluster = require('cluster');
const persistence = require('./persistence');

// 性能监控
const metrics = {
  startTime: Date.now(),
  requests: 0,
  connections: 0,
  activeConnections: 0,
  errors: 0,
  memorySnapshots: []
};

// 内存监控（每 30 秒记录一次）
setInterval(() => {
  const memUsage = process.memoryUsage();
  metrics.memorySnapshots.push({
    timestamp: Date.now(),
    rss: Math.round(memUsage.rss / 1024 / 1024),
    heapUsed: Math.round(memUsage.heapUsed / 1024 / 1024),
    heapTotal: Math.round(memUsage.heapTotal / 1024 / 1024),
    external: Math.round(memUsage.external / 1024 / 1024)
  });
  
  // 只保留最近 100 个快照
  if (metrics.memorySnapshots.length > 100) {
    metrics.memorySnapshots.shift();
  }
  
  // 内存告警（超过 1GB）
  if (memUsage.heapUsed > 1024 * 1024 * 1024) {
    console.warn(`[Worker ${cluster.worker?.id || 'single'}] ⚠️ 内存使用过高: ${Math.round(memUsage.heapUsed / 1024 / 1024)}MB`);
  }
}, 30000);

// 连接数限制
const MAX_CONNECTIONS = process.env.MAX_CONNECTIONS || 10000;
let currentConnections = 0;

const app = express();

// 请求限流（优化版：O(1) 计数器）
const rateLimits = new Map();
const RATE_LIMIT_WINDOW = 60000; // 1 分钟
const RATE_LIMIT_MAX = 1000000; // 压力测试期间提高到 1000000 个请求/分钟
const MAX_RATE_LIMIT_ENTRIES = 10000; // 防止内存泄漏：最多记录 10000 个 IP

app.use((req, res, next) => {
  metrics.requests++;
  
  // 优化的 IP 限流：使用计数器而非数组
  const ip = req.ip || req.connection.remoteAddress;
  const now = Date.now();
  
  let record = rateLimits.get(ip);
  if (!record || now - record.windowStart > RATE_LIMIT_WINDOW) {
    // 新窗口
    record = { count: 1, windowStart: now };
    
    // 防止内存泄漏：如果超过最大条目数，清理最旧的记录
    if (rateLimits.size >= MAX_RATE_LIMIT_ENTRIES) {
      const oldestKey = rateLimits.keys().next().value;
      rateLimits.delete(oldestKey);
    }
    
    rateLimits.set(ip, record);
  } else {
    // 同一窗口内
    record.count++;
  }
  
  if (record.count > RATE_LIMIT_MAX) {
    metrics.errors++;
    return res.status(429).json({ error: 'Too many requests' });
  }
  
  next();
});

// 定期清理过期的限流记录（每 5 分钟）
setInterval(() => {
  const now = Date.now();
  for (const [ip, record] of rateLimits.entries()) {
    if (now - record.windowStart > RATE_LIMIT_WINDOW) {
      rateLimits.delete(ip);
    }
  }
}, 300000);

app.use(cors());

// 增强的健康检查端点
app.get('/health', (req, res) => {
  const memUsage = process.memoryUsage();
  res.json({
    status: 'ok',
    uptime: process.uptime(),
    worker: cluster.worker?.id || 'single',
    pid: process.pid,
    connections: {
      current: metrics.activeConnections,
      max: MAX_CONNECTIONS
    },
    memory: {
      rss: Math.round(memUsage.rss / 1024 / 1024),
      heapUsed: Math.round(memUsage.heapUsed / 1024 / 1024),
      heapTotal: Math.round(memUsage.heapTotal / 1024 / 1024)
    },
    metrics: {
      requests: metrics.requests,
      errors: metrics.errors,
      uptime: Math.round((Date.now() - metrics.startTime) / 1000)
    }
  });
});

// 性能指标端点
app.get('/metrics', (req, res) => {
  const memUsage = process.memoryUsage();
  res.json({
    worker: cluster.worker?.id || 'single',
    pid: process.pid,
    uptime: process.uptime(),
    connections: {
      current: metrics.activeConnections,
      total: metrics.connections,
      max: MAX_CONNECTIONS
    },
    requests: metrics.requests,
    errors: metrics.errors,
    errorRate: metrics.requests > 0 ? (metrics.errors / metrics.requests * 100).toFixed(2) + '%' : '0%',
    memory: {
      rss: Math.round(memUsage.rss / 1024 / 1024) + 'MB',
      heapUsed: Math.round(memUsage.heapUsed / 1024 / 1024) + 'MB',
      heapTotal: Math.round(memUsage.heapTotal / 1024 / 1024) + 'MB',
      external: Math.round(memUsage.external / 1024 / 1024) + 'MB'
    },
    memoryHistory: metrics.memorySnapshots.slice(-10) // 最近 10 个快照
  });
});

const server = http.createServer(app);

// 连接数监控
server.on('connection', (socket) => {
  currentConnections++;
  metrics.connections++;
  metrics.activeConnections++;
  
  // 连接数告警
  if (currentConnections > MAX_CONNECTIONS * 0.8) {
    console.warn(`[Worker ${cluster.worker?.id || 'single'}] ⚠️ 连接数接近上限: ${currentConnections}/${MAX_CONNECTIONS}`);
  }
  
  // 超过限制则拒绝连接
  if (currentConnections > MAX_CONNECTIONS) {
    console.error(`[Worker ${cluster.worker?.id || 'single'}] ❌ 连接数超过限制，拒绝连接`);
    socket.destroy();
    return;
  }
  
  socket.on('close', () => {
    currentConnections--;
    metrics.activeConnections--;
  });
});

// 优雅关闭
let isShuttingDown = false;
process.on('SIGTERM', () => {
  console.log(`[Worker ${cluster.worker?.id || 'single'}] 收到 SIGTERM 信号，开始优雅关闭...`);
  isShuttingDown = true;
  
  // 停止接受新连接
  server.close(() => {
    console.log(`[Worker ${cluster.worker?.id || 'single'}] 服务器已关闭`);
    process.exit(0);
  });
  
  // 10 秒后强制退出
  setTimeout(() => {
    console.error(`[Worker ${cluster.worker?.id || 'single'}] 强制退出`);
    process.exit(1);
  }, 10000);
});

process.on('SIGINT', () => {
  console.log(`[Worker ${cluster.worker?.id || 'single'}] 收到 SIGINT 信号，开始优雅关闭...`);
  isShuttingDown = true;
  
  server.close(() => {
    console.log(`[Worker ${cluster.worker?.id || 'single'}] 服务器已关闭`);
    process.exit(0);
  });
  
  setTimeout(() => {
    console.error(`[Worker ${cluster.worker?.id || 'single'}] 强制退出`);
    process.exit(1);
  }, 10000);
});

// 未捕获异常处理（防止崩溃无日志）
process.on('uncaughtException', (err) => {
  console.error(`[Worker ${cluster.worker?.id || 'single'}] ❌ 未捕获异常:`, err);
  console.error(`[Worker ${cluster.worker?.id || 'single'}] 堆栈:`, err.stack);
  // 记录后优雅退出
  setTimeout(() => process.exit(1), 1000);
});

process.on('unhandledRejection', (reason, promise) => {
  console.error(`[Worker ${cluster.worker?.id || 'single'}] ❌ 未处理的 Promise 拒绝:`, reason);
});

// WebSocket 连接监控
let wsConnections = new Map();
let wsConnectionId = 0;
const MAX_WS_CONNECTIONS = 50000; // 防止内存泄漏：最多记录 50000 个连接

// Redis 配置（集群模式）
let io;
let redisClient = null;

async function initSocketIO() {
  // 尝试连接 Redis
  try {
    const { createClient } = await import('redis');
    const { createAdapter } = await import('@socket.io/redis-adapter');
    
    redisClient = createClient({ 
      url: process.env.REDIS_URL || 'redis://localhost:6379',
      socket: { connectTimeout: 3000, reconnectStrategy: false }
    });
    
    await redisClient.connect();
    console.log(`[Worker ${cluster.worker?.id || 'single'}] Redis 连接成功`);
    
    const pubClient = redisClient.duplicate();
    const subClient = redisClient.duplicate();
    
    pubClient.on('error', () => {});
    subClient.on('error', () => {});
    redisClient.on('error', () => {});
    
    io = new Server(server, {
      cors: {
        origin: "*",
        methods: ["GET", "POST"]
      },
      transports: ['websocket'],  // 高并发场景下禁用 polling，只使用 websocket
      pingInterval: 15000,        // 折中配置：15 秒，平衡 WebSocket 稳定性和 HTTP 性能
      pingTimeout: 10000,         // 折中配置：10 秒
      maxHttpBufferSize: 1e6,     // 1MB
      perMessageDeflate: false,   // 禁用压缩，减少 CPU 开销
      connectTimeout: 10000,      // 连接超时 10 秒
      upgradeTimeout: 5000,       // 升级超时 5 秒
      allowUpgrades: true,        // 允许从 polling 升级到 websocket
      httpCompression: {
        threshold: 0              // 禁用 HTTP 压缩，减少延迟
      },
      adapter: createAdapter(pubClient, subClient)
    });
    
    console.log(`[Worker ${cluster.worker?.id || 'single'}] Socket.IO 使用 Redis Adapter`);
  } catch (err) {
    console.log(`[Worker ${cluster.worker?.id || 'single'}] Redis 不可用，使用默认 Adapter: ${err.message}`);
    redisClient = null;
    io = new Server(server, {
      cors: {
        origin: "*",
        methods: ["GET", "POST"]
      },
      transports: ['websocket'],  // 高并发场景下禁用 polling，只使用 websocket
      pingInterval: 15000,        // 折中配置：15 秒，平衡 WebSocket 稳定性和 HTTP 性能
      pingTimeout: 10000,         // 折中配置：10 秒
      maxHttpBufferSize: 1e6,     // 1MB
      perMessageDeflate: false,   // 禁用压缩，减少 CPU 开销
      connectTimeout: 10000,      // 连接超时 10 秒
      upgradeTimeout: 5000,       // 升级超时 5 秒
      allowUpgrades: true,        // 允许从 polling 升级到 websocket
      httpCompression: {
        threshold: 0              // 禁用 HTTP 压缩，减少延迟
      }
    });
  }
  
  // WebSocket 连接监控
  io.on('connection', (socket) => {
    // 检查连接数限制
    if (wsConnections.size >= MAX_WS_CONNECTIONS) {
      console.warn(`[Worker ${cluster.worker?.id || 'single'}] WebSocket 连接数已达上限: ${wsConnections.size}/${MAX_WS_CONNECTIONS}`);
      socket.disconnect(true);
      return;
    }
    
    wsConnectionId++;
    const connId = wsConnectionId;
    wsConnections.set(connId, { socket, connectTime: Date.now() });
    
    socket.on('disconnect', () => {
      wsConnections.delete(connId);
    });
    
    socket.on('error', (err) => {
      console.error(`[Worker ${cluster.worker?.id || 'single'}] WebSocket 错误:`, err.message);
      wsConnections.delete(connId);
    });
  });
  
  io.engine.on('connection_error', (err) => {
    console.error(`[Worker ${cluster.worker?.id || 'single'}] WebSocket 连接错误:`, err.message);
  });
  
  // 定期清理断开的连接（缩短到 10 秒，更快释放内存）
  setInterval(() => {
    const now = Date.now();
    for (const [id, conn] of wsConnections.entries()) {
      if (!conn.socket.connected) {
        wsConnections.delete(id);
      }
    }
  }, 10000);
  
  return io;
}

// 存储房间和游戏状态
const rooms = persistence.loadRooms();
const games = new Map();
const users = new Map();
const playerTimeouts = new Map(); // 存储玩家超时次数 {roomId: {position: count}}
const MAX_TIMEOUT_COUNT = 3; // 最大超时次数，超过则踢出

// 房间变化时持久化
function persistRooms() {
  persistence.saveRooms(rooms);
}

// 全局游戏定时器（单一定时器管理所有游戏）
let globalGameTimer = null;
function startGlobalGameTimer() {
  if (globalGameTimer) return;
  globalGameTimer = setInterval(() => {
    // 处理所有掼蛋游戏
    for (const [roomId, game] of games) {
      if (game.status !== 'playing') continue;
      
      game.timeRemaining--;
      
      io.to(roomId).emit('timer_update', {
        currentPlayer: game.currentPlayer,
        timeRemaining: game.timeRemaining
      });
      
      if (game.timeRemaining <= 0) {
        const currentPlayer = game.currentPlayer;
        const timeoutCount = incrementPlayerTimeout(roomId, currentPlayer);
        
        if (timeoutCount >= MAX_TIMEOUT_COUNT) {
          console.log(`[踢出触发] 房间 ${roomId}, 玩家 ${currentPlayer} 达到最大超时次数 ${MAX_TIMEOUT_COUNT}`);
          kickTimeoutPlayer(roomId, currentPlayer);
          
          if (game.status === 'playing') {
            game.timeRemaining = 30;
            io.to(roomId).emit('timeout_warning', {
              message: `玩家 ${currentPlayer} 因多次超时被踢出`,
              currentPlayer: game.currentPlayer
            });
          }
          continue;
        }
        
        io.to(roomId).emit('timeout_warning', {
          position: currentPlayer,
          timeoutCount: timeoutCount,
          maxTimeoutCount: MAX_TIMEOUT_COUNT,
          message: `玩家 ${currentPlayer} 超时 (${timeoutCount}/${MAX_TIMEOUT_COUNT})，再超时 ${MAX_TIMEOUT_COUNT - timeoutCount} 次将被踢出`
        });
        
        game.passCount++;
        if (game.passCount >= game.activePlayers.length - 1) {
          game.lastPlay = null;
          game.lastPlayer = null;
          game.passCount = 0;
        }
        switchToNextPlayer(game);
        
        io.to(roomId).emit('player_passed', {
          playerId: 'timeout',
          playerPosition: currentPlayer,
          currentPlayer: game.currentPlayer,
          timeRemaining: game.timeRemaining,
          lastPlay: game.lastPlay,
          lastPlayer: game.lastPlayer,
          isTimeout: true
        });
      }
    }
    
    // 处理所有24分游戏
    for (const [roomId, game] of game24Games) {
      if (game.status !== 'playing') continue;
      
      game.timeRemaining--;
      
      io.of('/game24').to(roomId).emit('timer_update', {
        timeRemaining: game.timeRemaining,
        round: game.round
      });
      
      if (game.timeRemaining === 5) {
        io.of('/game24').to(roomId).emit('timeout_warning', {
          message: '剩余5秒，请尽快答题！'
        });
      }
      
      if (game.timeRemaining <= 0) {
        const room = game24Rooms.get(roomId);
        if (room) {
          room.players.forEach(p => {
            if (!game.playerAnswers[p.userId]) {
              if (!game24PlayerTimeouts.has(roomId)) {
                game24PlayerTimeouts.set(roomId, {});
              }
              const timeouts = game24PlayerTimeouts.get(roomId);
              timeouts[p.userId] = (timeouts[p.userId] || 0) + 1;
              
              console.log(`[24分超时] 玩家 ${p.userId} (${p.nickname}) 超时次数: ${timeouts[p.userId]}/${MAX_TIMEOUT_COUNT}`);
              
              if (timeouts[p.userId] >= MAX_TIMEOUT_COUNT) {
                console.log(`[24分踢出] 玩家 ${p.userId} (${p.nickname}) 因多次超时被踢出`);
                
                const playerIndex = room.players.findIndex(pl => pl.userId === p.userId);
                if (playerIndex !== -1) {
                  room.players.splice(playerIndex, 1);
                }
                
                io.of('/game24').to(roomId).emit('player_kicked', {
                  userId: p.userId,
                  nickname: p.nickname,
                  reason: 'timeout',
                  timeoutCount: MAX_TIMEOUT_COUNT
                });
              }
            }
          });
        }
        
        nextGame24Round(roomId);
      }
    }
    
    // 如果没有活跃游戏，停止全局定时器
    const hasActiveGames = Array.from(games.values()).some(g => g.status === 'playing') ||
                           Array.from(game24Games.values()).some(g => g.status === 'playing');
    if (!hasActiveGames && globalGameTimer) {
      clearInterval(globalGameTimer);
      globalGameTimer = null;
    }
  }, 1000);
}

// 断线重连相关
const disconnectedPlayers = new Map(); // socketId -> {userId, username, position, roomId, disconnectTime}
const DISCONNECT_TIMEOUT = 60000; // 60秒后清除断线状态

// 切换到下一个玩家
function switchToNextPlayer(game) {
  const positions = ['SELF', 'RIGHT', 'TOP', 'LEFT'];
  const activePositions = game.activePlayers;
  const currentIndex = activePositions.indexOf(game.currentPlayer);
  const nextIndex = (currentIndex + 1) % activePositions.length;
  game.currentPlayer = activePositions[nextIndex];
  game.timeRemaining = 30;
}

// 初始化玩家超时计数
function initPlayerTimeouts(roomId) {
  playerTimeouts.set(roomId, { SELF: 0, RIGHT: 0, TOP: 0, LEFT: 0 });
}

// 增加玩家超时计数
function incrementPlayerTimeout(roomId, position) {
  if (!playerTimeouts.has(roomId)) {
    initPlayerTimeouts(roomId);
  }
  const timeouts = playerTimeouts.get(roomId);
  timeouts[position] = (timeouts[position] || 0) + 1;
  console.log(`[超时警告] 房间 ${roomId}, 玩家 ${position} 超时次数: ${timeouts[position]}/${MAX_TIMEOUT_COUNT}`);
  return timeouts[position];
}

// 重置玩家超时计数
function resetPlayerTimeout(roomId, position) {
  if (playerTimeouts.has(roomId)) {
    playerTimeouts.get(roomId)[position] = 0;
  }
}

// 踢出超时玩家
function kickTimeoutPlayer(roomId, position) {
  const game = games.get(roomId);
  const room = rooms.get(roomId);
  if (!game || !room) return;
  
  const playerIndex = room.players.findIndex(p => p.position === position);
  if (playerIndex === -1) return;
  
  const player = room.players[playerIndex];
  console.log(`[踢出玩家] 房间 ${roomId}, 玩家 ${position} (${player.nickname}) 因超时被踢出`);
  
  // 从活跃玩家中移除
  game.activePlayers = game.activePlayers.filter(p => p !== position);
  
  // 如果当前玩家被踢出，切换到下一个
  if (game.currentPlayer === position) {
    switchToNextPlayer(game);
  }
  
  // 从房间中移除玩家
  room.players.splice(playerIndex, 1);
  
  // 通知所有玩家
  io.to(roomId).emit('player_kicked', {
    position,
    nickname: player.nickname,
    reason: 'timeout',
    timeoutCount: MAX_TIMEOUT_COUNT,
    currentPlayer: game.currentPlayer,
    activePlayers: game.activePlayers
  });
  
  // 如果房间人数不足，结束游戏
  if (game.activePlayers.length < 2) {
    console.log(`[游戏结束] 房间 ${roomId} 人数不足，游戏结束`);
    endGame(roomId, game.activePlayers[0] || 'none');
  }
}

// 心跳保活管理
function startHeartbeat(socket) {
  const heartbeatState = { timer: null, missedCount: 0 };
  heartbeats.set(socket.id, heartbeatState);
  
  heartbeatState.timer = setInterval(() => {
    if (!socket.connected) {
      clearInterval(heartbeatState.timer);
      heartbeats.delete(socket.id);
      return;
    }
    
    heartbeatState.missedCount++;
    if (heartbeatState.missedCount >= MAX_MISSED_HEARTBEATS) {
      console.log(`[心跳超时] 玩家 ${socket.id} 连续 ${MAX_MISSED_HEARTBEATS} 次无响应，判定断线`);
      clearInterval(heartbeatState.timer);
      heartbeats.delete(socket.id);
      socket.disconnect(true);
      return;
    }
    
    socket.emit('ping');
  }, HEARTBEAT_INTERVAL);
}

function handlePong(socket) {
  const state = heartbeats.get(socket.id);
  if (state) {
    state.missedCount = 0;
  }
}

// 记录断线玩家状态
function recordDisconnectedPlayer(socketId, roomId, position) {
  const user = users.get(socketId);
  if (!user) return;
  
  disconnectedPlayers.set(socketId, {
    userId: user.userId,
    username: user.username,
    roomId,
    position,
    disconnectTime: Date.now()
  });
  
  console.log(`[断线记录] 玩家 ${user.username} (${position}) 在房间 ${roomId} 断线`);
  
  // 60秒后自动清除断线记录
  setTimeout(() => {
    if (disconnectedPlayers.has(socketId)) {
      disconnectedPlayers.delete(socketId);
      console.log(`[断线清理] 玩家 ${user.username} 断线记录已过期`);
    }
  }, DISCONNECT_TIMEOUT);
}

// 尝试恢复断线玩家
function tryReconnectPlayer(socketId, userId, roomId) {
  // 先尝试按 userId 匹配
  let disconnected = Array.from(disconnectedPlayers.entries()).find(
    ([_, data]) => data.userId === userId && data.roomId === roomId
  );
  
  // 如果 userId 不匹配（匿名用户），尝试按 roomId 匹配
  if (!disconnected && userId && userId.startsWith('anon_')) {
    disconnected = Array.from(disconnectedPlayers.entries()).find(
      ([_, data]) => data.roomId === roomId
    );
  }
  
  if (!disconnected) {
    return null;
  }
  
  const [oldSocketId, data] = disconnected;
  disconnectedPlayers.delete(oldSocketId);
  
  // 更新用户映射
  users.set(socketId, { userId: data.userId, username: data.username });
  
  console.log(`[断线重连] 玩家 ${data.username} 从断线恢复 (旧socket: ${oldSocketId}, 新socket: ${socketId})`);
  
  return data;
}

// 启动游戏倒计时（使用全局定时器）
function startGameTimer(roomId) {
  initPlayerTimeouts(roomId);
  startGlobalGameTimer();
}

// 结束游戏
function endGame(roomId, winnerPosition) {
  const game = games.get(roomId);
  if (!game) return;
  
  game.status = 'ended';

  // 发送游戏结束事件
  io.to(roomId).emit('game_over', {
    winner: winnerPosition,
    scores: game.scores,
    finalHands: Object.fromEntries(
      Object.entries(game.players).map(([pos, hand]) => [pos, hand.length])
    )
  });
  
  console.log(`游戏结束: ${roomId}, 获胜者: ${winnerPosition}`);
  
  // 持久化游戏记录
  const room = rooms.get(roomId);
  if (room) {
    // 为每个玩家保存游戏记录
    room.players.forEach(player => {
      const isWinner = (winnerPosition === 'SELF' && player.position === 'SELF') ||
                       (winnerPosition === 'LEFT' && player.position === 'LEFT') ||
                       (winnerPosition === 'RIGHT' && player.position === 'RIGHT') ||
                       (winnerPosition === 'TOP' && player.position === 'TOP');
      
      persistence.saveGameRecord({
        userId: player.userId,
        gameType: 'guandan',
        gameMode: 'multiplayer',
        result: isWinner ? 'win' : 'lose',
        score: game.scores[player.position] || 0,
        roomId: roomId,
        players: room.players.map(p => ({ userId: p.userId, username: p.nickname }))
      });
      
      // 更新用户统计
      persistence.updateUserStats(player.userId, {
        gameType: 'guandan',
        result: isWinner ? 'win' : 'lose',
        score: game.scores[player.position] || 0
      });
    });
  }
}

// 掼蛋牌型定义
const SUITS = ['SPADES', 'HEARTS', 'CLUBS', 'DIAMONDS'];
const RANKS = ['TWO', 'THREE', 'FOUR', 'FIVE', 'SIX', 'SEVEN', 'EIGHT', 'NINE', 'TEN', 'JACK', 'QUEEN', 'KING', 'ACE'];

function createDeck() {
  const deck = [];
  // 两副牌
  for (let d = 0; d < 2; d++) {
    for (const suit of SUITS) {
      for (let i = 0; i < RANKS.length; i++) {
        deck.push({ suit, rank: i + 2, isJoker: false, isBigJoker: false });
      }
    }
    // 大小王
    deck.push({ suit: 'JOKER', rank: 16, isJoker: true, isBigJoker: false });
    deck.push({ suit: 'JOKER', rank: 17, isJoker: true, isBigJoker: true });
  }
  return deck;
}

function shuffleDeck(deck) {
  const shuffled = [...deck];
  for (let i = shuffled.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [shuffled[i], shuffled[j]] = [shuffled[j], shuffled[i]];
  }
  return shuffled;
}

function dealCards(deck) {
  const hands = { SELF: [], RIGHT: [], TOP: [], LEFT: [] };
  const positions = ['SELF', 'RIGHT', 'TOP', 'LEFT'];
  let cardIndex = 0;
  for (let i = 0; i < 27; i++) {
    for (const pos of positions) {
      if (cardIndex < deck.length) {
        hands[pos].push(deck[cardIndex++]);
      }
    }
  }
  return hands;
}

// 24分游戏相关
const game24Rooms = new Map();
const game24Games = new Map();
const game24PlayerTimeouts = new Map(); // 存储24分游戏玩家超时次数

// 24分游戏倒计时（使用全局定时器）
function startGame24Timer(roomId) {
  game24PlayerTimeouts.set(roomId, {});
  startGlobalGameTimer();
}

// 进入下一回合
function nextGame24Round(roomId) {
  const game = game24Games.get(roomId);
  const room = game24Rooms.get(roomId);
  if (!game || !room) return;
  
  game.round++;
  
  if (game.round > game.totalRounds) {
    // 游戏结束
    game.status = 'ended';
    
    const rankings = Object.entries(game.scores)
      .sort((a, b) => b[1] - a[1])
      .map(([userId, score], index) => ({
        rank: index + 1,
        userId,
        username: room.players.find(p => p.userId === userId)?.nickname || userId,
        score
      }));
    
    io.of('/game24').to(roomId).emit('game_ended', {
      rankings,
      scores: game.scores
    });
    
    console.log(`24分游戏结束: ${roomId}`);
    
    // 持久化 24 分游戏记录和用户统计
    room.players.forEach(player => {
      const playerRank = rankings.find(r => r.userId === player.userId);
      const isWinner = playerRank && playerRank.rank === 1;
      
      persistence.saveGameRecord({
        userId: player.userId,
        gameType: 'game24',
        gameMode: 'multiplayer',
        result: isWinner ? 'win' : 'lose',
        score: game.scores[player.userId] || 0,
        roomId: roomId,
        players: room.players.map(p => ({ userId: p.userId, username: p.nickname }))
      });
      
      persistence.updateUserStats(player.userId, {
        gameType: 'game24',
        result: isWinner ? 'win' : 'lose',
        score: game.scores[player.userId] || 0
      });
    });
  } else {
    // 新回合
    game.cards = [
      Math.floor(Math.random() * 13) + 1,
      Math.floor(Math.random() * 13) + 1,
      Math.floor(Math.random() * 13) + 1,
      Math.floor(Math.random() * 13) + 1
    ];
    game.timeRemaining = 30;
    game.playerAnswers = {};
    
    io.of('/game24').to(roomId).emit('round_started', {
      cards: game.cards,
      timeRemaining: game.timeRemaining,
      round: game.round,
      scores: game.scores
    });
    
    // 重新启动倒计时
    startGame24Timer(roomId);
  }
}

// 启动服务器
async function startServer() {
  // 初始化 Socket.IO（包括 Redis Adapter）
  await initSocketIO();
  
  // 设置 Socket.IO 连接处理
  setupSocketHandlers();
  
  // 优先使用环境变量（PM2 部署），否则使用 Node.js cluster 逻辑
  const PORT = process.env.PORT || 9090;
  const workerId = process.env.PORT ? `pm2-${PORT}` : (cluster.worker?.id || 'single');
  
  server.listen(PORT, '0.0.0.0', () => {
    console.log(`[Worker ${workerId}] Mock server running on port ${PORT}`);
    console.log(`[Worker ${workerId}] WebSocket endpoint: ws://localhost:${PORT}`);
  });
}

// 设置 Socket.IO 事件处理
function setupSocketHandlers() {
  // 主命名空间（掼蛋游戏）
  io.on('connection', (socket) => {
    console.log(`[Worker ${cluster.worker?.id || 'single'}] 用户连接: ${socket.id}`);
    
    // 自动注册匿名用户
    const anonId = `anon_${socket.id}`;
    users.set(socket.id, { userId: anonId, username: '玩家', token: '' });
    
    // 启动心跳保活
    startHeartbeat(socket);

    // 用户认证（可选）
    socket.on('authenticate', (data) => {
      const { token, userId, username } = data;
      users.set(socket.id, { userId, username, token });
      socket.emit('authenticated', { success: true, userId, username });
      console.log(`[Worker ${cluster.worker?.id || 'single'}] 用户认证成功: ${username} (${userId})`);
    });
    
    // 心跳响应
    socket.on('pong', () => {
      handlePong(socket);
    });

    // 获取房间列表
    socket.on('get_rooms', () => {
      const roomList = Array.from(rooms.values()).map(r => ({
        id: r.id,
        status: r.status,
        playerCount: r.players.length,
        maxPlayers: r.maxPlayers,
        creatorId: r.creatorId
      }));
      socket.emit('room_list', roomList);
    });

    // 创建房间
    socket.on('create_room', () => {
      const user = users.get(socket.id);
      if (!user) return;

      const roomId = `room_${Date.now()}_${Math.random().toString(36).substr(2, 9)}`;
      const room = {
        id: roomId,
        status: 'waiting',
        maxPlayers: 4,
        creatorId: user.userId,
        players: [{
          position: 'SELF',
          userId: user.userId,
          nickname: user.username,
          ready: false,
          socketId: socket.id
        }]
      };
      rooms.set(roomId, room);
      persistRooms();
      socket.join(roomId);
      socket.emit('room_created', room);
      console.log(`[Worker ${cluster.worker?.id || 'single'}] 房间创建: ${roomId} by ${user.username}`);
    });

    // 加入房间
    socket.on('join_room', (data) => {
      const { roomId } = data;
      const user = users.get(socket.id);
      const room = rooms.get(roomId);
      
      if (!user || !room) return;
      if (room.players.length >= room.maxPlayers) {
        socket.emit('error', { message: '房间已满' });
        return;
      }

      const positions = ['SELF', 'RIGHT', 'TOP', 'LEFT'];
      const position = positions[room.players.length];
      
      room.players.push({
        position,
        userId: user.userId,
        nickname: user.username,
        ready: false,
        socketId: socket.id
      });
      
      socket.join(roomId);
      io.to(roomId).emit('room_update', room);
      console.log(`[Worker ${cluster.worker?.id || 'single'}] ${user.username} 加入房间 ${roomId}`);
    });

    // 准备/取消准备
    socket.on('toggle_ready', () => {
      const user = users.get(socket.id);
      if (!user) return;

      for (const [roomId, room] of rooms) {
        const player = room.players.find(p => p.userId === user.userId);
        if (player) {
          player.ready = !player.ready;
          io.to(roomId).emit('room_update', room);
          break;
        }
      }
    });

    // 开始游戏
    socket.on('start_game', (data) => {
      const { roomId } = data;
      const room = rooms.get(roomId);
      if (!room || room.players.length < 2) return;

      // 检查是否所有人都准备好了
      const allReady = room.players.every(p => p.ready);
      if (!allReady && room.players.length < 4) {
        // 允许房主强制开始
      }

      room.status = 'playing';
      io.to(roomId).emit('room_update', room);

      // 创建游戏状态
      const deck = shuffleDeck(createDeck());
      const hands = dealCards(deck);
      
      // 确定第一个出牌的玩家（随机）
      const positions = ['SELF', 'RIGHT', 'TOP', 'LEFT'];
      const activePlayers = room.players.map(p => p.position);
      const firstPlayer = activePlayers[Math.floor(Math.random() * activePlayers.length)];
      
      const gameState = {
        roomId,
        status: 'playing',
        levelRank: 2,
        round: 1,
        currentPlayer: firstPlayer,
        players: hands,
        lastPlay: null,
        lastPlayer: null,
        passCount: 0,
        timeRemaining: 30,
        scores: { SELF: 0, RIGHT: 0, TOP: 0, LEFT: 0 },
        activePlayers: activePlayers
      };
      
      games.set(roomId, gameState);
      
      // 发送游戏开始事件给所有玩家
      io.to(roomId).emit('game_started', {
        ...gameState,
        // 每个玩家只看到自己的手牌
        players: {
          SELF: hands.SELF,
          RIGHT: hands.RIGHT.map(() => null), // 隐藏其他玩家手牌
          TOP: hands.TOP.map(() => null),
          LEFT: hands.LEFT.map(() => null)
        }
      });
      
      // 启动服务器端倒计时
      startGameTimer(roomId);
      
      console.log(`[Worker ${cluster.worker?.id || 'single'}] 游戏开始: ${roomId}, 先手: ${firstPlayer}`);
    });

    // 出牌
    socket.on('play_cards', (data) => {
      const { roomId, cards } = data;
      const game = games.get(roomId);
      const room = rooms.get(roomId);
      const user = users.get(socket.id);
      
      if (!game || !room || !user) {
        socket.emit('play_error', { message: '游戏或房间不存在' });
        return;
      }
      
      const player = room.players.find(p => p.socketId === socket.id);
      if (!player) {
        socket.emit('play_error', { message: '玩家不在房间中' });
        return;
      }
      
      if (game.currentPlayer !== player.position) {
        socket.emit('play_error', { 
          message: '不是你的回合', 
          currentPlayer: game.currentPlayer,
          yourPosition: player.position 
        });
        return;
      }
      
      // 验证牌型（简单验证）
      if (!cards || cards.length === 0) {
        socket.emit('play_error', { message: '不能出空牌' });
        return;
      }
      
      // 更新游戏状态
      game.lastPlay = cards;
      game.lastPlayer = game.currentPlayer;
      game.passCount = 0;
      game.timeRemaining = 30;
      
      // 重置该玩家的超时计数
      resetPlayerTimeout(roomId, player.position);
      console.log(`[Worker ${cluster.worker?.id || 'single'}] [重置超时] 玩家 ${player.position} 成功出牌，超时计数重置`);
      
      // 从手牌中移除打出的牌
      const playerHand = game.players[player.position];
      game.players[player.position] = playerHand.filter(card => 
        !cards.some(c => c.suit === card.suit && c.rank === card.rank)
      );
      
      // 检查是否有人出完牌（游戏结束）
      if (game.players[player.position].length === 0) {
        console.log(`[Worker ${cluster.worker?.id || 'single'}] [游戏结束] 玩家 ${player.position} 出完牌`);
        endGame(roomId, player.position);
        return;
      }
      
      // 切换到下一个玩家
      switchToNextPlayer(game);
      
      io.to(roomId).emit('cards_played', {
        playerId: user.userId,
        playerPosition: player.position,
        cards,
        currentPlayer: game.currentPlayer,
        timeRemaining: game.timeRemaining,
        lastPlayer: game.lastPlayer,
        lastPlay: game.lastPlay,
        passCount: game.passCount,
        handCounts: Object.fromEntries(
          Object.entries(game.players).map(([pos, hand]) => [pos, hand.length])
        )
      });
      
      console.log(`[Worker ${cluster.worker?.id || 'single'}] [出牌成功] 玩家 ${player.position} 出牌 ${cards.length} 张，下一位: ${game.currentPlayer}`);
    });

    // 不出
    socket.on('pass_turn', () => {
      const user = users.get(socket.id);
      if (!user) return;

      for (const [roomId, game] of games) {
        const room = rooms.get(roomId);
        const player = room.players.find(p => p.socketId === socket.id);
        if (player && game.currentPlayer === player.position) {
          game.passCount++;
          game.timeRemaining = 30;
          
          // 重置该玩家的超时计数
          resetPlayerTimeout(roomId, player.position);
          console.log(`[Worker ${cluster.worker?.id || 'single'}] [重置超时] 玩家 ${player.position} 选择不出，超时计数重置`);
          
          // 如果所有人都pass了，当前玩家重新出牌
          if (game.passCount >= game.activePlayers.length - 1) {
            game.lastPlay = null;
            game.lastPlayer = null;
            game.passCount = 0;
          }
          
          // 切换到下一个玩家
          switchToNextPlayer(game);
          
          io.to(roomId).emit('player_passed', {
            playerId: user.userId,
            playerPosition: player.position,
            currentPlayer: game.currentPlayer,
            timeRemaining: game.timeRemaining,
            lastPlay: game.lastPlay,
            lastPlayer: game.lastPlayer,
            passCount: game.passCount
          });
          break;
        }
      }
    });

    // 离开房间
    socket.on('leave_room', () => {
      const user = users.get(socket.id);
      if (!user) return;

      for (const [roomId, room] of rooms) {
        const playerIndex = room.players.findIndex(p => p.userId === user.userId);
        if (playerIndex !== -1) {
          room.players.splice(playerIndex, 1);
          socket.leave(roomId);
          
          if (room.players.length === 0) {
            rooms.delete(roomId);
            games.delete(roomId);
            persistRooms();
          } else {
            io.to(roomId).emit('room_update', room);
          }
          break;
        }
      }
    });

    // 断线重连
    socket.on('reconnect_game', (data) => {
      const { roomId } = data;
      const user = users.get(socket.id);
      if (!user) {
        socket.emit('reconnect_failed', { message: '用户未认证' });
        return;
      }
      
      // 尝试恢复断线玩家
      const disconnectedData = tryReconnectPlayer(socket.id, user.userId, roomId);
      if (!disconnectedData) {
        socket.emit('reconnect_failed', { message: '未找到断线记录或已过期' });
        return;
      }
      
      // 更新房间中的 socketId
      const room = rooms.get(roomId);
      if (room) {
        const player = room.players.find(p => p.position === disconnectedData.position);
        if (player) {
          player.socketId = socket.id;
          console.log(`[Worker ${cluster.worker?.id || 'single'}] [状态恢复] 玩家 ${disconnectedData.username} 的 socket 已更新到 ${socket.id}`);
        }
      }
      
      // 重新加入房间 socket.io room，确保能收到广播
      socket.join(roomId);
      console.log(`[Worker ${cluster.worker?.id || 'single'}] [重连] 玩家 ${disconnectedData.username} 已重新加入房间 ${roomId}`);
      
      // 获取完整游戏状态快照
      const game = games.get(roomId);
      if (!game) {
        socket.emit('reconnect_failed', { message: '游戏已结束' });
        return;
      }
      
      // 发送完整状态快照
      socket.emit('reconnected', {
        success: true,
        position: disconnectedData.position,
        gameState: {
          roomId,
          status: game.status,
          levelRank: game.levelRank,
          round: game.round,
          currentPlayer: game.currentPlayer,
          lastPlay: game.lastPlay,
          lastPlayer: game.lastPlayer,
          passCount: game.passCount,
          timeRemaining: game.timeRemaining,
          activePlayers: game.activePlayers,
          scores: game.scores,
          hand: game.players[disconnectedData.position] || [],
          otherHandCounts: Object.fromEntries(
            Object.entries(game.players)
              .filter(([pos]) => pos !== disconnectedData.position)
              .map(([pos, hand]) => [pos, hand.length])
          )
        }
      });
      
      console.log(`[Worker ${cluster.worker?.id || 'single'}] [重连成功] 玩家 ${disconnectedData.username} 恢复游戏状态，当前回合: ${game.currentPlayer}`);
    });

    // 聊天消息（房间级广播，避免全局广播风暴）
    socket.on('send_chat', (data) => {
      const user = users.get(socket.id);
      if (!user) return;

      // 查找用户所在房间，只在房间内广播
      let sentToRoom = false;
      for (const [roomId, room] of rooms) {
        if (room.players.some(p => p.socketId === socket.id)) {
          io.to(roomId).emit('chat_message', {
            userId: user.userId,
            nickname: user.username,
            message: data.message,
            timestamp: Date.now()
          });
          sentToRoom = true;
          
          // 持久化聊天记录
          persistence.saveChatRecord({
            userId: user.userId,
            nickname: user.username,
            message: data.message,
            roomId: roomId
          });
          break;
        }
      }
      // 如果不在任何房间，只回显给自己
      if (!sentToRoom) {
        socket.emit('chat_message', {
          userId: user.userId,
          nickname: user.username,
          message: data.message,
          timestamp: Date.now()
        });
      }
    });

    // 断开连接
    socket.on('disconnect', () => {
      console.log(`[Worker ${cluster.worker?.id || 'single'}] 用户断开连接: ${socket.id}`);
      
      // 清理心跳
      const heartbeatState = heartbeats.get(socket.id);
      if (heartbeatState && heartbeatState.timer) {
        clearInterval(heartbeatState.timer);
        heartbeats.delete(socket.id);
      }
      
      const user = users.get(socket.id);
      
      // 查找玩家所在房间，记录断线状态
      let foundRoom = false;
      for (const [roomId, room] of rooms) {
        const playerIndex = room.players.findIndex(p => p.socketId === socket.id);
        if (playerIndex !== -1) {
          const player = room.players[playerIndex];
          const game = games.get(roomId);
          
          // 如果游戏正在进行中，记录断线状态而不是直接移除
          if (game && game.status === 'playing') {
            recordDisconnectedPlayer(socket.id, roomId, player.position);
            console.log(`[Worker ${cluster.worker?.id || 'single'}] [断线保护] 玩家 ${player.nickname} 在游戏中断线，保留状态 60 秒`);
            
            // 通知其他玩家有人掉线
            io.to(roomId).emit('player_disconnected', {
              position: player.position,
              nickname: player.nickname,
              message: `${player.nickname} 已断开连接`
            });
          } else {
            // 非游戏状态，直接移除
            room.players.splice(playerIndex, 1);
            if (room.players.length === 0) {
              rooms.delete(roomId);
              games.delete(roomId);
              persistRooms();
            }
          }
          foundRoom = true;
          break;
        }
      }
      
      if (!foundRoom && user) {
        users.delete(socket.id);
      }
    });
  });

  // 24分游戏命名空间
  io.of('/game24').on('connection', (socket) => {
    console.log(`[Worker ${cluster.worker?.id || 'single'}] 24分游戏用户连接: ${socket.id}`);

    socket.on('authenticate', (data) => {
      const { userId, username } = data;
      users.set(socket.id, { userId, username });
      socket.emit('authenticated', { success: true });
    });

    socket.on('get_rooms', () => {
      const roomList = Array.from(game24Rooms.values()).map(r => ({
        id: r.id,
        status: r.status,
        playerCount: r.players.length,
        maxPlayers: r.maxPlayers
      }));
      socket.emit('room_list', roomList);
    });

    socket.on('create_room', () => {
      const user = users.get(socket.id);
      if (!user) return;

      const roomId = `game24_${Date.now()}_${Math.random().toString(36).substr(2, 9)}`;
      const room = {
        id: roomId,
        status: 'waiting',
        maxPlayers: 4,
        creatorId: user.userId,
        players: [{
          userId: user.userId,
          nickname: user.username,
          ready: false,
          socketId: socket.id
        }]
      };
      game24Rooms.set(roomId, room);
      socket.join(roomId);
      socket.emit('room_created', { roomId });
      console.log(`[Worker ${cluster.worker?.id || 'single'}] 24分房间创建: ${roomId} by ${user.username}`);
    });

    socket.on('join_room', (data) => {
      const { roomId } = data;
      const user = users.get(socket.id);
      const room = game24Rooms.get(roomId);
      
      if (!user || !room) return;
      if (room.players.length >= room.maxPlayers) {
        socket.emit('error', { message: '房间已满' });
        return;
      }

      room.players.push({
        userId: user.userId,
        nickname: user.username,
        ready: false,
        socketId: socket.id
      });
      
      socket.join(roomId);
      io.of('/game24').to(roomId).emit('room_update', room);
      console.log(`[Worker ${cluster.worker?.id || 'single'}] ${user.username} 加入24分房间 ${roomId}`);
    });

    socket.on('toggle_ready', (data) => {
      const { roomId } = data;
      const user = users.get(socket.id);
      const room = game24Rooms.get(roomId);
      
      if (!user || !room) return;
      
      const player = room.players.find(p => p.userId === user.userId);
      if (player) {
        player.ready = !player.ready;
        io.of('/game24').to(roomId).emit('room_update', room);
      }
    });

    socket.on('start_game', (data) => {
      const { roomId } = data;
      const room = game24Rooms.get(roomId);
      if (!room || room.players.length < 1) return;

      room.status = 'playing';
      io.of('/game24').to(roomId).emit('room_update', room);

      // 生成随机4张牌
      const cards = [
        Math.floor(Math.random() * 13) + 1,
        Math.floor(Math.random() * 13) + 1,
        Math.floor(Math.random() * 13) + 1,
        Math.floor(Math.random() * 13) + 1
      ];
      
      const gameState = {
        roomId,
        cards,
        timeRemaining: 30,
        round: 1,
        totalRounds: 5,
        playerAnswers: {},
        scores: {},
        status: 'playing'
      };
      
      // 初始化玩家分数
      room.players.forEach(p => {
        gameState.scores[p.userId] = 0;
      });
      
      game24Games.set(roomId, gameState);
      
      // 发送游戏开始事件
      io.of('/game24').to(roomId).emit('game_started', gameState);
      
      // 启动倒计时
      startGame24Timer(roomId);
      
      console.log(`[Worker ${cluster.worker?.id || 'single'}] 24分游戏开始: ${roomId}`);
    });

    socket.on('submit_answer', (data) => {
      const { roomId, answer } = data;
      const game = game24Games.get(roomId);
      const user = users.get(socket.id);

      if (!game || !user) return;

      // 验证答案（安全的表达式解析器，不使用 eval）
      let isCorrect = false;
      let result = 0;
      try {
        const expr = answer.replace(/×/g, '*').replace(/÷/g, '/');
        // 只允许数字、运算符和括号
        if (!/^[\d+\-*/().\s]+$/.test(expr)) {
          throw new Error('Invalid characters');
        }
        // 使用 Function 构造器替代 eval（更安全）
        result = new Function(`return ${expr}`)();
        isCorrect = Math.abs(result - 24) < 0.001;
      } catch (e) {
        isCorrect = false;
      }

      if (isCorrect) {
        const timeBonus = game.timeRemaining * 2;
        game.scores[user.userId] = (game.scores[user.userId] || 0) + 100 + timeBonus;
      }

      game.playerAnswers[user.userId] = { answer, isCorrect, result };

      // 发送答案结果
      socket.emit('answer_result', { isCorrect, result, score: game.scores[user.userId] });

      // 检查是否所有玩家都已答题
      const answeredCount = Object.keys(game.playerAnswers).length;
      if (answeredCount >= game24Rooms.get(roomId)?.players.length || game.timeRemaining <= 0) {
        // 进入下一回合
        nextGame24Round(roomId);
      }
    });

    socket.on('leave_room', (data) => {
      const { roomId } = data;
      const user = users.get(socket.id);
      const room = game24Rooms.get(roomId);
      
      if (!user || !room) return;
      
      const playerIndex = room.players.findIndex(p => p.userId === user.userId);
      if (playerIndex !== -1) {
        room.players.splice(playerIndex, 1);
        socket.leave(roomId);
        
        if (room.players.length === 0) {
          game24Rooms.delete(roomId);
          game24Games.delete(roomId);
        } else {
          io.of('/game24').to(roomId).emit('room_update', room);
        }
      }
    });

    socket.on('disconnect', () => {
      console.log(`[Worker ${cluster.worker?.id || 'single'}] 24分游戏用户断开: ${socket.id}`);
      
      // 清理房间
      for (const [roomId, room] of game24Rooms) {
        const playerIndex = room.players.findIndex(p => p.socketId === socket.id);
        if (playerIndex !== -1) {
          room.players.splice(playerIndex, 1);
          if (room.players.length === 0) {
            game24Rooms.delete(roomId);
            game24Games.delete(roomId);
          }
        }
      }
    });
  });
}

// 启动服务器
startServer();
