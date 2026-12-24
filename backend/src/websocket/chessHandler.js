/**
 * 象棋 WebSocket 处理器
 */

const jwt = require('jsonwebtoken');
const WebSocket = require('ws');
const { isJtiRevoked } = require('../services/sessionService');
const { consumeTicket } = require('../services/wsTicketService');
const { validateChessMove, chooseAutoMove } = require('./chessRules');
const chessRoomStore = require('./chessRoomStore');
require('dotenv').config();

const rooms = new Map(); // roomId -> ChessRoom

// 掉线座位宽限期：全员离线超过该时长后清理房间与快照
const SEAT_GRACE_MS = 30 * 60 * 1000;

// 托管：回合超时后服务端代走；最后 10s 广播倒计时提醒
const TURN_TIMEOUT_MS = 60000;
const COUNTDOWN_WARN_S = 10;

// 过期房间清理：每 60s 扫一次超宽限的快照/内存房间
setInterval(() => {
  chessRoomStore.cleanupExpired(rooms, SEAT_GRACE_MS)
    .then(ids => { if (ids.length) console.log(`清理过期象棋房间: ${ids.join(', ')}`); })
    .catch(() => {});
}, 60000).unref();

// 心跳探活：半开连接（客户端被杀/断网收不到 close）30s 一轮 ping，
// 上一轮 ping 无 pong 回应即 terminate，触发 close 回收房间玩家
setInterval(() => {
  for (const room of rooms.values()) {
    for (const p of room.players) {
      const ws = p.ws;
      if (!ws || ws.readyState !== WebSocket.OPEN) continue;
      if (ws.isAlive === false) {
        ws.terminate();
        continue;
      }
      ws.isAlive = false;
      ws.ping();
    }
  }
}, 30000).unref();

class ChessRoom {
  constructor(roomId) {
    this.roomId = roomId;
    this.players = []; // [{ws, playerId, color, ready}]，ws=null 表示座位保留但掉线
    this.emptySince = null; // 全员掉线起始时间；NULL=至少一人在线
    this.drawRequestFrom = null; // 待确认求和的发起者 playerId（瞬态，不入快照）
    this.gameState = {
      board: this.getInitialBoard(),
      currentTurn: 'red',
      moveHistory: [],
      isGameOver: false,
      winner: null,
      started: false,        // 是否已开局（gameStart 已广播）
      turnDeadline: null     // 当前回合托管代走截止时间（epoch ms，随快照持久化）
    };
    this.turnTimer = null; // 瞬态回合计时器，不入快照
  }

  getInitialBoard() {
    // 返回初始棋盘状态
    return {
      pieces: [
        // 黑方
        { type: 'rook', color: 'black', x: 0, y: 0 },
        { type: 'knight', color: 'black', x: 1, y: 0 },
        { type: 'bishop', color: 'black', x: 2, y: 0 },
        { type: 'advisor', color: 'black', x: 3, y: 0 },
        { type: 'king', color: 'black', x: 4, y: 0 },
        { type: 'advisor', color: 'black', x: 5, y: 0 },
        { type: 'bishop', color: 'black', x: 6, y: 0 },
        { type: 'knight', color: 'black', x: 7, y: 0 },
        { type: 'rook', color: 'black', x: 8, y: 0 },
        { type: 'cannon', color: 'black', x: 1, y: 2 },
        { type: 'cannon', color: 'black', x: 7, y: 2 },
        { type: 'pawn', color: 'black', x: 0, y: 3 },
        { type: 'pawn', color: 'black', x: 2, y: 3 },
        { type: 'pawn', color: 'black', x: 4, y: 3 },
        { type: 'pawn', color: 'black', x: 6, y: 3 },
        { type: 'pawn', color: 'black', x: 8, y: 3 },
        // 红方
        { type: 'rook', color: 'red', x: 0, y: 9 },
        { type: 'knight', color: 'red', x: 1, y: 9 },
        { type: 'bishop', color: 'red', x: 2, y: 9 },
        { type: 'advisor', color: 'red', x: 3, y: 9 },
        { type: 'king', color: 'red', x: 4, y: 9 },
        { type: 'advisor', color: 'red', x: 5, y: 9 },
        { type: 'bishop', color: 'red', x: 6, y: 9 },
        { type: 'knight', color: 'red', x: 7, y: 9 },
        { type: 'rook', color: 'red', x: 8, y: 9 },
        { type: 'cannon', color: 'red', x: 1, y: 7 },
        { type: 'cannon', color: 'red', x: 7, y: 7 },
        { type: 'pawn', color: 'red', x: 0, y: 6 },
        { type: 'pawn', color: 'red', x: 2, y: 6 },
        { type: 'pawn', color: 'red', x: 4, y: 6 },
        { type: 'pawn', color: 'red', x: 6, y: 6 },
        { type: 'pawn', color: 'red', x: 8, y: 6 }
      ]
    };
  }

