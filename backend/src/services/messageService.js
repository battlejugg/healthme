/**
 * 站内消息服务：消息表懒建、写入（幂等 dedupeKey）、未读统计、周年祝福懒生成
 *
 * 周年消息免 cron 设计：后端跑 8 个 cluster worker，无定时任务基础设施。
 * 用户每次拉取消息列表时检查今天是否为其注册周年（月/日相同且满 ≥1 年），
 * 是则 INSERT OR IGNORE 一条祝福消息，dedupeKey UNIQUE 保证全年只生成一次、
 * 跨 worker 幂等。
 */
const { pool, getDb } = require('../database/pool');

// single-flight：并发请求共享同一次建表 Promise，避免冷启动并发初始化竞态
let initPromise = null;
async function initTables() {
  await pool.query(`
    CREATE TABLE IF NOT EXISTS messages (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      userId INTEGER NOT NULL,
      type TEXT NOT NULL,
      title TEXT NOT NULL,
      body TEXT DEFAULT '',
      refType TEXT DEFAULT '',
      refId INTEGER DEFAULT 0,
      dedupeKey TEXT UNIQUE,
      isRead INTEGER NOT NULL DEFAULT 0,
      createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE
    )
  `);
  await pool.query('CREATE INDEX IF NOT EXISTS idx_msg_user ON messages(userId, id DESC)');
  await pool.query('CREATE INDEX IF NOT EXISTS idx_msg_unread ON messages(userId, isRead)');
  // 公告元数据（管理员发布记录；实际送达通过为每个用户插一条 messages 行）
  await pool.query(`
    CREATE TABLE IF NOT EXISTS announcements (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      title TEXT NOT NULL,
      body TEXT DEFAULT '',
      publisherId INTEGER NOT NULL,
      createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (publisherId) REFERENCES users(id) ON DELETE CASCADE
    )
  `);
}

function ensureTables() {
  if (!initPromise) {
    initPromise = initTables().catch((err) => {
      initPromise = null; // 失败后允许下次请求重试
      throw err;
    });
  }
  return initPromise;
}

/**
 * 插入一条消息（幂等：dedupeKey 冲突时静默跳过）
 * db 传入 better-sqlite3 实例（可在事务内复用）；不传则用全局连接。
 */
function insertMessage(db, msg) {
  const d = db || getDb();
  return d
    .prepare(
      `INSERT OR IGNORE INTO messages (userId, type, title, body, refType, refId, dedupeKey)
       VALUES (?, ?, ?, ?, ?, ?, ?)`
    )
    .run(
      msg.userId,
      msg.type,
      msg.title,
      msg.body || '',
      msg.refType || '',
      msg.refId || 0,
      msg.dedupeKey || null
    );
}

// 今天（UTC 日期，与库内 datetime('now') 一致）是否为该用户注册周年（满 ≥1 年）
function isAnniversaryToday(createdAtStr, todayStr) {
  const reg = String(createdAtStr || '').slice(0, 10);
  if (reg.length !== 10 || reg.slice(0, 4) >= todayStr.slice(0, 4)) return false; // 未满 1 年
  return reg.slice(5) === todayStr.slice(5); // 月-日 相同
}

/**
 * 周年祝福懒生成：拉取消息列表时调用。
 * dedupeKey = anniv:{userId}:{今天日期}，全年只生成一次。
 */
function ensureAnniversaryMessage(db, userId, createdAtStr, todayStr) {
  if (!isAnniversaryToday(createdAtStr, todayStr)) return;
  const regYear = String(createdAtStr).slice(0, 4);
  const years = Number(todayStr.slice(0, 4)) - Number(regYear);
  insertMessage(db, {
    userId,
    type: 'anniversary',
    title: `注册 ${years} 周年快乐！`,
    body: `感谢你在 Health Me 陪伴了 ${years} 年，愿健康常伴！`,
    refType: 'anniversary',
    refId: years,
    dedupeKey: `anniv:${userId}:${todayStr}`,
  });
}

async function countUnread(userId) {
  const [rows] = await pool.query(
    'SELECT COUNT(*) AS n FROM messages WHERE userId = ? AND isRead = 0',
    [userId]
  );
  return Number(rows[0].n);
}

module.exports = {
  ensureTables,
  insertMessage,
  ensureAnniversaryMessage,
  isAnniversaryToday,
  countUnread,
};
