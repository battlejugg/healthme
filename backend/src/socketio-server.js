/**
 * 掼蛋 + 24点 socket.io 独立进程
 *
 * 与象棋 ws-server.js 同样的拆分理由：房间状态是进程内内存态，必须单实例承载，
 * 而 HTTP 层是 8-worker cluster。因此本进程单独监听 SOCKETIO_PORT（默认 9092），
 * app.js 把 /socket.io 的 HTTP 轮询与 WebSocket upgrade 原样隧道转发进来，
 * App 端仍连 http://host:9090（路径 /socket.io），零改动。
 *
 * 客户端协议（提取自 GuandanWebSocketManager / Game24WebSocketManager）：
 * - 掼蛋：仅 polling 传输、无 auth。
 *   客户端 → 服务端: get_rooms / create_room / join_room{roomId} / leave_room /
 *     toggle_ready / play_cards{cards} / pass_turn / send_chat{message} /
 *     reconnect_game{roomId} / pong
 *   服务端 → 客户端: room_list / room_created / joined_room / room_update /
 *     game_started / cards_played / player_passed / game_over / chat_message /
 *     player_disconnected / reconnected / reconnect_failed / timer_update / ping / error
 *   房间玩家位置是相对视角：self / right / top / left（按观察者座位换算）。
 * - 24点：仅 websocket 传输，auth = {userId, username, gameType:'game24'}。
 *   客户端 → 服务端: get_rooms / create_room / join_room{roomId} / toggle_ready /
 *     submit_answer(JSON字符串{expression}) / leave_room / reconnect_game(JSON字符串) / pong
 *   服务端 → 客户端: room_list / room_created / joined_room / room_update /
 *     game_started / game_update / game_ended / timer_update / reconnected /
 *     reconnect_failed / ping / error
 */

const http = require('http');
const crypto = require('crypto');
const { Server } = require('socket.io');
require('dotenv').config();

const SIO_PORT = Number(process.env.SOCKETIO_PORT || 9092);
const SIO_BIND_HOST = process.env.SOCKETIO_BIND_HOST || process.env.SOCKETIO_HOST || '127.0.0.1';

const server = http.createServer((req, res) => {
  // 本进程只服务 socket.io；普通 HTTP 请求返回 426
  res.writeHead(426, { 'Content-Type': 'application/json' });
  res.end(JSON.stringify({ success: false, message: 'socket.io-only endpoint' }));
});

const io = new Server(server, {
  cors: { origin: '*', methods: ['GET', 'POST'] },
  allowEIO3: true, // 兼容旧版 engine.io 客户端
  pingInterval: 25000,
  pingTimeout: 20000,
});

// ============================== 通用工具 ==============================

const genId = () => crypto.randomBytes(3).toString('hex').toUpperCase(); // 6 位房间号，便于分享

// 载荷兼容：客户端有时发对象、有时发 JSON 字符串
function parsePayload(data) {
  if (typeof data === 'string') {
    try { return JSON.parse(data); } catch { return {}; }
  }
  return data || {};
}

// 应用层心跳：客户端监听自定义 "ping" 并回 "pong"（engine.io 内部 ping/pong 是另一套）
setInterval(() => io.emit('ping', {}), 10000);

// ============================== 掼蛋 ==============================

const guandanRooms = new Map(); // roomId -> room

function buildGuandanDeck() {
  // 两副牌 108 张（含大小王），与客户端 ServerCard 协议一致
  const cards = [];
  const suits = ['spade', 'heart', 'club', 'diamond'];
  for (let d = 0; d < 2; d++) {
    for (const suit of suits) {
      for (let rank = 2; rank <= 14; rank++) cards.push({ suit, rank, isJoker: false });
    }
    cards.push({ suit: 'joker', rank: 16, isJoker: true }); // 小王
    cards.push({ suit: 'joker', rank: 17, isJoker: true }); // 大王
  }
  for (let i = cards.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [cards[i], cards[j]] = [cards[j], cards[i]];
  }
  return cards;
}

// 相对视角：viewer 看 seat 的方位
function relPos(viewerSeat, seat) {
  switch ((seat - viewerSeat + 4) % 4) {
    case 0: return 'self';
    case 1: return 'right';
    case 2: return 'top';
    default: return 'left';
  }
}

// 房间序列化（按观察者个性化位置）
function guandanRoomView(room, viewerSeat) {
  return {
    id: room.id,
    status: room.status, // waiting | playing
    playerCount: room.players.length,
    maxPlayers: 4,
    creatorId: room.creatorId,
    players: room.players.map((p) => ({
      position: viewerSeat == null ? String(p.seat) : relPos(viewerSeat, p.seat),
      userId: p.userId,
      nickname: p.nickname,
      ready: p.ready,
    })),
  };
}