  addPlayer(ws, playerId) {
    // 同 playerId 重连接管：替换该槽位 ws、保留原颜色并关闭旧连接，
    // 避免重复条目导致颜色错发、旧连接 close 时把新会话一并移除
    const existing = this.players.find(p => p.playerId === playerId);
    if (existing) {
      if (existing.ws !== ws) {
        const old = existing.ws;
        existing.ws = ws;
        if (old) { try { old.close(4000, 'replaced by reconnect'); } catch (e) {} }
        // 掉线托管期间重连成功：通知双方交还控制权
        this.broadcast({ type: 'hosting', data: { playerId, hosting: false } });
      }
      this.emptySince = null;
      return existing.color;
    }
    const color = this.players.length === 0 ? 'red' : 'black';
    this.players.push({ ws, playerId, color, ready: false });
    this.emptySince = null;
    return color;
  }

  // 掉线保留座位（断开 ≠ 离开）：仅置空 ws 并重置 ready，
  // 宽限期内同 playerId 重连可恢复颜色与局面；超期由 cleanupExpired 清理
  removePlayer(playerId, ws = null) {
    const p = this.players.find(x => x.playerId === playerId);
    if (!p) return;
    // 已被同 playerId 新连接接管时，旧连接的过期回调不得移除新会话
    if (ws && p.ws !== ws) return;
    p.ws = null;
    p.ready = false;
    if (this.players.every(x => !x.ws)) {
      this.emptySince = Date.now();
    }
  }

  getPlayer(playerId) {
    return this.players.find(p => p.playerId === playerId);
  }

  setPlayerReady(playerId, ready) {
    const player = this.getPlayer(playerId);
    if (player) {
      player.ready = ready;
    }
  }

  allPlayersReady() {
    return this.players.length === 2 && this.players.every(p => p.ready);
  }

  broadcast(message, excludePlayerId = null) {
    this.players.forEach(player => {
      if (player.playerId !== excludePlayerId) {
        // 掉线座位 ws=null，跳过发送
        if (!player.ws || player.ws.readyState !== WebSocket.OPEN) return;
        try {
          player.ws.send(JSON.stringify(message));
        } catch (error) {
          console.error('广播消息失败:', error);
        }
      }
    });
  }

  sendToPlayer(playerId, message) {
    const player = this.getPlayer(playerId);
    if (player && player.ws && player.ws.readyState === WebSocket.OPEN) {
      try {
        player.ws.send(JSON.stringify(message));
      } catch (error) {
        console.error('发送消息失败:', error);
      }
    }
  }

