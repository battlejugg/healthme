/**
 * 手机验证码服务（服务端权威）
 *
 * 规则：
 * - 验证码由服务端生成并存储，与手机号一一对应，5 分钟过期，一次性消费
 * - 每手机号+用途最多 5 次错误尝试，超限作废
 * - 防刷限流：
 *   1. 同一手机号+用途 60 秒内只能发送一次
 *   2. 同一手机号 1 小时内最多 5 条
 *   3. 同一手机号 24 小时内最多 10 条
 *   4. 同一 IP 1 小时内最多 30 条
 * - 短信投递通过可插拔 provider（src/sms），由 .env 的 SMS_PROVIDER 选择：
 *   devConsole（开发模式，验证码只写日志）/ aliyun / tencent
 */
const crypto = require('crypto');
const { pool, getDb } = require('../database/pool');
const { sendSms } = require('../sms');
const { checkSendCodeGate, logRegistration } = require('./securityService');

const CODE_TTL_MS = 5 * 60 * 1000;        // 有效期 5 分钟
const RESEND_INTERVAL_MS = 60 * 1000;     // 重发间隔 60 秒
const MAX_PER_HOUR_PHONE = 5;             // 单手机号每小时上限
const MAX_PER_DAY_PHONE = 10;             // 单手机号每天上限
const MAX_PER_HOUR_IP = 30;               // 单 IP 每小时上限
const MAX_VERIFY_ATTEMPTS = 5;            // 单条验证码最大尝试次数
const PURPOSES = ['register', 'forgot_password'];

// single-flight：并发请求共享同一次建表 Promise，避免冷启动并发初始化竞态
let initPromise = null;