function guandanRoomList() {
  return [...guandanRooms.values()].map((r) => guandanRoomView(r, null));
}

function broadcastGuandanLobby() {
  for (const s of io.sockets.sockets.values()) {
    if (s.data.gameType === 'guandan') s.emit('room_list', guandanRoomList());
  }
}

// 同一 userId 可能有多条连接（房间页与游戏页并存），全部推送
function emitToGuandanPlayer(room, p, event, payload) {
  const socks = new Set();
  const primary = io.sockets.sockets.get(p.socketId);
  if (primary) socks.add(primary);
  if (p.userId != null && !p.isBot) {
    for (const s of io.sockets.sockets.values()) {
      if (s.data.gameType === 'guandan' && s.data.userId === p.userId) socks.add(s);
    }
  }
  for (const s of socks) s.emit(event, payload);
}

// 按 socketId 优先、userId 兜底找玩家（游戏页连接可能不是主记录）
function findGuandanPlayer(room, socket) {
  return room.players.find((p) => p.socketId === socket.id)
    || room.players.find((p) => !p.isBot && p.userId === socket.data.userId);
}

function broadcastGuandanRoom(room) {
  for (const p of room.players) {
    if (!p.socketId) continue; // 机器人
    emitToGuandanPlayer(room, p, 'room_update', guandanRoomView(room, p.seat));
  }
}

// 对局状态（按观察者个性化：自己看真实手牌，对手只给张数）
function guandanGameStatePayload(room, viewerSeat) {
  const g = room.game;
  if (!g) return null;
  const hands = {};
  for (const p of room.players) {
    const pos = relPos(viewerSeat, p.seat);
    const real = g.hands[p.seat] || [];
    hands[pos] = p.seat === viewerSeat
      ? real
      : real.map(() => ({ suit: 'spade', rank: 2, isJoker: false })); // 仅用于显示张数
  }
  return {
    roomId: room.id,
    levelRank: 2,
    currentPlayer: relPos(viewerSeat, g.currentSeat),
    lastPlayer: g.lastPlaySeat == null ? '' : relPos(viewerSeat, g.lastPlaySeat),
    lastPlay: g.lastPlay || [],
    hands,
    round: g.round,
    status: 'playing',
  };
}

// 向所有真人推送个性化对局状态
function broadcastGuandanGame(room) {
  if (!room.game) return;
  for (const p of guandanHumans(room)) {
    emitToGuandanPlayer(room, p, 'game_update', guandanGameStatePayload(room, p.seat));
  }
}

function guandanHumans(room) {
  return room.players.filter((p) => p.socketId);
}

function checkGuandanStart(room) {
  if (room.status !== 'waiting') return;
  if (room.players.length < 2) return;
  if (!room.players.every((p) => p.ready)) return;
  startGuandanGame(room);
}

function startGuandanGame(room) {
  // 空位用机器人补齐，保证 4 人开局
  while (room.players.length < 4) {
    room.players.push({
      socketId: null, isBot: true, userId: `bot-${room.id}-${room.players.length}`,
      nickname: `机器人·蛋${room.players.length + 1}号`, ready: true, seat: room.players.length,
    });
  }
  const deck = buildGuandanDeck();
  const hands = [[], [], [], []];
  deck.forEach((card, i) => hands[i % 4].push(card));
  hands.forEach((h) => h.sort((a, b) => a.rank - b.rank));

  room.status = 'playing';
  room.game = {
    hands,
    currentSeat: 0,
    lastPlay: null,
    lastPlaySeat: null,
    passCount: 0,
    round: 1,
    turnDeadline: Date.now() + 30000,
    turnToken: 0,
    timer: null,
  };

  for (const p of guandanHumans(room)) {
    emitToGuandanPlayer(room, p, 'game_started', guandanRoomView(room, p.seat));
  }
  broadcastGuandanGame(room); // 推送含手牌的对局状态，游戏页据此渲染
  broadcastGuandanLobby();

  // 走子倒计时（服务器权威时间）
  room.game.timer = setInterval(() => guandanTick(room), 1000);
  scheduleGuandanTurn(room);
}

function guandanTick(room) {
  const game = room.game;
  if (!game) return;
  const remaining = Math.max(0, Math.ceil((game.turnDeadline - Date.now()) / 1000));
  for (const p of guandanHumans(room)) {
    emitToGuandanPlayer(room, p, 'timer_update', { timeRemaining: remaining });
  }
  if (remaining <= 0) {
    // 超时自动不出
    guandanPass(room, game.currentSeat, true);
  }
}

function scheduleGuandanTurn(room) {
  const game = room.game;
  if (!game) return;
  game.turnDeadline = Date.now() + 30000;
  game.turnToken++;
  const token = game.turnToken;
  const player = room.players[game.currentSeat];
  broadcastGuandanGame(room); // 回合已切换，立即推送让客户端看到新的 currentPlayer
  if (player && player.isBot) {
    setTimeout(() => {
      if (room.game && room.game.turnToken === token && room.status === 'playing') {
        guandanBotPlay(room);
      }
    }, 1000 + Math.random() * 1500);
  }
}

