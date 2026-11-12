/**
 * 注册/登录安全风控服务
 *
 * 在"服务端验证码 + 手机号/IP 限流"之上提供纵深防御（纯后端，不依赖 App 改动）：
 *  1. 号段情报：物联网卡拒发码；MVNO 虚拟号段允许注册但账号标记受限
 *  2. 拉黑机制：security_bans 表（IP 维度，带 TTL，重复命中续期累加）
 *  3. 行为检测：发码→注册间隔过短（脚本）、蜜罐字段命中、非 App 客户端特征
 *  4. 速度检测：同 IP 短时间多账号注册、全站小时注册量熔断
 *  5. 注册审计：registration_log 记录每次注册尝试（成功/受限/被拒）
 *  6. 登录防爆破：单账号 / 单 IP 失败次数锁定（DB 滑动窗口计数，跨进程共享、重启不清零）
 *
 * 阈值集中在 src/config/riskConfig.js，运维申诉流程见 backend/SECURITY.md。
 */
const { pool } = require('../database/pool');
const cfg = require('../config/riskConfig');

// single-flight：并发请求共享同一次建表 Promise，避免冷启动并发初始化竞态
let initPromise = null;

async function initTables() {
  await pool.query(`
    CREATE TABLE IF NOT EXISTS security_bans (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      ip VARCHAR(50) NOT NULL UNIQUE,
      reason VARCHAR(200) DEFAULT '',
      hits INTEGER NOT NULL DEFAULT 1,
      expiresAt INTEGER NOT NULL,
      createdAt INTEGER NOT NULL
    )
  `);
  await pool.query(`
    CREATE TABLE IF NOT EXISTS registration_log (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      phone VARCHAR(20) NOT NULL,
      ip VARCHAR(50) DEFAULT '',
      ua VARCHAR(200) DEFAULT '',
      flags VARCHAR(200) DEFAULT '',
      outcome VARCHAR(20) NOT NULL,
      createdAt INTEGER NOT NULL
    )
  `);
  await pool.query(
    'CREATE INDEX IF NOT EXISTS idx_reglog_ip ON registration_log(ip, createdAt)'
  );
  await pool.query(
    'CREATE INDEX IF NOT EXISTS idx_reglog_created ON registration_log(createdAt)'
  );

  // Phase 2：设备维度拉黑（expiresAt = NULL 表示永久，与 IP 的 TTL 语义不同，故独立建表）
  await pool.query(`
    CREATE TABLE IF NOT EXISTS device_bans (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      deviceId VARCHAR(64) NOT NULL UNIQUE,
      reason VARCHAR(200) DEFAULT '',
      hits INTEGER NOT NULL DEFAULT 1,
      expiresAt INTEGER,
      createdAt INTEGER NOT NULL
    )
  `);

  // Phase 2：为存量表补 deviceId 列（sql.js 无迁移框架；先查列是否存在，
  // 避免重复执行 ALTER 让 pool.query 打出误导性的 SQL 错误日志）
  // 注意：必须用 SELECT * FROM pragma_table_info(...) 形式，
  // 因为 pool.query 按 SQL 前缀分派，PRAGMA 会走 db.run 分支不返回行
  const [reglogCols] = await pool.query(
    "SELECT name FROM pragma_table_info('registration_log')"
  );
  if (!reglogCols.some((c) => c.name === 'deviceId')) {
    try {
      await pool.query(
        "ALTER TABLE registration_log ADD COLUMN deviceId VARCHAR(64) DEFAULT ''"
      );
    } catch {
      // 跨进程并发：另一 worker 已补列，duplicate column 可安全忽略
    }
  }
  await pool.query(
    'CREATE INDEX IF NOT EXISTS idx_reglog_device_created ON registration_log(deviceId, createdAt)'
  );

  // 登录防爆破：失败计数表（跨进程共享，替代旧内存 Map）
  await pool.query(`
    CREATE TABLE IF NOT EXISTS login_fails (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      key VARCHAR(120) NOT NULL,
      createdAt INTEGER NOT NULL
    )
  `);
  await pool.query(
    'CREATE INDEX IF NOT EXISTS idx_login_fails_key_time ON login_fails(key, createdAt)'
  );
}

function ensureTable() {
  if (!initPromise) {
    initPromise = initTables().catch((err) => {
      initPromise = null; // 失败后允许下次请求重试
      throw err;
    });
  }
  return initPromise;
}

// ── 号段情报 ────────────────────────────────────────────────

/**
 * 手机号分类：'normal' | 'virtual'（MVNO） | 'iot'（物联网卡）
 */
