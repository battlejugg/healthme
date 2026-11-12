/**
 * 账号安全中心：登录会话服务
 *
 * 职责：
 *  1. login_devices 表——记录每个账号在各设备上的最近一次登录（设备指纹/名称/IP/时间/活跃 jti）
 *  2. revoked_tokens 表——JWT jti 黑名单（踢出设备、改密、注销时写入；authenticateToken 查询）
 *  3. users.isDeleted 列——账号软删除标记（懒 ALTER，兼容存量库）
 *
 * 多 cluster worker 共享 SQLite 文件，黑名单必须落库（不能内存 Map）。
 * tokenExpiresAt 存 JWT exp 毫秒，踢出时按自然过期时间入黑名单，过期行由 pruneExpired 清理。
 */
const { pool, getDb } = require('../database/pool');

// JWT 最长会话期兜底（与 auth.js 签发默认 expiresIn '7d' 对齐）：
// tokenExpiresAt 缺失时若按 0 入黑名单，pruneExpired 会立即清掉该行导致被踢 token 复活
const MAX_SESSION_MS = 7 * 24 * 3600 * 1000;

// single-flight：并发请求共享同一次建表 Promise，避免冷启动并发初始化竞态
let initPromise = null;

async function initTables() {
  await pool.query(`
    CREATE TABLE IF NOT EXISTS login_devices (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      userId INTEGER NOT NULL,
      deviceId VARCHAR(64) NOT NULL DEFAULT '',
      deviceName VARCHAR(60) NOT NULL DEFAULT '',
      ip VARCHAR(64) DEFAULT '',
      currentJti VARCHAR(36) NOT NULL DEFAULT '',
      tokenExpiresAt INTEGER NOT NULL DEFAULT 0,
      lastLoginAt INTEGER NOT NULL,
      UNIQUE(userId, deviceId)
    )
  `);
  await pool.query(
    'CREATE INDEX IF NOT EXISTS idx_ld_user ON login_devices(userId)'
  );

  await pool.query(`
    CREATE TABLE IF NOT EXISTS revoked_tokens (
      jti VARCHAR(36) PRIMARY KEY,
      userId INTEGER NOT NULL,
      expiresAt INTEGER NOT NULL,
      revokedAt INTEGER NOT NULL
    )
  `);
  await pool.query(
    'CREATE INDEX IF NOT EXISTS idx_rt_expires ON revoked_tokens(expiresAt)'
  );

  // users 补 isDeleted 列（先查列是否存在，避免重复 ALTER；
  // 必须用 SELECT ... FROM pragma_table_info 形式，pool.query 按前缀分派，PRAGMA 不返回行）
  const [userCols] = await pool.query(
    "SELECT name FROM pragma_table_info('users')"
  );
  if (!userCols.some((c) => c.name === 'isDeleted')) {
    try {
      await pool.query('ALTER TABLE users ADD COLUMN isDeleted INTEGER DEFAULT 0');
    } catch {
      // 跨进程并发：另一 worker 已补列，duplicate column 可安全忽略
    }
  }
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

/** jti 是否已被撤销（authenticateToken 每请求调用；jti 为主键，单行索引查） */
async function isJtiRevoked(jti) {
  const [rows] = await pool.query(
    'SELECT 1 AS hit FROM revoked_tokens WHERE jti = ?',
    [jti]
  );
  return rows.length > 0;
}

/** 撤销单个 jti 并清空对应设备行的活跃标记（幂等）。
 *  两步写同事务（immediate 持写锁），避免半途失败造成黑名单与活跃标记不一致 */
async function revokeJti(jti, userId, expiresAt) {
  if (!jti) return;
  const exp = expiresAt > 0 ? expiresAt : Date.now() + MAX_SESSION_MS;
  const db = getDb();
  db.transaction(() => {
    db.prepare(
      'INSERT OR IGNORE INTO revoked_tokens (jti, userId, expiresAt, revokedAt) VALUES (?, ?, ?, ?)'
    ).run(jti, userId, exp, Date.now());
    db.prepare(
      "UPDATE login_devices SET currentJti = '' WHERE userId = ? AND currentJti = ?"
    ).run(userId, jti);
  }).immediate();
}

/** 撤销某用户全部活跃会话（改密/注销时调用，含当前设备）。
 *  SELECT→批量 INSERT→UPDATE 必须整体原子：否则窗口期内新登录的 jti
 *  会被最后的 UPDATE 清空 currentJti 却没进黑名单，改密后旧会话复活 */
async function revokeAllForUser(userId) {
  const db = getDb();
  db.transaction(() => {
    const rows = db.prepare(
      "SELECT currentJti, tokenExpiresAt FROM login_devices WHERE userId = ? AND currentJti != ''"
    ).all(userId);
    const now = Date.now();
    const ins = db.prepare(
      'INSERT OR IGNORE INTO revoked_tokens (jti, userId, expiresAt, revokedAt) VALUES (?, ?, ?, ?)'
    );
    for (const r of rows) {
      // tokenExpiresAt 缺失（旧数据/注册路径）按最大会话期兜底，防被立即 prune 后 token 复活
      ins.run(r.currentJti, userId, r.tokenExpiresAt > 0 ? r.tokenExpiresAt : now + MAX_SESSION_MS, now);
    }
    db.prepare(
      "UPDATE login_devices SET currentJti = '' WHERE userId = ? AND currentJti != ''"
    ).run(userId);
  }).immediate();
}

/** 登录成功后记录/更新设备行 */
async function recordLogin({ userId, deviceId, deviceName, ip, jti, tokenExpiresAt }) {
  await pool.query(
    `INSERT INTO login_devices (userId, deviceId, deviceName, ip, currentJti, tokenExpiresAt, lastLoginAt)
     VALUES (?, ?, ?, ?, ?, ?, ?)
     ON CONFLICT(userId, deviceId) DO UPDATE SET
       deviceName = excluded.deviceName,
       ip = excluded.ip,
       currentJti = excluded.currentJti,
       tokenExpiresAt = excluded.tokenExpiresAt,
       lastLoginAt = excluded.lastLoginAt`,
    [userId, deviceId || '', deviceName || '', ip || '', jti || '', tokenExpiresAt || 0, Date.now()]
  );
}

/** 清理已自然过期的黑名单行（登录时顺带跑，防表膨胀） */
async function pruneExpired() {
  await pool.query('DELETE FROM revoked_tokens WHERE expiresAt < ?', [Date.now()]);
}

module.exports = {
  ensureTables,
  isJtiRevoked,
  revokeJti,
  revokeAllForUser,
  recordLogin,
  pruneExpired,
};