const cardValue = (c) => c.rank; // 2..14, 小王16, 大王17

function guandanBotPlay(room) {
  const game = room.game;
  const seat = game.currentSeat;
  const hand = game.hands[seat];
  if (!hand.length) return;

  let play = null;
  const mustLead = !game.lastPlay || game.lastPlaySeat === seat;
  if (mustLead) {
    play = [hand[0]]; // 出最小单张
  } else if (game.lastPlay.length === 1) {
    const bigger = hand.filter((c) => cardValue(c) > cardValue(game.lastPlay[0]));
    if (bigger.length && Math.random() < 0.8) play = [bigger[0]];
  }
  if (play) guandanPlay(room, seat, play);
  else guandanPass(room, seat, false);
}

function guandanPlay(room, seat, cards) {
  const game = room.game;
  if (!game || game.currentSeat !== seat) return;
  // 从手牌中移除（尽力匹配）
  for (const c of cards) {
    const idx = game.hands[seat].findIndex((h) => h.suit === c.suit && h.rank === c.rank);
    if (idx >= 0) game.hands[seat].splice(idx, 1);
  }
  game.lastPlay = cards;
  game.lastPlaySeat = seat;
  game.passCount = 0;

  const player = room.players[seat];
  for (const p of guandanHumans(room)) {
    emitToGuandanPlayer(room, p, 'cards_played', {
      position: relPos(p.seat, seat),
      seat,
      nickname: player.nickname,
      cards,
    });
  }
  broadcastGuandanGame(room); // 同步手牌张数与桌面

  if (game.hands[seat].length === 0) {
    guandanGameOver(room, seat);
    return;
  }
  game.currentSeat = (seat + 1) % 4;
  scheduleGuandanTurn(room);
}

function guandanPass(room, seat, auto) {
  const game = room.game;
  if (!game || game.currentSeat !== seat) return;
  game.passCount++;
  const player = room.players[seat];
  for (const p of guandanHumans(room)) {
    emitToGuandanPlayer(room, p, 'player_passed', {
      position: relPos(p.seat, seat),
      seat,
      nickname: player.nickname,
      auto: !!auto,
    });
  }
  if (game.passCount >= 3) {
    // 其余三家都不要，最后出牌者重新领出
    game.lastPlay = null;
    game.passCount = 0;
    game.currentSeat = game.lastPlaySeat;
  } else {
    game.currentSeat = (seat + 1) % 4;
  }
  scheduleGuandanTurn(room);
}

function guandanGameOver(room, finishSeat) {
  const game = room.game;
  if (game && game.timer) clearInterval(game.timer);
  for (const p of guandanHumans(room)) {
    // 同座位奇偶为队友（0/2 一队，1/3 一队）
    const winner = p.seat === finishSeat ? 'self'
      : (p.seat % 2 === finishSeat % 2 ? 'team' : relPos(p.seat, finishSeat));
    emitToGuandanPlayer(room, p, 'game_over', { winner, finishSeat, round: game ? game.round : 1 });
  }
  room.status = 'waiting';
  room.game = null;
  // 机器人清场，真人取消准备
  room.players = room.players.filter((p) => !p.isBot);
  room.players.forEach((p) => { p.ready = false; });
  broadcastGuandanRoom(room);
  broadcastGuandanLobby();
}

// 真人离开/掉线：游戏中由机器人接管座位，保证其他人能继续
function guandanRemovePlayer(socket, notifyDisconnect) {
  const roomId = socket.data.roomId;
  if (!roomId) return;
  const room = guandanRooms.get(roomId);
  if (!room) return;
  const idx = room.players.findIndex((p) => p.socketId === socket.id);
  if (idx < 0) return;
  const leaving = room.players[idx];

  if (room.status === 'playing') {
    leaving.socketId = null;
    leaving.isBot = true;
    leaving.nickname += '(托管)';
    if (notifyDisconnect) {
      for (const p of guandanHumans(room)) {
        const sock = io.sockets.sockets.get(p.socketId);
        if (sock) sock.emit('player_disconnected', {
          position: relPos(p.seat, leaving.seat),
          nickname: leaving.nickname,
        });
      }
    }
    if (room.game) scheduleGuandanTurn(room);
  } else {
    room.players.splice(idx, 1);
    if (room.players.length === 0) {
      guandanRooms.delete(roomId);
    } else {
      broadcastGuandanRoom(room);
    }
  }
  socket.leave(roomId);
  socket.data.roomId = null;
  broadcastGuandanLobby();
}

