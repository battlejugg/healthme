/**
 * 象棋联机走子规则校验（服务端权威）
 *
 * 坐标与 APP 端 ChessEngine 一致：x 0-8（列），y 0-9（行）；
 * 红方在下（y 5-9，兵向前 = y 减小），黑方在上（y 0-4，卒向前 = y 增大）。
 * pieces 元素形如 { type: 'king|advisor|elephant|horse|rook|cannon|pawn', color: 'red|black', x, y }。
 *
 * 校验三层：①移动规则合法（马腿/象眼/塞路/炮架/九宫/过河）；
 * ②走完后己方将/帅不得被吃（含飞将照面）——即禁止送将。
 */

const inBoard = (x, y) => x >= 0 && x <= 8 && y >= 0 && y <= 9;
const pieceAt = (pieces, x, y) => pieces.find((p) => p.x === x && p.y === y) || null;
const isRed = (c) => c === 'red';
const inPalace = (x, y, color) =>
  x >= 3 && x <= 5 && (isRed(color) ? y >= 7 && y <= 9 : y <= 2);
const inOwnArea = (x, y, color) => (isRed(color) ? y >= 5 : y <= 4);

// 两点之间（不含端点）的棋子数，仅限同行或同列
function betweenCount(pieces, x1, y1, x2, y2) {
  let n = 0;
  if (y1 === y2) {
    const [lo, hi] = x1 < x2 ? [x1, x2] : [x2, x1];
    for (const p of pieces) if (p.y === y1 && p.x > lo && p.x < hi) n++;
  } else if (x1 === x2) {
    const [lo, hi] = y1 < y2 ? [y1, y2] : [y2, y1];
    for (const p of pieces) if (p.x === x1 && p.y > lo && p.y < hi) n++;
  }
  return n;
}

// 移动规则（不含送将判定）
function moveRuleOk(pieces, fromX, fromY, toX, toY, piece) {
  const dx = Math.abs(toX - fromX);
  const dy = Math.abs(toY - fromY);
  const color = piece.color;
  switch (piece.type) {
    case 'king':
      if (!((dx === 1 && dy === 0) || (dx === 0 && dy === 1))) return false;
      return inPalace(toX, toY, color);
    case 'advisor':
      if (!(dx === 1 && dy === 1)) return false;
      return inPalace(toX, toY, color);
    case 'elephant':
      if (!(dx === 2 && dy === 2)) return false;
      if (!inOwnArea(toX, toY, color)) return false;
      return !pieceAt(pieces, (fromX + toX) / 2, (fromY + toY) / 2);
    case 'horse': {
      if (!((dx === 1 && dy === 2) || (dx === 2 && dy === 1))) return false;
      // 马腿：从起点向目标方向的正交邻格
      const legX = dx === 2 ? fromX + Math.sign(toX - fromX) : fromX;
      const legY = dy === 2 ? fromY + Math.sign(toY - fromY) : fromY;
      return !pieceAt(pieces, legX, legY);
    }
    case 'rook':
      if (fromX !== toX && fromY !== toY) return false;
      return betweenCount(pieces, fromX, fromY, toX, toY) === 0;
    case 'cannon': {
      if (fromX !== toX && fromY !== toY) return false;
      const n = betweenCount(pieces, fromX, fromY, toX, toY);
      const target = pieceAt(pieces, toX, toY);
      return target ? n === 1 : n === 0;
    }
    case 'pawn': {
      const fwd = isRed(color) ? -1 : 1; // 红方向 y 减小
      if (toX === fromX && toY === fromY + fwd) return true;
      const crossed = isRed(color) ? fromY <= 4 : fromY >= 5;
      if (crossed && toY === fromY && Math.abs(toX - fromX) === 1) return true;
      return false;
    }
    default:
      return false;
  }
}

// (x,y) 是否被 byColor 一方攻击（含将帅照面）
function isAttacked(pieces, x, y, byColor) {
  for (const p of pieces) {
    if (p.color !== byColor) continue;
    const dx = x - p.x;
    const dy = y - p.y;
    const adx = Math.abs(dx);
    const ady = Math.abs(dy);
    switch (p.type) {
      case 'rook':
        if ((p.y === y || p.x === x) && betweenCount(pieces, p.x, p.y, x, y) === 0) return true;
        break;
      case 'cannon':
        if ((p.y === y || p.x === x) && betweenCount(pieces, p.x, p.y, x, y) === 1) return true;
        break;
      case 'king':
        // 相邻一步 或 同列照面（飞将）
        if ((adx === 1 && ady === 0) || (adx === 0 && ady === 1)) return true;
        if (p.x === x && betweenCount(pieces, p.x, p.y, x, y) === 0) return true;
        break;
      case 'horse': {
        if (!((adx === 1 && ady === 2) || (adx === 2 && ady === 1))) break;
        const legX = adx === 2 ? p.x + Math.sign(dx) : p.x;
        const legY = ady === 2 ? p.y + Math.sign(dy) : p.y;
        if (!pieceAt(pieces, legX, legY)) return true;
        break;
      }
      case 'pawn': {
        const fwd = isRed(byColor) ? -1 : 1;
        if (dx === 0 && dy === fwd) return true; // 正前方
        const crossed = isRed(byColor) ? p.y <= 4 : p.y >= 5;
        if (crossed && dy === 0 && adx === 1) return true; // 过河横向
        break;
      }
      // advisor/elephant 永远到不了对方九宫，不构成将军
      default:
        break;
    }
  }
  return false;
}

function findKing(pieces, color) {
  return pieces.find((p) => p.type === 'king' && p.color === color) || null;
}

/**
 * 完整校验：返回 { ok, message }
 * 在 pieces 副本上模拟走子后，己方将/帅不得处于被攻击状态（禁送将/禁照面）。
 */
function validateChessMove(pieces, fromX, fromY, toX, toY, color) {
  if (!inBoard(fromX, fromY) || !inBoard(toX, toY)) return { ok: false, message: '坐标越界' };
  const piece = pieceAt(pieces, fromX, fromY);
  if (!piece) return { ok: false, message: '起点没有棋子' };
  if (piece.color !== color) return { ok: false, message: '不能移动对方的棋子' };
  const target = pieceAt(pieces, toX, toY);
  if (target && target.color === color) return { ok: false, message: '不能吃自己的棋子' };
  if (!moveRuleOk(pieces, fromX, fromY, toX, toY, piece)) return { ok: false, message: '不符合该棋子的走法规则' };

  // 模拟盘上判送将
  const sim = pieces.map((p) => ({ ...p }));
  const moved = sim.find((p) => p.x === fromX && p.y === fromY);
  const cap = sim.find((p) => p.x === toX && p.y === toY);
  if (cap) sim.splice(sim.indexOf(cap), 1);
  moved.x = toX;
  moved.y = toY;
  const king = findKing(sim, color);
  if (!king) return { ok: false, message: '将/帅不存在' };
  const enemy = isRed(color) ? 'black' : 'red';
  if (isAttacked(sim, king.x, king.y, enemy)) return { ok: false, message: '送将非法' };
  return { ok: true };
}

module.exports = { validateChessMove, isAttacked, moveRuleOk };