async function initTables() {
  await pool.query(`
    CREATE TABLE IF NOT EXISTS verification_codes (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      phone VARCHAR(20) NOT NULL,
      purpose VARCHAR(20) NOT NULL,
      code VARCHAR(6) NOT NULL,
      attempts INTEGER NOT NULL DEFAULT 0,
      consumed INTEGER NOT NULL DEFAULT 0,
      ip VARCHAR(50) DEFAULT '',
      expiresAt INTEGER NOT NULL,
      createdAt INTEGER NOT NULL
    )
  `);
  await pool.query(
    'CREATE INDEX IF NOT EXISTS idx_vc_phone_purpose ON verification_codes(phone, purpose)'
  );

  // Phase 2：补 deviceId 列（先查列是否存在再 ALTER，避免重复执行报错日志）
  // 注意：必须用 SELECT * FROM pragma_table_info(...) 形式，
  // 因为 pool.query 按 SQL 前缀分派，PRAGMA 会走 db.run 分支不返回行
  const [cols] = await pool.query(
    "SELECT name FROM pragma_table_info('verification_codes')"
  );
  if (!cols.some((c) => c.name === 'deviceId')) {
    try {
      await pool.query(
        "ALTER TABLE verification_codes ADD COLUMN deviceId VARCHAR(64) DEFAULT ''"
      );
    } catch {
      // 跨进程并发：另一 worker 已补列，duplicate column 可安全忽略
    }
  }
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

function generateCode() {
  return String(crypto.randomInt(100000, 1000000));
}

function isValidPhone(phone) {
  return /^1[3-9]\d{9}$/.test(phone);
}

/**
 * 发送验证码（含全部限流规则）
 * @param {string} deviceId Phase 2 设备指纹（旧版 App 不带则为空串）
 * @returns {{ok: boolean, message: string}}
 */
async function sendCode(phone, purpose, ip = '', deviceId = '') {
  await ensureTable();

  if (!isValidPhone(phone)) {
    return { ok: false, message: '请输入有效的手机号' };
  }
  if (!PURPOSES.includes(purpose)) {
    return { ok: false, message: '无效的验证码用途' };
  }

  const now = Date.now();

  // 清理过期记录
  await pool.query(
    'DELETE FROM verification_codes WHERE expiresAt < ?',
    [now - CODE_TTL_MS] // 多保留一个周期便于排查
  );

  // 风控闸门：拉黑 IP / 拉黑设备 / 物联网号段直接拒绝（并记审计日志）
  const gate = await checkSendCodeGate({ phone, ip, deviceId });
  if (!gate.ok) {
    await logRegistration({ phone, ip, ua: '', flags: 'send_code_gate', outcome: 'rejected_code', deviceId });
    return gate;
  }

  // 手机号/用途前置校验：注册要求未注册，找回密码要求已注册
  const [existing] = await pool.query('SELECT id FROM users WHERE phone = ?', [phone]);
  if (purpose === 'register' && existing.length > 0) {
    return { ok: false, message: '该手机号已注册' };
  }
  if (purpose === 'forgot_password' && existing.length === 0) {
    return { ok: false, message: '该手机号未注册' };
  }

  // 限流检查与写码在同一事务（BEGIN IMMEDIATE）内完成，
  // 防多请求并发穿过"先查后插"造成限流绕过（短信轰炸）
  const db = getDb();
  const issued = db.transaction(() => {
    // 限流 1：60 秒重发间隔
    const recent = db.prepare(
      'SELECT createdAt FROM verification_codes WHERE phone = ? AND purpose = ? ORDER BY id DESC LIMIT 1'
    ).get(phone, purpose);
    if (recent && now - Number(recent.createdAt) < RESEND_INTERVAL_MS) {
      const wait = Math.ceil((RESEND_INTERVAL_MS - (now - Number(recent.createdAt))) / 1000);
      return { ok: false, message: `发送过于频繁，请 ${wait} 秒后重试` };
    }

    // 限流 2：单手机号每小时上限
    const hourCount = db.prepare(
      'SELECT COUNT(*) AS c FROM verification_codes WHERE phone = ? AND createdAt > ?'
    ).get(phone, now - 3600 * 1000);
    if (Number(hourCount.c) >= MAX_PER_HOUR_PHONE) {
      return { ok: false, message: '该手机号本小时验证码次数已达上限' };
    }

    // 限流 3：单手机号每天上限
    const dayCount = db.prepare(
      'SELECT COUNT(*) AS c FROM verification_codes WHERE phone = ? AND createdAt > ?'
    ).get(phone, now - 24 * 3600 * 1000);
    if (Number(dayCount.c) >= MAX_PER_DAY_PHONE) {
      return { ok: false, message: '该手机号今日验证码次数已达上限' };
    }

    // 限流 4：单 IP 每小时上限
    if (ip) {
      const ipCount = db.prepare(
        'SELECT COUNT(*) AS c FROM verification_codes WHERE ip = ? AND createdAt > ?'
      ).get(ip, now - 3600 * 1000);
      if (Number(ipCount.c) >= MAX_PER_HOUR_IP) {
        return { ok: false, message: '请求过于频繁，请稍后重试' };
      }
    }

    const code = generateCode();
    const info = db.prepare(
      'INSERT INTO verification_codes (phone, purpose, code, attempts, consumed, ip, deviceId, expiresAt, createdAt) VALUES (?, ?, ?, 0, 0, ?, ?, ?, ?)'
    ).run(phone, purpose, code, ip, String(deviceId || '').slice(0, 64), now + CODE_TTL_MS, now);
    return { ok: true, code, id: Number(info.lastInsertRowid) };
  }).immediate();

  if (!issued.ok) {
    return issued;
  }

  // 通过短信网关投递（provider 由 SMS_PROVIDER 配置决定）
  const sent = await sendSms(phone, issued.code, purpose);
  if (!sent.ok) {
    // 发送失败：删除刚写入的记录，避免用户白等 60 秒重发间隔
    if (issued.id) {
      await pool.query('DELETE FROM verification_codes WHERE id = ?', [issued.id]);
    }
    return { ok: false, message: sent.message || '短信发送失败，请稍后重试' };
  }

  return { ok: true, message: '验证码已发送' };
}

/**
 * 校验并消费验证码（一次性）
 * @returns {Promise<{ok: boolean, message: string, meta: {sentAt:number, ip:string, deviceId:string}|null}>}
 *   meta 携带发码时刻、发码 IP 与设备指纹，供注册风控做时序与设备维度检测
 */
async function verifyAndConsume(phone, purpose, code) {
  await ensureTable();

  if (!isValidPhone(phone) || !PURPOSES.includes(purpose) || !/^\d{6}$/.test(String(code || ''))) {
    return { ok: false, message: '验证码格式不正确', meta: null };
  }

  const now = Date.now();
  const [rows] = await pool.query(
    'SELECT id, code, attempts, expiresAt, createdAt, ip, deviceId FROM verification_codes WHERE phone = ? AND purpose = ? AND consumed = 0 ORDER BY id DESC LIMIT 1',
    [phone, purpose]
  );

  if (rows.length === 0) {
    return { ok: false, message: '请先获取验证码', meta: null };
  }

  const record = rows[0];
  const meta = { sentAt: Number(record.createdAt), ip: record.ip || '', deviceId: record.deviceId || '' };

  if (now > Number(record.expiresAt)) {
    await pool.query('UPDATE verification_codes SET consumed = 1 WHERE id = ?', [record.id]);
    return { ok: false, message: '验证码已过期，请重新获取', meta };
  }

  // 计数与消费必须是单条原子 UPDATE（better-sqlite3 同步语句即 SQLite 写锁内完成）：
  // 若"先读 attempts/code 再回写"，cluster 多 worker 并发可各自读到旧值，
  // 绕过 5 次上限爆破 6 位码，或让正确码被两个并发请求双双消费（重放改密）
  if (record.code !== String(code)) {
    const info = getDb()
      .prepare('UPDATE verification_codes SET attempts = attempts + 1 WHERE id = ? AND consumed = 0 AND attempts < ?')
      .run(record.id, MAX_VERIFY_ATTEMPTS);
    if (info.changes === 0) {
      return { ok: false, message: '验证码错误次数过多，请重新获取', meta };
    }
    const cur = getDb().prepare('SELECT attempts FROM verification_codes WHERE id = ?').get(record.id);
    const remain = Math.max(0, MAX_VERIFY_ATTEMPTS - Number(cur ? cur.attempts : MAX_VERIFY_ATTEMPTS));
    return { ok: false, message: `验证码错误，还可尝试 ${remain} 次`, meta };
  }

  const consumed = getDb()
    .prepare('UPDATE verification_codes SET consumed = 1 WHERE id = ? AND consumed = 0 AND attempts < ?')
    .run(record.id, MAX_VERIFY_ATTEMPTS);
  if (consumed.changes === 0) {
    return { ok: false, message: '验证码已失效，请重新获取', meta };
  }
  return { ok: true, message: '验证成功', meta };
}

module.exports = { sendCode, verifyAndConsume };