function handleGuandan(socket) {
  socket.on('get_rooms', () => {
    socket.emit('room_list', guandanRoomList());
  });

  socket.on('create_room', () => {
    if (socket.data.roomId) return;
    const room = {
      id: genId(),
      status: 'waiting',
      creatorId: socket.data.userId,
      players: [],
      game: null,
    };
    room.players.push({
      socketId: socket.id, isBot: false, userId: socket.data.userId,
      nickname: socket.data.username, ready: false, seat: 0,
    });
    guandanRooms.set(room.id, room);
    socket.join(room.id);
    socket.data.roomId = room.id;
    socket.emit('room_created', guandanRoomView(room, 0));
    broadcastGuandanLobby();

    // 单设备可玩：2 秒后进一个机器人并自动准备
    setTimeout(() => {
      if (!guandanRooms.has(room.id) || room.status !== 'waiting') return;
      if (room.players.length >= 2) return;
      room.players.push({
        socketId: null, isBot: true, userId: `bot-${room.id}`,
        nickname: '机器人·蛋仔', ready: true, seat: room.players.length,
      });
      broadcastGuandanRoom(room);
      broadcastGuandanLobby();
      checkGuandanStart(room);
    }, 2000);
  });

  socket.on('join_room', (data) => {
    const { roomId } = parsePayload(data);
    const room = guandanRooms.get(roomId);
    if (!room) return socket.emit('error', { message: '房间不存在' });
    // 幂等：客户端可能在 create_room 后再次 join 同一房间（建房者已在房内）
    if (socket.data.roomId === roomId) {
      const me = findGuandanPlayer(room, socket);
      return socket.emit('joined_room', guandanRoomView(room, me ? me.seat : 0));
    }
    if (room.status !== 'waiting') return socket.emit('error', { message: '房间已开始游戏' });
    if (room.players.length >= 4) return socket.emit('error', { message: '房间已满' });
    if (socket.data.roomId) guandanRemovePlayer(socket, false);
    const seat = room.players.length;
    room.players.push({
      socketId: socket.id, isBot: false, userId: socket.data.userId,
      nickname: socket.data.username, ready: false, seat,
    });
    socket.join(room.id);
    socket.data.roomId = room.id;
    socket.emit('joined_room', guandanRoomView(room, seat));
    broadcastGuandanRoom(room);
    broadcastGuandanLobby();
  });

  socket.on('leave_room', () => guandanRemovePlayer(socket, false));

  socket.on('toggle_ready', () => {
    const room = guandanRooms.get(socket.data.roomId);
    if (!room || room.status !== 'waiting') return;
    const me = findGuandanPlayer(room, socket);
    if (!me) return;
    me.ready = !me.ready;
    broadcastGuandanRoom(room);
    checkGuandanStart(room);
  });

  socket.on('play_cards', (data) => {
    const room = guandanRooms.get(socket.data.roomId);
    if (!room || room.status !== 'playing' || !room.game) return;
    const me = findGuandanPlayer(room, socket);
    if (!me || room.game.currentSeat !== me.seat) return;
    const cards = Array.isArray(parsePayload(data).cards) ? parsePayload(data).cards : [];
    if (!cards.length) return;
    guandanPlay(room, me.seat, cards.map((c) => ({
      suit: String(c.suit || 'spade').toLowerCase(), // 客户端发的是枚举名（SPADE），牌组为小写
      rank: Number(c.rank) || 2,
      isJoker: !!c.isJoker,
    })));
  });

  socket.on('pass_turn', () => {
    const room = guandanRooms.get(socket.data.roomId);
    if (!room || room.status !== 'playing' || !room.game) return;
    const me = findGuandanPlayer(room, socket);
    if (!me || room.game.currentSeat !== me.seat) return;
    guandanPass(room, me.seat, false);
  });

  socket.on('send_chat', (data) => {
    const room = guandanRooms.get(socket.data.roomId);
    if (!room) return;
    const { message } = parsePayload(data);
    if (!message || typeof message !== 'string') return;
    const me = findGuandanPlayer(room, socket);
    if (!me) return;
    for (const p of guandanHumans(room)) {
      emitToGuandanPlayer(room, p, 'chat_message', {
        userId: me.userId,
        nickname: me.nickname,
        position: relPos(p.seat, me.seat),
        message: message.slice(0, 200),
        timestamp: Date.now(),
      });
    }
  });

  socket.on('reconnect_game', (data) => {
    const { roomId } = parsePayload(data);
    const room = guandanRooms.get(roomId);
    if (!room) return socket.emit('reconnect_failed', { message: '房间不存在' });
    // 按 userId 找回原玩家槽位（房间页→游戏页/断线重连都是新 socket）
    const me = room.players.find((p) => p.userId === socket.data.userId && !p.isBot);
    if (me) {
      me.socketId = socket.id;
      me.isBot = false;
    } else {
      room.players.push({
        socketId: socket.id, isBot: false, userId: socket.data.userId,
        nickname: socket.data.username, ready: true, seat: room.players.length,
      });
    }
    socket.join(room.id);
    socket.data.roomId = room.id;
    const seat = me ? me.seat : room.players[room.players.length - 1].seat;
    socket.emit('reconnected', guandanRoomView(room, seat));
    if (room.status === 'playing' && room.game) {
      socket.emit('game_update', guandanGameStatePayload(room, seat));
    }
  });
}