function classifyPhone(phone) {
  const p = String(phone || '');
  if (!/^1\d{10}$/.test(p)) return 'normal';
  const prefix = p.slice(0, 3);
  if (cfg.IOT_PREFIXES.includes(prefix)) return 'iot';
  if (cfg.VIRTUAL_PREFIXES.includes(prefix)) return 'virtual';
  return 'normal';
}

// ── 拉黑 ────────────────────────────────────────────────────

/**
 * IP 是否在有效拉黑期内（顺带清理过期行）
 */
async function checkBan(ip) {
  if (!ip) return false;
  await ensureTable();
  const now = Date.now();
  await pool.query('DELETE FROM security_bans WHERE expiresAt <= ?', [now]);
  const [rows] = await pool.query(
    'SELECT id FROM security_bans WHERE ip = ? AND expiresAt > ?',
    [ip, now]
  );
  return rows.length > 0;
}

/**
 * 拉黑 IP（重复命中则续期并累加 hits）
 */
async function addBan(ip, reason, ttlMs) {
  if (!ip) return;
  await ensureTable();
  const now = Date.now();
  await pool.query(
    `INSERT INTO security_bans (ip, reason, hits, expiresAt, createdAt)
     VALUES (?, ?, 1, ?, ?)
     ON CONFLICT(ip) DO UPDATE SET
       hits = security_bans.hits + 1,
       reason = excluded.reason,
       expiresAt = excluded.expiresAt`,
    [ip, String(reason || '').slice(0, 200), now + ttlMs, now]
  );
}

/**
 * 设备是否在拉黑名单（expiresAt = NULL 表示永久）
 */
async function checkDeviceBan(deviceId) {
  if (!deviceId) return false;
  await ensureTable();
  const now = Date.now();
  await pool.query(
    'DELETE FROM device_bans WHERE expiresAt IS NOT NULL AND expiresAt <= ?',
    [now]
  );
  const [rows] = await pool.query(
    'SELECT id FROM device_bans WHERE deviceId = ? AND (expiresAt IS NULL OR expiresAt > ?)',
    [deviceId, now]
  );
  return rows.length > 0;
}

/**
 * 拉黑设备（ttlMs 传 null 表示永久；重复命中累加 hits）
 */
async function addDeviceBan(deviceId, reason, ttlMs = null) {
  if (!deviceId) return;
  await ensureTable();
  const now = Date.now();
  const expiresAt = ttlMs === null ? null : now + ttlMs;
  await pool.query(
    `INSERT INTO device_bans (deviceId, reason, hits, expiresAt, createdAt)
     VALUES (?, ?, 1, ?, ?)
     ON CONFLICT(deviceId) DO UPDATE SET
       hits = device_bans.hits + 1,
       reason = excluded.reason,
       expiresAt = excluded.expiresAt`,
    [deviceId, String(reason || '').slice(0, 200), expiresAt, now]
  );
}

// ── 管理后台：封禁列表与解除 ────────────────────────────────

/**
 * 列出有效 IP 拉黑（顺带清理过期行）
 */
async function listBans() {
  await ensureTable();
  const now = Date.now();
  await pool.query('DELETE FROM security_bans WHERE expiresAt <= ?', [now]);
  const [rows] = await pool.query(
    'SELECT ip, reason, hits, expiresAt, createdAt FROM security_bans ORDER BY createdAt DESC'
  );
  return rows;
}

/**
 * 解除 IP 拉黑
 * @returns {Promise<boolean>} 是否有实际删除
 */
async function removeBan(ip) {
  if (!ip) return false;
  await ensureTable();
  const [result] = await pool.query('DELETE FROM security_bans WHERE ip = ?', [ip]);
  return result.affectedRows > 0;
}

/**
 * 列出有效设备拉黑（顺带清理过期行）
 */
async function listDeviceBans() {
  await ensureTable();
  const now = Date.now();
  await pool.query(
    'DELETE FROM device_bans WHERE expiresAt IS NOT NULL AND expiresAt <= ?',
    [now]
  );
  const [rows] = await pool.query(
    'SELECT deviceId, reason, hits, expiresAt, createdAt FROM device_bans ORDER BY createdAt DESC'
  );
  return rows;
}

/**
 * 解除设备拉黑
 * @returns {Promise<boolean>} 是否有实际删除
 */
async function removeDeviceBan(deviceId) {
  if (!deviceId) return false;
  await ensureTable();
  const [result] = await pool.query('DELETE FROM device_bans WHERE deviceId = ?', [deviceId]);
  return result.affectedRows > 0;
}

