/**
 * 积分领域服务（服务端权威、动态计算免回填）
 *
 * 从 routes/points.js 抽出，供积分路由与管理后台路由共用：
 *   earned  = min( 有效交费总额 × POINTS_PER_YUAN + 已达里程碑奖励, POINTS_CAP )
 *   balance = clamp( earned + 赠送净额 + 管理员调整净额, 0, POINTS_CAP )
 */
const { pool, getDb } = require('../database/pool');
const cfg = require('../config/pointsConfig');

// 懒建表：老库（schema.sql 仅在 DB_INIT=1 时全量执行）首次访问积分接口时补建
let tableReady = false;
async function ensureTables() {
  if (tableReady) return;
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
  tableReady = true;
}

// 同步版本：供 better-sqlite3 事务内复用（db.prepare().get()）
function computePointsSync(db, userId) {
  const pay = db
    .prepare('SELECT COALESCE(SUM(amount), 0) AS total FROM payment_records WHERE userId = ? AND status = 1')
    .get(userId);
  const paymentPoints = Math.round(Number(pay.total) * cfg.POINTS_PER_YUAN);

  const user = db
    .prepare("SELECT julianday('now') - julianday(createdAt) AS days FROM users WHERE id = ?")
    .get(userId);
  const days = user ? Math.max(0, Math.floor(Number(user.days))) : 0;
  let milestonePoints = 0;
  for (const m of cfg.POINTS_MILESTONES) {
    if (days >= m.days) milestonePoints += m.points;
  }

  const earned = Math.min(paymentPoints + milestonePoints, cfg.POINTS_CAP);

  const gift = db
    .prepare(
      `SELECT COALESCE(SUM(CASE WHEN toUserId = ? THEN amount ELSE -amount END), 0) AS net
       FROM points_ledger WHERE fromUserId = ? OR toUserId = ?`
    )
    .get(userId, userId, userId);
  const netGift = Number(gift.net);

  const adj = db
    .prepare('SELECT COALESCE(SUM(delta), 0) AS net FROM points_adjustments WHERE userId = ?')
    .get(userId);
  const netAdjust = Number(adj.net);

  const balance = Math.max(0, Math.min(earned + netGift + netAdjust, cfg.POINTS_CAP));
  return { earned, netGift, netAdjust, balance, days, paymentPoints, milestonePoints };
}

async function computePoints(userId) {
  return computePointsSync(getDb(), userId);
}

async function sumGiftOutToday(userId) {
  const [rows] = await pool.query(
    "SELECT COALESCE(SUM(amount), 0) AS s FROM points_ledger WHERE fromUserId = ? AND createdAt >= datetime('now', 'start of day')",
    [userId]
  );
  return Number(rows[0].s);
}

module.exports = {
  ensureTables,
  computePointsSync,
  computePoints,
  sumGiftOutToday,
};