// 新连接按 userId 接管回原掼蛋房间（房间页→游戏页切换时旧连接断开、槽位被托管为 bot，
// 同一 userId 的新连接应恢复其座位与对局状态）
function guandanReattachByUserId(socket) {
  for (const room of guandanRooms.values()) {
    const me = room.players.find((p) => p.userId === socket.data.userId);
    if (!me) continue;
    me.socketId = socket.id;
    me.isBot = false;
    me.nickname = me.nickname.replace('(托管)', ''); // 掉线托管时加的后缀，回归后去掉
    socket.join(room.id);
    socket.data.roomId = room.id;
    socket.emit('joined_room', guandanRoomView(room, me.seat));
    if (room.status === 'playing' && room.game) {
      socket.emit('game_update', guandanGameStatePayload(room, me.seat));
    }
    console.log(`[socket.io] guandan 用户 ${socket.data.userId} 接管回房间 ${room.id}`);
    return true;
  }
  return false;
}

// ============================== 24点 ==============================

const GAME24_TOTAL_ROUNDS = 5;
const GAME24_ROUND_SECONDS = 30;
const game24Rooms = new Map(); // roomId -> room

// ---- 分数运算（避免浮点误差） ----
function frac(n, d = 1) {
  if (d === 0) return null;
  if (d < 0) { n = -n; d = -d; }
  const g = gcd(Math.abs(n), d) || 1;
  return { n: n / g, d: d / g };
}
function gcd(a, b) { return b === 0 ? a : gcd(b, a % b); }
function fApply(a, b, op) {
  switch (op) {
    case '+': return frac(a.n * b.d + b.n * a.d, a.d * b.d);
    case '-': return frac(a.n * b.d - b.n * a.d, a.d * b.d);
    case '*': return frac(a.n * b.n, a.d * b.d);
    case '/': return b.n === 0 ? null : frac(a.n * b.d, a.d * b.n);
    default: return null;
  }
}

// 24点求解器：返回一个可行表达式（供机器人与出题校验使用）
function solve24(values) {
  const ops = ['+', '-', '*', '/'];
  const start = values.map((v) => ({ v: frac(v), e: String(v) }));
  function helper(list) {
    if (list.length === 1) {
      return list[0].v.n === 24 && list[0].v.d === 1 ? list[0].e : null;
    }
    for (let i = 0; i < list.length; i++) {
      for (let j = 0; j < list.length; j++) {
        if (i === j) continue;
        const rest = list.filter((_, k) => k !== i && k !== j);
        for (const op of ops) {
          const v = fApply(list[i].v, list[j].v, op);
          if (!v) continue;
          const found = helper([...rest, { v, e: `(${list[i].e}${op}${list[j].e})` }]);
          if (found) return found;
        }
      }
    }
    return null;
  }
  return helper(start);
}

const DISPLAY_MAP = { 1: 'A', 11: 'J', 12: 'Q', 13: 'K' };
const card24Display = (v) => DISPLAY_MAP[v] || String(v);

// 生成一组有解的牌
function genGame24Deal() {
  for (let attempt = 0; attempt < 300; attempt++) {
    const values = Array.from({ length: 4 }, () => 1 + Math.floor(Math.random() * 13));
    const sol = solve24(values);
    if (sol) return { values, sol };
  }
  return { values: [1, 2, 3, 4], sol: '((1+2)+3)*4' };
}