  makeMove(playerId, fromX, fromY, toX, toY) {
    const player = this.getPlayer(playerId);
    if (!player) return { success: false, message: '玩家不存在' };

    // 对局门槛：开局需双方就位；已开局后允许对方掉线时继续走子
    // （掉线方重连后由 gameState 全量同步，宽限期内保留座位）
    if (this.players.length < 2) {
      return { success: false, message: '对局尚未开始' };
    }
    const started = this.gameState.started || this.gameState.moveHistory.length > 0;
    if (!started && !this.allPlayersReady()) {
      return { success: false, message: '对局尚未开始' };
    }
    if (this.gameState.isGameOver) {
      return { success: false, message: '对局已结束' };
    }

    // 检查是否轮到该玩家
    if (this.gameState.currentTurn !== player.color) {
      return { success: false, message: '还没轮到你走棋' };
    }

    // 服务端权威规则校验（chessRules：走法规则 + 禁送将/禁照面）
    const check = validateChessMove(this.gameState.board.pieces, fromX, fromY, toX, toY, player.color);
    if (!check.ok) {
      return { success: false, message: check.message };
    }

    // 执行移动
    const piece = this.gameState.board.pieces.find(
      p => p.x === fromX && p.y === fromY && p.color === player.color
    );

    if (!piece) {
      return { success: false, message: '找不到棋子' };
    }

    // 检查是否吃子
    const capturedPiece = this.gameState.board.pieces.find(
      p => p.x === toX && p.y === toY
    );

    if (capturedPiece) {
      this.gameState.board.pieces = this.gameState.board.pieces.filter(
        p => !(p.x === toX && p.y === toY)
      );

      // 检查是否吃掉将/帅
      if (capturedPiece.type === 'king') {
        this.gameState.isGameOver = true;
        this.gameState.winner = player.color;
      }
    }

    // 更新棋子位置
    piece.x = toX;
    piece.y = toY;

    // 记录移动
    this.gameState.moveHistory.push({
      playerId,
      from: { x: fromX, y: fromY },
      to: { x: toX, y: toY },
      captured: capturedPiece ? capturedPiece.type : null,
      timestamp: Date.now()
    });

    // 切换回合
    this.gameState.currentTurn = this.gameState.currentTurn === 'red' ? 'black' : 'red';

    return { success: true };
  }

  getGameState() {
    return {
      type: 'gameState',
      data: {
        board: this.gameState.board,
        currentTurn: this.gameState.currentTurn,
        moveHistory: this.gameState.moveHistory,
        isGameOver: this.gameState.isGameOver,
        winner: this.gameState.winner,
        players: this.players.map(p => ({
          playerId: p.playerId,
          color: p.color,
          ready: p.ready
        }))
      }
    };
  }

  // ===== 托管：回合计时与超时自动代走 =====

  startTurnTimer() {
    this.stopTurnTimer();
    this.gameState.turnDeadline = Date.now() + TURN_TIMEOUT_MS;
    this.turnTimer = setInterval(() => this.turnTick(), 1000);
  }

  stopTurnTimer() {
    if (this.turnTimer) {
      clearInterval(this.turnTimer);
      this.turnTimer = null;
    }
  }

  turnTick() {
    // 对局已结束或房间已被回收：停止计时器（cleanupExpired 删内存房间后由此兜底清理）
    if (this.gameState.isGameOver || rooms.get(this.roomId) !== this) {
      this.stopTurnTimer();
      return;
    }
    const remaining = Math.max(0, Math.ceil((this.gameState.turnDeadline - Date.now()) / 1000));
    if (remaining <= 0) {
      this.autoMove();
      return;
    }
    if (remaining <= COUNTDOWN_WARN_S) {
      this.broadcast({
        type: 'turnCountdown',
        data: { currentTurn: this.gameState.currentTurn, remaining }
      });
    }
  }

  autoMove() {
    const color = this.gameState.currentTurn;
    const seat = this.players.find(p => p.color === color);
    if (!seat) {
      this.stopTurnTimer();
      return;
    }
    const move = chooseAutoMove(this.gameState.board.pieces, color);
    if (!move) {
      // 困毙：无合法可走即判负
      this.stopTurnTimer();
      finishGame(this, color === 'red' ? 'black' : 'red', 'stalemate');
      return;
    }
    const result = this.makeMove(seat.playerId, move.fromX, move.fromY, move.toX, move.toY);
    if (!result.success) {
      // 理论上仅门槛未过（如刚恢复 ready）时发生：顺延一个周期再试
      this.startTurnTimer();
      return;
    }
    this.broadcast({
      type: 'chessMove',
      data: {
        playerId: seat.playerId,
        auto: true,
        from: { x: move.fromX, y: move.fromY },
        to: { x: move.toX, y: move.toY },
        currentTurn: this.gameState.currentTurn,
        isGameOver: this.gameState.isGameOver,
        winner: this.gameState.winner
      }
    });
    if (this.gameState.isGameOver) {
      finishGame(this, this.gameState.winner, 'checkmate');
    } else {
      chessRoomStore.saveRoom(this);
      this.startTurnTimer();
    }
  }
}

