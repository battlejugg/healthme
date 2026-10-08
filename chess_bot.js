/**
 * 象棋联机「双机器人完整对弈」自动化测试
 *
 * 在同一进程内启动两个虚拟玩家（红方 bot-red / 黑方 bot-black），
 * 连接后端象棋 WS，完整跑一遍联机管线并输出 PASS/FAIL 报告：
 *   进房(joined) → 准备(playerReady) → 开局(gameStart) → 多步走子(chessMove)
 *   → 提和(requestDraw) → 接受(respondDraw) → 结束(gameOver)
 *
 * 用于在无真机账号的情况下验证象棋联机后端与消息协议。
 * 用法：node chess_bot.js
 */

const WebSocket = require('ws');

const HOST = 'ws://127.0.0.1:9090';
const ROOM_ID = 'bot-duel';
const THINK_MS = 400;            // 每步思考延迟
const BLACK_MOVES_BEFORE_DRAW = 8; // 黑方走满这么多步后提和

// ---------------- 测试事件收集 ----------------
const events = {
  joined: 0, ready: 0, gameStart: 0, moves: 0,
  drawRequest: 0, gameOver: 0, errors: []
};

function log(msg) {
  console.log(`[${new Date().toLocaleTimeString('zh-CN', { hour12: false })}] ${msg}`);
}

// ---------------- 中国象棋规则引擎（纯函数，board 为棋子数组） ----------------

function pieceAt(x, y, board) {
  return board.find(p => p.x === x && p.y === y) || null;
}
function inBoard(x, y) { return x >= 0 && x <= 8 && y >= 0 && y <= 9; }
function inPalace(x, y, color) {
  if (x < 3 || x > 5) return false;
  return color === 'red' ? y >= 7 && y <= 9 : y >= 0 && y <= 2;
}
function ownSide(y, color) { return color === 'red' ? y >= 5 : y <= 4; }
function countBetween(x1, y1, x2, y2, board) {
  let n = 0;
  if (x1 === x2) {
    const [a, b] = [Math.min(y1, y2), Math.max(y1, y2)];
    for (let y = a + 1; y < b; y++) if (pieceAt(x1, y, board)) n++;
  } else if (y1 === y2) {
    const [a, b] = [Math.min(x1, x2), Math.max(x1, x2)];
    for (let x = a + 1; x < b; x++) if (pieceAt(x, y1, board)) n++;
  }
  return n;
}

// 伪合法走法（不含送将检查）
function pseudoMoves(piece, board) {
  const moves = [];
  const { x, y, color } = piece;
  const dir = color === 'red' ? -1 : 1;
  const tryAdd = (tx, ty) => {
    if (!inBoard(tx, ty)) return;
    const t = pieceAt(tx, ty, board);
    if (t && t.color === color) return;
    moves.push({ toX: tx, toY: ty });
  };
  switch (piece.type) {
    case 'king':
      tryAdd(x + 1, y); tryAdd(x - 1, y); tryAdd(x, y + 1); tryAdd(x, y - 1);
      return moves.filter(m => inPalace(m.toX, m.toY, color));
    case 'advisor':
      [[1, 1], [1, -1], [-1, 1], [-1, -1]].forEach(([dx, dy]) => tryAdd(x + dx, y + dy));
      return moves.filter(m => inPalace(m.toX, m.toY, color));
    case 'bishop':
      [[2, 2], [2, -2], [-2, 2], [-2, -2]].forEach(([dx, dy]) => {
        const tx = x + dx, ty = y + dy;
        if (!inBoard(tx, ty) || !ownSide(ty, color)) return;
        if (pieceAt(x + dx / 2, y + dy / 2, board)) return;
        tryAdd(tx, ty);
      });
      return moves;
    case 'knight':
      [[1, 2], [1, -2], [-1, 2], [-1, -2], [2, 1], [2, -1], [-2, 1], [-2, -1]].forEach(([dx, dy]) => {
        const legX = Math.abs(dx) === 2 ? x + dx / 2 : x;
        const legY = Math.abs(dy) === 2 ? y + dy / 2 : y;
        if (pieceAt(legX, legY, board)) return;
        tryAdd(x + dx, y + dy);
      });
      return moves;
    case 'rook':
      for (const [dx, dy] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
        let tx = x + dx, ty = y + dy;
        while (inBoard(tx, ty)) {
          const t = pieceAt(tx, ty, board);
          if (t) { if (t.color !== color) moves.push({ toX: tx, toY: ty }); break; }
          moves.push({ toX: tx, toY: ty });
          tx += dx; ty += dy;
        }
      }
      return moves;
    case 'cannon':
      for (const [dx, dy] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
        let tx = x + dx, ty = y + dy, jumped = false;
        while (inBoard(tx, ty)) {
          const t = pieceAt(tx, ty, board);
          if (!jumped) {
            if (t) jumped = true; else moves.push({ toX: tx, toY: ty });
          } else if (t) {
            if (t.color !== color) moves.push({ toX: tx, toY: ty });
            break;
          }
          tx += dx; ty += dy;
        }
      }
      return moves;
    case 'pawn':
      tryAdd(x, y + dir);
      if (!ownSide(y, color)) { tryAdd(x + 1, y); tryAdd(x - 1, y); }
      return moves;
    default:
      return moves;
  }
}