// ── 发码前置闸门 ────────────────────────────────────────────
/**
 * 验证码发送前的风险闸门：拉黑 IP / 拉黑设备 / 物联网号段直接拒绝。
 * 文案不透露具体命中维度，避免给脚本反馈。
 * @returns {{ok: boolean, message?: string}}
 */
async function checkSendCodeGate({ phone, ip, deviceId = '' }) {
  await ensureTable();
  if (await checkBan(ip)) {
    return { ok: false, message: '当前网络环境存在风险，暂时无法发送验证码' };
  }
  if (await checkDeviceBan(deviceId)) {
    return { ok: false, message: '当前设备存在风险，暂时无法发送验证码' };
  }
  if (classifyPhone(phone) === 'iot') {
    return { ok: false, message: '该号码段不支持注册，请使用普通手机号' };
  }
  return { ok: true };
}

// ── 注册风险评估 ────────────────────────────────────────────

/**
 * 注册请求综合风险评估。
 * @param {{phone:string, ip:string, ua:string, body:object, sentAt:?number, deviceId?:string}} params
 *   sentAt 为验证码发送时刻（毫秒时间戳），来自 verification_codes.createdAt
 *   deviceId 为空（旧版本 App 未上报）时，设备维度规则整体跳过，自动降级为 Phase 1 行为
 * @returns {Promise<{level:'ok'|'restricted'|'blocked', reasons:string[]}>}
 */
async function assessRegistration({ phone, ip, ua, body, sentAt, deviceId = '' }) {
  await ensureTable();
  const reasons = [];
  let blocked = false;
  let restricted = false;
  const now = Date.now();

  // 0. 设备已在拉黑名单（Phase 2，置于首位短路）
  if (await checkDeviceBan(deviceId)) {
    reasons.push('banned_device');
    blocked = true;
  }

  // 1. IP 已在拉黑名单
  if (await checkBan(ip)) {
    reasons.push('banned_ip');
    blocked = true;
  }

  // 2. 号段情报
  const cls = classifyPhone(phone);
  if (cls === 'iot') {
    reasons.push('iot');
    blocked = true;
  } else if (cls === 'virtual') {
    reasons.push('virtual');
    restricted = true;
  }

  // 3. 时序：发码→注册间隔低于真人物理下限 → 脚本
  if (sentAt && now - Number(sentAt) < cfg.BOT_MIN_SECONDS * 1000) {
    reasons.push('bot_timing');
    blocked = true;
  }

  // 4. 蜜罐：真实 App 从不发送的隐藏字段出现在请求体中
  if (cfg.HONEYPOT_FIELDS.some((f) => f in body)) {
    reasons.push('honeypot');
    blocked = true;
  }

  // 5. 客户端特征：UA 不含 App 标志 → 只记风险分，不单独拒绝
  //    （避免代理改写 UA 误伤真实用户；与 3/4 任一组合时已 blocked）
  if (!String(ua || '').toLowerCase().includes(cfg.EXPECTED_UA_KEYWORD)) {
    reasons.push('bad_ua');
  }

  // 6. 同设备 7 天成功注册账号数（Phase 2；deviceId 缺失时跳过，不误伤旧版本）
  if (!blocked && deviceId) {
    const [[devCount]] = await pool.query(
      `SELECT COUNT(DISTINCT phone) AS c FROM registration_log
       WHERE deviceId = ? AND outcome IN ('ok', 'restricted') AND createdAt > ?`,
      [deviceId, now - 7 * 24 * 3600 * 1000]
    );
    if (Number(devCount.c) >= cfg.DEVICE_MAX_ACCOUNTS_7D) {
      reasons.push('device_velocity');
      blocked = true;
    }
  }

  // 7. 同 IP 24h 成功注册账号数
  if (!blocked) {
    const [[ipCount]] = await pool.query(
      `SELECT COUNT(DISTINCT phone) AS c FROM registration_log
       WHERE ip = ? AND outcome IN ('ok', 'restricted') AND createdAt > ?`,
      [ip, now - 24 * 3600 * 1000]
    );
    if (Number(ipCount.c) >= cfg.IP_MAX_ACCOUNTS_24H) {
      reasons.push('ip_velocity');
      blocked = true;
    }
  }

  // 8. 全站小时注册量熔断（分布式批量攻击兜底）
  if (!blocked) {
    const [[total]] = await pool.query(
      `SELECT COUNT(*) AS c FROM registration_log WHERE createdAt > ?`,
      [now - 3600 * 1000]
    );
    if (Number(total.c) >= cfg.GLOBAL_HOURLY_MAX) {
      reasons.push('global_throttle');
      blocked = true;
      console.error(`⚠️ 注册全局熔断触发：近 1 小时注册 ${total.c} 次（阈值 ${cfg.GLOBAL_HOURLY_MAX}），ip=${ip} phone=${phone}`);
    }
  }

  const level = blocked ? 'blocked' : (restricted ? 'restricted' : 'ok');
  return { level, reasons };
}

