/**
 * 积分领域服务（服务端权威、动态计算免回填）
 *
 * 从 routes/points.js 抽出，供积分路由与管理后台路由共用：
 *   earned  = min( 有效交费总额 × POINTS_PER_YUAN + 已达里程碑奖励, POINTS_CAP )
 *   balance = clamp( earned + 赠送净额 + 管理员调整净额, 0, POINTS_CAP )
 */
const { pool, getDb } = require('../database/pool');
const { LOCAL_DAY_START_SQL } = require('../utils/localDate');
const cfg = require('../config/pointsConfig');

// 懒建表：老库（schema.sql 仅在 DB_INIT=1 时全量执行）首次访问积分接口时补建
// single-flight：并发请求共享同一次建表 Promise，避免冷启动并发初始化竞态
let initPromise = null;
async function initTables() {
  await pool.query(`
    CREATE TABLE IF NOT EXISTS payment_records (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      userId INTEGER NOT NULL,
      amount DECIMAL(10,2) NOT NULL,
      paidAt DATE NOT NULL,
      note VARCHAR(200) DEFAULT '',
      recordedBy INTEGER NOT NULL,
      status INTEGER NOT NULL DEFAULT 1,
      createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE
    )
  `);
  await pool.query(
    'CREATE INDEX IF NOT EXISTS idx_payment_user ON payment_records(userId, status)'
  );
  await pool.query(`
    CREATE TABLE IF NOT EXISTS points_ledger (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      fromUserId INTEGER NOT NULL,
      toUserId INTEGER NOT NULL,
      amount INTEGER NOT NULL,
      message VARCHAR(100) DEFAULT '',
      createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (fromUserId) REFERENCES users(id) ON DELETE CASCADE,
      FOREIGN KEY (toUserId) REFERENCES users(id) ON DELETE CASCADE
    )
  `);
  await pool.query(
    'CREATE INDEX IF NOT EXISTS idx_ledger_from ON points_ledger(fromUserId, createdAt)'
  );
  await pool.query(
    'CREATE INDEX IF NOT EXISTS idx_ledger_to ON points_ledger(toUserId, createdAt)'
  );
  // 管理员积分调整（发放/回收）——与用户间赠送流水分离，保持 points_ledger 语义纯净
  await pool.query(`
    CREATE TABLE IF NOT EXISTS points_adjustments (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      userId INTEGER NOT NULL,
      delta INTEGER NOT NULL,
      reason VARCHAR(200) DEFAULT '',
      operatorId INTEGER NOT NULL,
      createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE,
      FOREIGN KEY (operatorId) REFERENCES users(id) ON DELETE CASCADE
    )
  `);
  await pool.query(
    'CREATE INDEX IF NOT EXISTS idx_adjust_user ON points_adjustments(userId, createdAt)'
  );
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

// 批量计算多用户积分（4 条聚合查询，消除逐用户 N+1）
function computePointsBatchSync(db, userIds) {
  const result = new Map();
  if (!userIds || userIds.length === 0) return result;
  const ph = userIds.map(() => '?').join(',');
  for (const id of userIds) {
    result.set(id, { earned: 0, netGift: 0, netAdjust: 0, balance: 0, days: 0, paymentPoints: 0, milestonePoints: 0 });
  }

  const payRows = db
    .prepare(`SELECT userId, COALESCE(SUM(amount), 0) AS total FROM payment_records WHERE status = 1 AND userId IN (${ph}) GROUP BY userId`)
    .all(...userIds);
  for (const r of payRows) {
    const p = result.get(r.userId);
    if (p) p.paymentPoints = Math.round(Number(r.total) * cfg.POINTS_PER_YUAN);
  }

  const userRows = db
    .prepare(`SELECT id, julianday('now') - julianday(createdAt) AS days FROM users WHERE id IN (${ph})`)
    .all(...userIds);
  for (const r of userRows) {
    const p = result.get(r.id);
    if (!p) continue;
    p.days = Math.max(0, Math.floor(Number(r.days)));
    for (const m of cfg.POINTS_MILESTONES) {
      if (p.days >= m.days) p.milestonePoints += m.points;
    }
  }

  const giftRows = db
    .prepare(`SELECT fromUserId, toUserId, amount FROM points_ledger WHERE fromUserId IN (${ph}) OR toUserId IN (${ph})`)
    .all(...userIds, ...userIds);
  for (const r of giftRows) {
    const inP = result.get(r.toUserId);
    if (inP) inP.netGift += Number(r.amount);
    const outP = result.get(r.fromUserId);
    if (outP) outP.netGift -= Number(r.amount);
  }

  const adjRows = db
    .prepare(`SELECT userId, COALESCE(SUM(delta), 0) AS net FROM points_adjustments WHERE userId IN (${ph}) GROUP BY userId`)
    .all(...userIds);
  for (const r of adjRows) {
    const p = result.get(r.userId);
    if (p) p.netAdjust = Number(r.net);
  }

  for (const p of result.values()) {
    p.earned = Math.min(p.paymentPoints + p.milestonePoints, cfg.POINTS_CAP);
    p.balance = Math.max(0, Math.min(p.earned + p.netGift + p.netAdjust, cfg.POINTS_CAP));
  }
  return result;
}

// 同步版本：供 better-sqlite3 事务内复用（db.prepare().get()）
function computePointsSync(db, userId) {
  return computePointsBatchSync(db, [userId]).get(userId) || {
    earned: 0, netGift: 0, netAdjust: 0, balance: 0, days: 0, paymentPoints: 0, milestonePoints: 0,
  };
}

async function computePoints(userId) {
  return computePointsSync(getDb(), userId);
}

async function sumGiftOutToday(userId) {
  const [rows] = await pool.query(
    `SELECT COALESCE(SUM(amount), 0) AS s FROM points_ledger WHERE fromUserId = ? AND createdAt >= ${LOCAL_DAY_START_SQL}`,
    [userId]
  );
  return Number(rows[0].s);
}

module.exports = {
  ensureTables,
  computePointsSync,
  computePointsBatchSync,
  computePoints,
  sumGiftOutToday,
};