function findKing(color, board) {
  return board.find(p => p.type === 'king' && p.color === color) || null;
}

// 某位置是否被 byColor 攻击（含将帅照面）
function isAttacked(tx, ty, byColor, board) {
  for (const p of board) {
    if (p.color !== byColor) continue;
    if (p.type === 'king') {
      if (p.x === tx && countBetween(p.x, p.y, tx, ty, board) === 0) return true;
      continue;
    }
    if (p.type === 'pawn') {
      const dir = byColor === 'red' ? -1 : 1;
      if (p.x === tx && p.y + dir === ty) return true;
      if (!ownSide(p.y, byColor) && p.y === ty && Math.abs(p.x - tx) === 1) return true;
      continue;
    }
    if (pseudoMoves(p, board).some(m => m.toX === tx && m.toY === ty)) return true;
  }
  return false;
}

// 生成全部合法走法（排除送将；不吃对方将/帅以延长对局）
function legalMoves(color, board) {
  const result = [];
  for (const p of board) {
    if (p.color !== color) continue;
    for (const m of pseudoMoves(p, board)) {
      const target = pieceAt(m.toX, m.toY, board);
      if (target && target.type === 'king') continue;
      const sim = board.map(q => ({ ...q }));
      const me = sim.find(q => q.x === p.x && q.y === p.y && q.color === color);
      const cap = sim.find(q => q.x === m.toX && q.y === m.toY);
      if (cap) sim.splice(sim.indexOf(cap), 1);
      me.x = m.toX; me.y = m.toY;
      const king = findKing(color, sim);
      if (king && isAttacked(king.x, king.y, color === 'red' ? 'black' : 'red', sim)) continue;
      result.push({ fromX: p.x, fromY: p.y, toX: m.toX, toY: m.toY, capture: !!target });
    }
  }
  return result;
}

// ---------------- 机器人 ----------------

class Bot {
  constructor(playerId) {
    this.playerId = playerId;
    this.myColor = null;
    this.pieces = [];
    this.currentTurn = 'red';
    this.isGameOver = false;
    this.started = false;
    this.myMoves = 0;
    this.proposedDraw = false;
    this.ws = null;
  }

  connect() {
    const url = `${HOST}/ws/chess/${ROOM_ID}?playerId=${this.playerId}`;
    log(`[${this.playerId}] 连接 ${url}`);
    this.ws = new WebSocket(url);

    this.ws.on('open', () => {
      log(`[${this.playerId}] 已连接，发送 playerReady`);
      this.ws.send(JSON.stringify({ type: 'playerReady', payload: { ready: true } }));
    });

    this.ws.on('message', (raw) => {
      let msg;
      try { msg = JSON.parse(raw.toString()); } catch { return; }
      this.handle(msg);
    });

    this.ws.on('close', (code) => log(`[${this.playerId}] 连接关闭 (code=${code})`));
    this.ws.on('error', (err) => {
      log(`[${this.playerId}] WS 错误: ${err.message}`);
      events.errors.push(`${this.playerId}: ${err.message}`);
    });
  }

  send(obj) { this.ws.send(JSON.stringify(obj)); }