/**
 * 注册审计日志（成功 / 受限 / 被拒 / 发码被拒 都记录）
 * deviceId 为空（旧版 App）时写空串，设备维度统计自动忽略这些行
 */
async function logRegistration({ phone, ip, ua, flags, outcome, deviceId = '' }) {
  await ensureTable();
  await pool.query(
    `INSERT INTO registration_log (phone, ip, ua, flags, outcome, createdAt, deviceId)
     VALUES (?, ?, ?, ?, ?, ?, ?)`,
    [
      String(phone || '').slice(0, 20),
      String(ip || '').slice(0, 50),
      String(ua || '').slice(0, 200),
      String(flags || '').slice(0, 200),
      outcome,
      Date.now(),
      String(deviceId || '').slice(0, 64),
    ]
  );
}

// ── 登录防爆破（DB 滑动窗口计数）────────────────────────────
//
// 每次失败 INSERT 一行 login_fails，锁定期 = 窗口内行数超限。
// 相比旧内存 Map：跨 cluster worker 共享计数（否则 4 进程各算各的，
// 阈值实际放大 4 倍）、重启不清零（否则重启即解锁，可被利用绕过锁定）。
// 附带收益：从"固定窗口"升级为真正的"滑动窗口"。

async function countFails(key, windowMs, now) {
  const [rows] = await pool.query(
    'SELECT COUNT(*) AS c, MIN(createdAt) AS oldest FROM login_fails WHERE key = ? AND createdAt > ?',
    [key, now - windowMs]
  );
  return { count: rows[0]?.c || 0, oldest: rows[0]?.oldest || 0 };
}

/**
 * 登录前检查是否处于锁定（单账号窗口内失败超限，或单 IP 窗口内失败超限）
 * @returns {Promise<{locked: boolean, waitMs: number}>}
 */
async function checkLoginLock(phone, ip) {
  await ensureTable();
  const now = Date.now();
  let locked = false;
  let waitMs = 0;

  const acc = await countFails(`acc:${phone}`, cfg.LOGIN_FAIL_WINDOW_MS, now);
  if (acc.count >= cfg.LOGIN_FAIL_MAX) {
    locked = true;
    // 等到窗口内最早一次失败滑出窗口，锁定自然解除
    waitMs = Math.max(waitMs, cfg.LOGIN_FAIL_WINDOW_MS - (now - acc.oldest));
  }

  if (ip) {
    const rec = await countFails(`ip:${ip}`, cfg.LOGIN_FAIL_IP_WINDOW_MS, now);
    if (rec.count >= cfg.LOGIN_FAIL_IP_MAX) {
      locked = true;
      waitMs = Math.max(waitMs, cfg.LOGIN_FAIL_IP_WINDOW_MS - (now - rec.oldest));
    }
  }

  return { locked, waitMs: Math.max(waitMs, 0) };
}

// 机会式清理：每个进程最多每 5 分钟扫一次过期行（多 worker 重复清理无害）
let lastSweep = 0;

/**
 * 记录一次登录失败（账号 + IP 两个维度）
 */
async function recordLoginFailure(phone, ip) {
  const now = Date.now();
  await pool.query('INSERT INTO login_fails (key, createdAt) VALUES (?, ?)', [
    `acc:${phone}`,
    now,
  ]);
  if (ip) {
    await pool.query('INSERT INTO login_fails (key, createdAt) VALUES (?, ?)', [
      `ip:${ip}`,
      now,
    ]);
  }
  if (now - lastSweep > 5 * 60 * 1000) {
    lastSweep = now;
    await pool.query(
      'DELETE FROM login_fails WHERE createdAt <= ?',
      [now - Math.max(cfg.LOGIN_FAIL_WINDOW_MS, cfg.LOGIN_FAIL_IP_WINDOW_MS)]
    );
  }
}

/**
 * 登录成功后清除该账号失败计数（IP 计数保留，防止分布式撞库换号）
 */
async function clearLoginFailure(phone) {
  await pool.query('DELETE FROM login_fails WHERE key = ?', [`acc:${phone}`]);
}

module.exports = {
  classifyPhone,
  checkBan,
  addBan,
  listBans,
  removeBan,
  checkDeviceBan,
  addDeviceBan,
  listDeviceBans,
  removeDeviceBan,
  checkSendCodeGate,
  assessRegistration,
  logRegistration,
  checkLoginLock,
  recordLoginFailure,
  clearLoginFailure,
};