async function handleChessConnection(ws, req) {
  const url = new URL(req.url, `http://${req.headers.host}`);
  // URL 格式: /ws/chess/{roomId}?playerId={playerId}（兼容 /chess/{roomId}）
  const pathParts = url.pathname.split('/').filter(Boolean); // ['ws','chess',roomId] 或 ['chess',roomId]
  const roomId = pathParts[pathParts.length - 1] || url.searchParams.get('roomId');
  const playerId = url.searchParams.get('playerId');

  if (!roomId || !playerId) {
    ws.send(JSON.stringify({ type: 'error', message: '缺少 roomId 或 playerId' }));
    ws.close();
    return;
  }

  // 鉴权：优先一次性 ticket（POST /api/v1/auth/ws-ticket 换取，避免长效 JWT 进 URL/日志），
  // 兼容存量客户端 ?token=（nginx/morgan 已对 WS 路径脱敏）
  const ticket = url.searchParams.get('ticket');
  const token = url.searchParams.get('token');
  let uid;
  let jti = null;
  if (ticket) {
    const t = await consumeTicket(ticket);
    if (!t) {
      ws.send(JSON.stringify({ type: 'error', message: '鉴权失败：ticket 无效、已过期或已使用' }));
      ws.close(4001, 'unauthorized');
      return;
    }
    uid = String(t.userId);
    jti = t.jti || null;
  } else if (token) {
    let decoded;
    try {
      decoded = jwt.verify(token, process.env.JWT_SECRET);
    } catch (error) {
      ws.send(JSON.stringify({ type: 'error', message: '鉴权失败：令牌无效或已过期' }));
      ws.close(4001, 'unauthorized');
      return;
    }
    uid = String(decoded.userId);
    jti = decoded.jti || null;
  } else {
    ws.send(JSON.stringify({ type: 'error', message: '鉴权失败：缺少登录凭证' }));
    ws.close(4001, 'unauthorized');
    return;
  }
  // 防冒充：自报 playerId 必须与鉴权得到的 userId 一致
  // （APP 端约定 playerId 形如 "user-{userId}"，同时兼容直接传裸 userId）
  if (playerId !== uid && playerId !== `user-${uid}`) {
    ws.send(JSON.stringify({ type: 'error', message: '鉴权失败：玩家身份与登录令牌不一致' }));
    ws.close(4003, 'forbidden');
    return;
  }
  // 会话撤销：被踢/改密后的 jti 不得再连象棋 WS（与 HTTP 层一致；
  // 异步查库不阻塞消息处理注册，查库失败不拒绝——凭证已验签）
  if (jti) {
    isJtiRevoked(jti)
      .then((revoked) => {
        if (revoked && ws.readyState === WebSocket.OPEN) {
          ws.send(JSON.stringify({ type: 'error', message: '登录已失效，请重新登录' }));
          ws.close(4001, 'revoked');
        }
      })
      .catch(() => {});
  }

  // 获取或创建房间；内存 miss 时尝试从 SQLite 快照恢复（进程重启后的续局）
  let room = rooms.get(roomId);
  if (!room) {
    const snap = await chessRoomStore.loadRoom(roomId);
    if (snap) {
      room = new ChessRoom(roomId);
      Object.assign(room.gameState, snap.gameState);
      // 旧快照无 started 字段：已有步数说明必然开过局
      if (!room.gameState.started && room.gameState.moveHistory.length > 0) {
        room.gameState.started = true;
      }
      room.players = (snap.players || []).map(p => ({ ws: null, playerId: p.playerId, color: p.color, ready: false }));
      // 恢复的座位全部离线：若无快照旧值则从现在起计宽限期，
      // 否则 emptySince 恒为 null，该房间将永不超期（内存与 DB 行永久泄漏）
      room.emptySince = snap.emptySince || Date.now();
      console.log(`从快照恢复象棋房间 ${roomId}：${(snap.players || []).length} 个座位 / ${room.gameState.moveHistory.length} 步`);
    } else {
      room = new ChessRoom(roomId);
    }
    rooms.set(roomId, room);
  }

  // 检查房间是否已满
  if (room.players.length >= 2 && !room.getPlayer(playerId)) {
    ws.send(JSON.stringify({ type: 'error', message: '房间已满' }));
    ws.close();
    return;
  }

  // 添加玩家
  const color = room.addPlayer(ws, playerId);
  chessRoomStore.saveRoom(room);

  console.log(`玩家 ${playerId} 加入房间 ${roomId}，颜色: ${color}`);

  // 发送加入成功消息
  ws.send(JSON.stringify({
    type: 'joined',
    data: {
      roomId,
      playerId,
      color,
      message: '成功加入房间'
    }
  }));

  // 广播玩家加入消息
  room.broadcast({
    type: 'playerJoined',
    data: {
      playerId,
      color,
      playerCount: room.players.length
    }
  }, playerId);

  // 发送当前游戏状态
  ws.send(JSON.stringify(room.getGameState()));

  // 重入进行中的对局（进程重启后快照恢复、或内存中对方座位离线期间重连）：
  // 客户端本地引擎仍是初始棋盘，gameState 不被消费，需补发权威 gameStart
  // （携带棋盘与步数）驱动客户端重建局面，否则永久卡"等待对手加入"
  if (room.gameState.moveHistory.length > 0) {
    const state = room.getGameState().data;
    ws.send(JSON.stringify({
      type: 'gameStart',
      data: {
        board: state.board,
        currentTurn: state.currentTurn,
        moveCount: state.moveHistory.length
      }
    }));
    // 重启进程/快照恢复的进行中对局：托管计时器是瞬态的，需重建（deadline 重置为完整 60s）
    if (!room.gameState.isGameOver && !room.turnTimer) {
      room.startTurnTimer();
    }
  }

  // 处理消息
  ws.on('message', (message) => {
    try {
      const data = JSON.parse(message);
      handleChessMessage(ws, room, playerId, data);
    } catch (error) {
      console.error('解析消息失败:', error);
      ws.send(JSON.stringify({ type: 'error', message: '消息格式错误' }));
    }
  });

  // 处理断开连接
  ws.on('close', () => {
    console.log(`玩家 ${playerId} 断开连接`);
    // 已被新连接接管时，旧连接的 close 不影响房间（不广播 playerLeft）
    const cur = room.getPlayer(playerId);
    if (cur && cur.ws !== ws) return;
    // 对局已结束（房间已从 rooms Map 移除/替换）时不得再写快照，防止复活已删行
    if (rooms.get(roomId) !== room) return;
    // finishGame 的 await 窗口内（isGameOver 已置位但 rooms.delete 尚未执行）
    // close 回调仍能通过上一守卫，须以结束标志拒绝回写
    if (room.gameState.isGameOver) return;
    room.removePlayer(playerId, ws);
    chessRoomStore.saveRoom(room);
    room.broadcast({
      type: 'playerLeft',
      data: { playerId }
    });
    // 掉线进入托管：不立即代走，统一等回合超时（容忍网络抖动/秒回），重连后交还控制权
    room.broadcast({
      type: 'hosting',
      data: { playerId, hosting: true }
    });
  });

  // error 兜底：ws 未注册 error 监听时 socket 异常会抛到进程级，直接崩掉 ws-server
  ws.isAlive = true;
  ws.on('pong', () => {
    ws.isAlive = true;
  });
  ws.on('error', (err) => {
    console.error(`玩家 ${playerId} 连接异常:`, err.message);
    room.removePlayer(playerId, ws);
  });
}

