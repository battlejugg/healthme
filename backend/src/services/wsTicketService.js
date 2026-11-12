/**
 * WS 一次性连接 ticket 服务
 *
 * 背景：存量客户端把长效 JWT 放进 WS URL query（象棋）/握手参数，
 * nginx / 应用访问日志会留下明文 token。提供"先走 HTTPS 换一次性 ticket、
 * 再用 ticket 建连"的路径：ticket 30 秒有效、单次消费、本身不含任何
 * 可长期利用的凭证，即使泄漏进日志也无法复用。
 *
 * 库为跨进程共享（better-sqlite3/WAL）：http 进程签发，ws/socketio 进程消费。
 */
const crypto = require('crypto');
const { getDb } = require('../database/pool');

const TICKET_TTL_MS = 30 * 1000;

let initPromise = null;
function ensureTable() {
  if (!initPromise) {
    initPromise = (async () => {
      getDb()
        .prepare(
          `CREATE TABLE IF NOT EXISTS ws_tickets (
             ticket TEXT PRIMARY KEY,
             userId INTEGER NOT NULL,
             jti TEXT DEFAULT '',
             expiresAt INTEGER NOT NULL,
             used INTEGER NOT NULL DEFAULT 0
           )`
        )
        .run();
    })().catch((err) => {
      initPromise = null; // 失败后允许下次请求重试
      throw err;
    });
  }
  return initPromise;
}

/** 签发一次性 ticket（须由已鉴权的 HTTPS 请求调用） */
async function issueTicket({ userId, jti = '' }) {
  await ensureTable();
  const db = getDb();
  const now = Date.now();
  // 顺带清理过期残留（1 小时缓冲便于排查）
  db.prepare('DELETE FROM ws_tickets WHERE expiresAt < ?').run(now - 3600 * 1000);
  const ticket = crypto.randomBytes(16).toString('hex');
  db
    .prepare('INSERT INTO ws_tickets (ticket, userId, jti, expiresAt) VALUES (?, ?, ?, ?)')
    .run(ticket, userId, String(jti || ''), now + TICKET_TTL_MS);
  return { ticket, expiresInSec: Math.round(TICKET_TTL_MS / 1000) };
}

/** 消费一次性 ticket：单语句原子置 used，杜绝双花；无效/过期/已用返回 null */
async function consumeTicket(ticket) {
  await ensureTable();
  const t = String(ticket || '');
  if (!/^[0-9a-f]{32}$/.test(t)) return null;
  const db = getDb();
  const info = db
    .prepare('UPDATE ws_tickets SET used = 1 WHERE ticket = ? AND used = 0 AND expiresAt > ?')
    .run(t, Date.now());
  if (info.changes !== 1) return null;
  const row = db.prepare('SELECT userId, jti FROM ws_tickets WHERE ticket = ?').get(t);
  db.prepare('DELETE FROM ws_tickets WHERE ticket = ?').run(t);
  return row ? { userId: row.userId, jti: row.jti } : null;
}

module.exports = { issueTicket, consumeTicket };