// 校验玩家表达式：恰好使用 4 张牌各一次，且结果为 24
function checkGame24Expression(expr, values) {
  if (typeof expr !== 'string' || !expr.trim()) return false;
  const s = expr.replace(/×/g, '*').replace(/÷/g, '/').replace(/[×÷\s]/g, '');
  const tokens = [];
  let i = 0;
  while (i < s.length) {
    const c = s[i];
    if (c >= '0' && c <= '9') {
      let j = i;
      while (j < s.length && s[j] >= '0' && s[j] <= '9') j++;
      tokens.push({ type: 'num', value: parseInt(s.slice(i, j), 10) });
      i = j;
    } else if ('+-*/()'.includes(c)) {
      tokens.push({ type: 'op', value: c });
      i++;
    } else {
      return false;
    }
  }
  // 数字必须与 4 张牌完全一致（多重集）
  const nums = tokens.filter((t) => t.type === 'num').map((t) => t.value).sort((a, b) => a - b);
  const cv = [...values].sort((a, b) => a - b);
  if (nums.length !== cv.length || nums.some((v, k) => v !== cv[k])) return false;

  // 调度场算法求值（分数运算）
  const output = [];
  const opStack = [];
  const prec = { '+': 1, '-': 1, '*': 2, '/': 2 };
  let prevWasOp = true; // 禁止一元运算符
  for (const t of tokens) {
    if (t.type === 'num') {
      output.push(frac(t.value));
      prevWasOp = false;
    } else if (t.value === '(') {
      if (!prevWasOp) return false;
      opStack.push('(');
    } else if (t.value === ')') {
      if (prevWasOp) return false;
      while (opStack.length && opStack[opStack.length - 1] !== '(') output.push(opStack.pop());
      if (!opStack.length) return false;
      opStack.pop();
      prevWasOp = false;
    } else {
      if (prevWasOp) return false;
      while (opStack.length && opStack[opStack.length - 1] !== '(' && prec[opStack[opStack.length - 1]] >= prec[t.value]) {
        output.push(opStack.pop());
      }
      opStack.push(t.value);
      prevWasOp = true;
    }
  }
  if (prevWasOp) return false;
  while (opStack.length) {
    const op = opStack.pop();
    if (op === '(') return false;
    output.push(op);
  }
  const stack = [];
  for (const item of output) {
    if (typeof item === 'object') {
      stack.push(item);
    } else {
      if (stack.length < 2) return false;
      const b = stack.pop();
      const a = stack.pop();
      const r = fApply(a, b, item);
      if (!r) return false;
      stack.push(r);
    }
  }
  if (stack.length !== 1) return false;
  return stack[0].n === 24 && stack[0].d === 1;
}

function game24RoomListView() {
  return [...game24Rooms.values()].map((r) => ({
    id: r.id,
    name: r.name,
    playerCount: r.players.length,
    maxPlayers: 4,
    status: r.status,
  }));
}

function game24RoomStateView(room) {
  return {
    id: room.id,
    roomId: room.id,
    roomName: room.name,
    name: room.name,
    isStarted: room.status === 'playing',
    status: room.status,
    players: room.players.map((p) => ({
      userId: p.userId,
      username: p.username,
      isReady: p.ready,
      ready: p.ready,
      isHost: p.isHost,
      score: p.score,
    })),
  };
}

function game24ScoresByUsername(room) {
  const scores = {};
  for (const p of room.players) scores[p.username] = p.score;
  return scores;
}

function game24GameStatePayload(room) {
  const g = room.game;
  return {
    cards: g.values.map((v) => ({ value: v, display: card24Display(v) })),
    timeRemaining: Math.max(0, Math.ceil((g.deadline - Date.now()) / 1000)),
    round: g.round,
    scores: game24ScoresByUsername(room),
  };
}

function broadcastGame24Lobby() {
  for (const s of io.sockets.sockets.values()) {
    if (s.data.gameType === 'game24') s.emit('room_list', game24RoomListView());
  }
}

function broadcastGame24Room(room) {
  for (const p of room.players) {
    if (!p.socketId) continue;
    const sock = io.sockets.sockets.get(p.socketId);
    if (sock) sock.emit('room_update', game24RoomStateView(room));
  }
}

function broadcastGame24(room, event, payload) {
  for (const p of room.players) {
    if (!p.socketId) continue;
    const sock = io.sockets.sockets.get(p.socketId);
    if (sock) sock.emit(event, payload);
  }
}

function checkGame24Start(room) {
  if (room.status !== 'waiting') return;
  if (room.players.length < 1) return;
  if (!room.players.every((p) => p.ready)) return;
  startGame24(room);
}

function startGame24(room) {
  room.status = 'playing';
  const deal = genGame24Deal();
  room.game = {
    values: deal.values,
    sol: deal.sol,
    round: 1,
    deadline: Date.now() + GAME24_ROUND_SECONDS * 1000,
    solvedThisRound: false,
    timer: null,
    botTimer: null,
  };
  broadcastGame24(room, 'game_started', game24GameStatePayload(room));
  broadcastGame24Lobby();
  room.game.timer = setInterval(() => game24Tick(room), 1000);
  scheduleGame24Bot(room);
}

function game24Tick(room) {
  const g = room.game;
  if (!g) return;
  const remaining = Math.max(0, Math.ceil((g.deadline - Date.now()) / 1000));
  broadcastGame24(room, 'timer_update', { timeRemaining: remaining });
  if (remaining <= 0) game24NextRound(room);
}

function scheduleGame24Bot(room) {
  const g = room.game;
  if (!g || !g.sol) return;
  const bot = room.players.find((p) => p.isBot);
  if (!bot) return;
  const round = g.round;
  // 机器人 8~22 秒内作答（70% 概率答对）
  g.botTimer = setTimeout(() => {
    if (!room.game || room.game.round !== round || room.game.solvedThisRound) return;
    if (Math.random() < 0.7) game24CorrectAnswer(room, bot);
  }, 8000 + Math.random() * 14000);
}