// 统一对局结束路径：广播 gameOver → 结果落 game_records → 删快照与内存房间
async function finishGame(room, winnerColor, reason, extra = {}) {
  room.stopTurnTimer();
  room.gameState.isGameOver = true;
  room.gameState.winner = winnerColor;
  room.broadcast({ type: 'gameOver', data: { winner: winnerColor, reason, ...extra } });
  await chessRoomStore.recordGameResults(room, winnerColor, reason);
  await chessRoomStore.deleteRoom(room.roomId);
  rooms.delete(room.roomId);
}

async function handleChessMessage(ws, room, playerId, data) {
  const { type, payload } = data;

  try {
  switch (type) {
    case 'playerReady':
      room.setPlayerReady(playerId, payload.ready);
      chessRoomStore.saveRoom(room);
      room.broadcast({
        type: 'playerReady',
        data: { playerId, ready: payload.ready }
      });

      // 检查是否所有玩家都准备好了
      if (room.allPlayersReady()) {
        room.gameState.started = true;
        room.broadcast({
          type: 'gameStart',
          data: room.getGameState().data
        });
        // 开局启动托管回合计时（重复 ready 触发的二次 gameStart 不重置计时）
        if (!room.turnTimer) {
          room.startTurnTimer();
          chessRoomStore.saveRoom(room);
        }
      }
      break;

    case 'chessMove':
      const { fromX, fromY, toX, toY } = payload;
      const result = room.makeMove(playerId, fromX, fromY, toX, toY);

      if (result.success) {
        // 走子后局面变化，先前的求和请求作废
        room.drawRequestFrom = null;
        // 广播移动给所有玩家
        room.broadcast({
          type: 'chessMove',
          data: {
            playerId,
            from: { x: fromX, y: fromY },
            to: { x: toX, y: toY },
            currentTurn: room.gameState.currentTurn,
            isGameOver: room.gameState.isGameOver,
            winner: room.gameState.winner
          }
        });
        if (room.gameState.isGameOver) {
          await finishGame(room, room.gameState.winner, 'checkmate');
        } else {
          chessRoomStore.saveRoom(room);
          // 玩家赶在超时前落子：重启本回合托管计时
          room.startTurnTimer();
        }
      } else {
        // 发送错误消息给玩家
        ws.send(JSON.stringify({
          type: 'error',
          message: result.message
        }));
      }
      break;

    case 'chessResign': {
      const player = room.getPlayer(playerId);
      if (player) {
        await finishGame(room, player.color === 'red' ? 'black' : 'red', 'resign', { resignedPlayer: playerId });
      }
      break;
    }

    case 'requestDraw':
      if (room.gameState.isGameOver) break;
      room.drawRequestFrom = playerId;
      room.broadcast({
        type: 'drawRequest',
        data: { playerId }
      }, playerId);
      break;

    case 'respondDraw': {
      // 仅"存在待确认请求"且"应答者不是发起者本人"才生效，
      // 否则任一玩家可单方强制和棋并直接落库结算
      const initiator = room.drawRequestFrom;
      if (!initiator || initiator === playerId) break;
      room.drawRequestFrom = null;
      if (payload.accept) {
        await finishGame(room, null, 'draw');
      } else {
        room.broadcast({
          type: 'drawRejected',
          data: { playerId }
        });
      }
      break;
    }

    case 'chat':
      room.broadcast({
        type: 'chat',
        data: {
          playerId,
          message: payload.message,
          timestamp: Date.now()
        }
      });
      break;

    default:
      ws.send(JSON.stringify({ type: 'error', message: '未知消息类型' }));
  }
  } catch (error) {
    // handleChessMessage 为 async 且调用方不 await，异常必须就地捕获避免 unhandledRejection
    console.error('处理象棋消息失败:', error);
    try { ws.send(JSON.stringify({ type: 'error', message: '服务器处理消息失败' })); } catch (e) {}
  }
}

module.exports = { handleChessConnection };
