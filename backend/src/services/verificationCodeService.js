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
const { pool } = require('../database/pool');
const { sendSms } = require('../sms');
const { checkSendCodeGate, logRegistration } = require('./securityService');

const CODE_TTL_MS = 5 * 60 * 1000;        // 有效期 5 分钟
const RESEND_INTERVAL_MS = 60 * 1000;     // 重发间隔 60 秒
const MAX_PER_HOUR_PHONE = 5;             // 单手机号每小时上限
const MAX_PER_DAY_PHONE = 10;             // 单手机号每天上限
const MAX_PER_HOUR_IP = 30;               // 单 IP 每小时上限
const MAX_VERIFY_ATTEMPTS = 5;            // 单条验证码最大尝试次数
const PURPOSES = ['register', 'forgot_password'];

let tableReady = false;

async function ensureTable() {
  if (tableReady) return;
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
    await pool.query(
      "ALTER TABLE verification_codes ADD COLUMN deviceId VARCHAR(64) DEFAULT ''"
    );
  }
  tableReady = true;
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

  // 限流 1：60 秒重发间隔
  const [recent] = await pool.query(
    'SELECT createdAt FROM verification_codes WHERE phone = ? AND purpose = ? ORDER BY id DESC LIMIT 1',
    [phone, purpose]
  );
  if (recent.length > 0 && now - recent[0].createdAt < RESEND_INTERVAL_MS) {
    const wait = Math.ceil((RESEND_INTERVAL_MS - (now - recent[0].createdAt)) / 1000);
    return { ok: false, message: `发送过于频繁，请 ${wait} 秒后重试` };
  }

  // 限流 2：单手机号每小时上限
  const [[hourCount]] = await pool.query(
    'SELECT COUNT(*) AS c FROM verification_codes WHERE phone = ? AND createdAt > ?',
    [phone, now - 3600 * 1000]
  );
  if (Number(hourCount.c) >= MAX_PER_HOUR_PHONE) {
    return { ok: false, message: '该手机号本小时验证码次数已达上限' };
  }

  // 限流 3：单手机号每天上限
  const [[dayCount]] = await pool.query(
    'SELECT COUNT(*) AS c FROM verification_codes WHERE phone = ? AND createdAt > ?',
    [phone, now - 24 * 3600 * 1000]
  );
  if (Number(dayCount.c) >= MAX_PER_DAY_PHONE) {
    return { ok: false, message: '该手机号今日验证码次数已达上限' };
  }

  // 限流 4：单 IP 每小时上限
  if (ip) {
    const [[ipCount]] = await pool.query(
      'SELECT COUNT(*) AS c FROM verification_codes WHERE ip = ? AND createdAt > ?',
      [ip, now - 3600 * 1000]
    );
    if (Number(ipCount.c) >= MAX_PER_HOUR_IP) {
      return { ok: false, message: '请求过于频繁，请稍后重试' };
    }
  }

  const code = generateCode();
  const insertResult = await pool.query(
    'INSERT INTO verification_codes (phone, purpose, code, attempts, consumed, ip, deviceId, expiresAt, createdAt) VALUES (?, ?, ?, 0, 0, ?, ?, ?, ?)',
    [phone, purpose, code, ip, String(deviceId || '').slice(0, 64), now + CODE_TTL_MS, now]
  );

  // 通过短信网关投递（provider 由 SMS_PROVIDER 配置决定）
  const sent = await sendSms(phone, code, purpose);
  if (!sent.ok) {
    // 发送失败：删除刚写入的记录，避免用户白等 60 秒重发间隔
    const newId = insertResult && insertResult.insertId;
    if (newId) {
      await pool.query('DELETE FROM verification_codes WHERE id = ?', [newId]);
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

  if (Number(record.attempts) >= MAX_VERIFY_ATTEMPTS) {
    await pool.query('UPDATE verification_codes SET consumed = 1 WHERE id = ?', [record.id]);
    return { ok: false, message: '验证码错误次数过多，请重新获取', meta };
  }

  if (record.code !== String(code)) {
    await pool.query('UPDATE verification_codes SET attempts = attempts + 1 WHERE id = ?', [record.id]);
    const remain = MAX_VERIFY_ATTEMPTS - Number(record.attempts) - 1;
    return { ok: false, message: `验证码错误，还可尝试 ${remain} 次`, meta };
  }

  await pool.query('UPDATE verification_codes SET consumed = 1 WHERE id = ?', [record.id]);
  return { ok: true, message: '验证成功', meta };
}

module.exports = { sendCode, verifyAndConsume };