function game24CorrectAnswer(room, player) {
  const g = room.game;
  if (!g || g.solvedThisRound) return;
  g.solvedThisRound = true;
  player.score += 10;
  game24NextRound(room);
}

function game24NextRound(room) {
  const g = room.game;
  if (!g) return;
  if (g.botTimer) clearTimeout(g.botTimer);
  if (g.round >= GAME24_TOTAL_ROUNDS) {
    game24EndGame(room);
    return;
  }
  g.round++;
  const deal = genGame24Deal();
  g.values = deal.values;
  g.sol = deal.sol;
  g.deadline = Date.now() + GAME24_ROUND_SECONDS * 1000;
  g.solvedThisRound = false;
  broadcastGame24(room, 'game_update', game24GameStatePayload(room));
  scheduleGame24Bot(room);
}

function game24EndGame(room) {
  const g = room.game;
  if (g) {
    if (g.timer) clearInterval(g.timer);
    if (g.botTimer) clearTimeout(g.botTimer);
  }
  const rankings = [...room.players]
    .sort((a, b) => b.score - a.score)
    .map((p, i) => ({ rank: i + 1, username: p.username, score: p.score }));
  broadcastGame24(room, 'game_ended', { rankings });
  room.status = 'waiting';
  room.game = null;
  room.players = room.players.filter((p) => !p.isBot);
  room.players.forEach((p) => { p.ready = false; p.score = 0; });
  broadcastGame24Room(room);
  broadcastGame24Lobby();
}

function game24RemovePlayer(socket, keepSlotIfPlaying = false) {
  const roomId = socket.data.roomId;
  if (!roomId) return;
  const room = game24Rooms.get(roomId);
  if (!room) return;
  const idx = room.players.findIndex((p) => p.socketId === socket.id);
  if (idx >= 0) {
    if (keepSlotIfPlaying && room.status === 'playing') {
      // 游戏中掉线（如房间页→游戏页切换瞬间旧连接先断）：保留槽位，
      // 同一 userId 新连接进来时由 game24ReattachByUserId 接管恢复。
      room.players[idx].socketId = null;
    } else {
      room.players.splice(idx, 1);
      // 没有真人连接且非游戏中：清理房间（避免只剩机器人的僵尸房）
      const hasHuman = room.players.some((p) => !p.isBot);
      if (!hasHuman || room.players.length === 0) {
        if (room.game) {
          if (room.game.timer) clearInterval(room.game.timer);
          if (room.game.botTimer) clearTimeout(room.game.botTimer);
        }
        game24Rooms.delete(roomId);
      } else {
        broadcastGame24Room(room);
      }
    }
  }
  socket.leave(roomId);
  socket.data.roomId = null;
  broadcastGame24Lobby();
}