  handle(msg) {
    const { type, data, message } = msg;
    switch (type) {
      case 'joined':
        this.myColor = data.color;
        events.joined++;
        log(`[${this.playerId}] 加入房间 ${data.roomId}，执 ${this.myColor === 'red' ? '红' : '黑'}`);
        break;
      case 'playerJoined':
        log(`[${this.playerId}] 对手加入: ${data.playerId}（人数 ${data.playerCount}）`);
        break;
      case 'gameState':
        this.pieces = data.board.pieces.map(p => ({ ...p }));
        this.currentTurn = data.currentTurn;
        this.isGameOver = data.isGameOver;
        break;
      case 'gameStart':
        this.started = true;
        this.isGameOver = false;
        this.pieces = data.board.pieces.map(p => ({ ...p }));
        this.currentTurn = data.currentTurn;
        events.gameStart++;
        log(`[${this.playerId}] 对局开始，轮到 ${this.currentTurn}`);
        if (this.currentTurn === this.myColor) setTimeout(() => this.makeMove(), THINK_MS);
        break;
      case 'playerReady':
        events.ready++;
        break;
      case 'chessMove': {
        this.applyMove(data);
        this.currentTurn = data.currentTurn;
        this.isGameOver = data.isGameOver;
        if (data.isGameOver) { log(`[${this.playerId}] 对局结束，胜者 ${data.winner}`); break; }
        if (data.playerId !== this.playerId) {
          events.moves++;
          if (this.currentTurn === this.myColor) setTimeout(() => this.makeMove(), THINK_MS);
        }
        break;
      }
      case 'drawRequest':
        events.drawRequest++;
        log(`[${this.playerId}] 收到提和，接受`);
        this.send({ type: 'respondDraw', payload: { accept: true } });
        break;
      case 'gameOver':
        this.isGameOver = true;
        events.gameOver++;
        log(`[${this.playerId}] gameOver: winner=${data.winner} reason=${data.reason}`);
        break;
      case 'error':
        log(`[${this.playerId}] 服务端错误: ${message}`);
        events.errors.push(`${this.playerId}: ${message}`);
        break;
      default:
        break;
    }
  }

  applyMove(data) {
    const { from, to } = data;
    const moving = pieceAt(from.x, from.y, this.pieces);
    if (!moving) return;
    const cap = pieceAt(to.x, to.y, this.pieces);
    if (cap) this.pieces = this.pieces.filter(p => p !== cap);
    moving.x = to.x; moving.y = to.y;
  }

  makeMove() {
    if (this.isGameOver || this.currentTurn !== this.myColor) return;
    const moves = legalMoves(this.myColor, this.pieces);
    if (moves.length === 0) {
      log(`[${this.playerId}] 无合法走法，认输`);
      this.send({ type: 'chessResign', payload: {} });
      return;
    }
    const captures = moves.filter(m => m.capture);
    const pool = captures.length > 0 && Math.random() < 0.6 ? captures : moves;
    const mv = pool[Math.floor(Math.random() * pool.length)];
    this.myMoves++;
    log(`[${this.playerId}] 第${this.myMoves}步: (${mv.fromX},${mv.fromY})->(${mv.toX},${mv.toY})${mv.capture ? ' [吃子]' : ''}`);
    this.send({ type: 'chessMove', payload: { fromX: mv.fromX, fromY: mv.fromY, toX: mv.toX, toY: mv.toY } });

    // 黑方走满指定步数后提和，触发 requestDraw/respondDraw/gameOver 链路
    if (this.myColor === 'black' && this.myMoves >= BLACK_MOVES_BEFORE_DRAW && !this.proposedDraw) {
      this.proposedDraw = true;
      setTimeout(() => {
        log(`[${this.playerId}] 提和 (requestDraw)`);
        this.send({ type: 'requestDraw', payload: {} });
      }, THINK_MS);
    }
  }
}

// ---------------- 启动 ----------------

const red = new Bot('bot-red');
const black = new Bot('bot-black');
red.connect();
setTimeout(() => black.connect(), 500); // 稍后进房，确保红方先拿到 red 颜色

// 30 秒后输出测试报告并退出
setTimeout(() => {
  console.log('\n========== 象棋联机双机器人测试报告 ==========');
  const checks = [
    ['双方进房 (joined=2)', events.joined >= 2],
    ['准备广播 (playerReady≥2)', events.ready >= 2],
    ['开局广播 (gameStart=2)', events.gameStart >= 2],
    ['走子交互 (chessMove≥6)', events.moves >= 6],
    ['提和/应和 (drawRequest≥1)', events.drawRequest >= 1],
    ['对局结束 (gameOver=2)', events.gameOver >= 2],
    ['无服务端错误', events.errors.length === 0]
  ];
  let allPass = true;
  for (const [name, ok] of checks) {
    console.log(`  [${ok ? 'PASS' : 'FAIL'}] ${name}`);
    if (!ok) allPass = false;
  }
  if (events.errors.length > 0) console.log('  错误明细:', events.errors);
  console.log(`  总走子数: ${events.moves}，总体结果: ${allPass ? '✅ 全部通过' : '❌ 存在失败项'}`);
  console.log('==============================================\n');
  try { red.ws.close(); black.ws.close(); } catch {}
  process.exit(allPass ? 0 : 1);
}, 30000);