function handleGame24(socket) {
  socket.on('get_rooms', () => {
    socket.emit('room_list', game24RoomListView());
  });

  socket.on('create_room', () => {
    if (socket.data.roomId) return;
    const room = {
      id: genId(),
      name: '24分游戏房间',
      status: 'waiting',
      players: [],
      game: null,
    };
    room.players.push({
      socketId: socket.id, isBot: false, userId: socket.data.userId,
      username: socket.data.username, ready: false, isHost: true, score: 0,
    });
    game24Rooms.set(room.id, room);
    socket.join(room.id);
    socket.data.roomId = room.id;
    socket.emit('room_created', game24RoomStateView(room));
    broadcastGame24Lobby();

    // 单设备可玩：2 秒后进一个机器人并自动准备
    setTimeout(() => {
      if (!game24Rooms.has(room.id) || room.status !== 'waiting') return;
      if (room.players.length >= 2) return;
      room.players.push({
        socketId: null, isBot: true, userId: `bot24-${room.id}`,
        username: '机器人·小算', ready: true, isHost: false, score: 0,
      });
      broadcastGame24Room(room);
      broadcastGame24Lobby();
      checkGame24Start(room);
    }, 2000);
  });

  socket.on('join_room', (data) => {
    const { roomId } = parsePayload(data);
    const room = game24Rooms.get(roomId);
    if (!room) return socket.emit('error', { message: '房间不存在' });
    // 幂等：客户端在 room_created 后会自动 join 同一房间（建房者已在房内），
    // 若走移除再加入流程，移除瞬间房间变空会被删除，导致机器人永不进房
    if (socket.data.roomId === roomId) {
      return socket.emit('joined_room', game24RoomStateView(room));
    }
    if (room.players.length >= 4) return socket.emit('error', { message: '房间已满' });
    if (socket.data.roomId) game24RemovePlayer(socket);
    room.players.push({
      socketId: socket.id, isBot: false, userId: socket.data.userId,
      username: socket.data.username, ready: false, isHost: false, score: 0,
    });
    socket.join(room.id);
    socket.data.roomId = room.id;
    socket.emit('joined_room', game24RoomStateView(room));
    broadcastGame24Room(room);
    broadcastGame24Lobby();
  });

  socket.on('toggle_ready', () => {
    const room = game24Rooms.get(socket.data.roomId);
    if (!room || room.status !== 'waiting') return;
    const me = room.players.find((p) => p.socketId === socket.id);
    if (!me) return;
    me.ready = !me.ready;
    broadcastGame24Room(room);
    checkGame24Start(room);
  });

  socket.on('submit_answer', (data) => {
    const room = game24Rooms.get(socket.data.roomId);
    if (!room || room.status !== 'playing' || !room.game) return;
    const me = room.players.find((p) => p.socketId === socket.id);
    if (!me) return;
    const { expression } = parsePayload(data);
    if (checkGame24Expression(expression, room.game.values)) {
      game24CorrectAnswer(room, me);
    }
  });

  socket.on('leave_room', () => game24RemovePlayer(socket));

  socket.on('reconnect_game', (data) => {
    const { roomId } = parsePayload(data);
    const room = game24Rooms.get(roomId);
    if (!room) return socket.emit('reconnect_failed', { message: '房间不存在' });
    // 按 userId 找回原玩家（重连是新 socket）
    const me = room.players.find((p) => p.userId === socket.data.userId && p.isBot !== true);
    if (me) {
      me.socketId = socket.id;
    } else {
      room.players.push({
        socketId: socket.id, isBot: false, userId: socket.data.userId,
        username: socket.data.username, ready: false, isHost: false, score: 0,
      });
    }
    socket.join(room.id);
    socket.data.roomId = room.id;
    socket.emit('reconnected', game24RoomStateView(room));
    broadcastGame24Room(room);
    if (room.status === 'playing' && room.game) {
      socket.emit('game_update', game24GameStatePayload(room));
    }
  });
}

// 按 userId 接管回原房间槽位：客户端从房间页跳游戏页会新建连接，
// 旧连接断开虽移除玩家，但同一 userId 重连时应恢复其座位与游戏状态。
function game24ReattachByUserId(socket) {
  for (const room of game24Rooms.values()) {
    const me = room.players.find((p) => !p.isBot && p.userId === socket.data.userId);
    if (!me) continue;
    me.socketId = socket.id;
    socket.join(room.id);
    socket.data.roomId = room.id;
    socket.emit('joined_room', game24RoomStateView(room));
    if (room.status === 'playing' && room.game) {
      socket.emit('game_update', game24GameStatePayload(room));
    }
    console.log(`[socket.io] game24 用户 ${socket.data.userId} 接管回房间 ${room.id}`);
    return true;
  }
  return false;
}

// ============================== 连接入口 ==============================

io.on('connection', (socket) => {
  const auth = socket.handshake.auth || {};
  const isGame24 = auth.gameType === 'game24';
  socket.data.gameType = isGame24 ? 'game24' : 'guandan';
  socket.data.userId = String(auth.userId || `anon-${socket.id.slice(0, 8)}`);
  socket.data.username = String(auth.username || `玩家${Math.floor(1000 + Math.random() * 9000)}`);
  socket.data.roomId = null;

  console.log(`[socket.io] 连接 ${socket.id} gameType=${socket.data.gameType} user=${socket.data.username} transport=${socket.conn.transport.name}`);

  socket.on('pong', () => { /* 应用层心跳回应，连接本身由 engine.io 保活 */ });

  if (isGame24) {
    handleGame24(socket);
    // 新建连接时尝试按 userId 接管回原房间（房间页→游戏页切换场景）
    game24ReattachByUserId(socket);
  } else {
    handleGuandan(socket);
    // 同理：掼蛋游戏页新建连接时按 userId 接管回原房间座位
    guandanReattachByUserId(socket);
  }

  socket.on('disconnect', (reason) => {
    console.log(`[socket.io] 断开 ${socket.id} (${reason})`);
    if (socket.data.gameType === 'game24') game24RemovePlayer(socket, true);
    else guandanRemovePlayer(socket, true);
  });
});

server.listen(SIO_PORT, SIO_BIND_HOST, () => {
  console.log(`🎴 掼蛋/24点 socket.io 进程已启动: bind=${SIO_BIND_HOST}:${SIO_PORT} path=/socket.io`);
});

process.on('SIGTERM', () => {
  console.log('socket.io 收到 SIGTERM，关闭中...');
  io.close(() => process.exit(0));
  setTimeout(() => process.exit(0), 3000).unref();
});
process.on('SIGINT', () => process.exit(0));
