/**
 * 图形人机验证码服务（Phase 2）
 *
 * 目的：把"脚本直连 /send-code 自动发码"的成本从"写个脚本"抬到"接打码平台"。
 *
 * 规则：
 * - 图形码由服务端生成（答案只存库，绝不下发），5 分钟过期，最多 5 次尝试，一次性消费
 * - 生成时绑定 ip + deviceId，校验时三者必须一致：
 *   防止"打码平台在 A IP 批量解题、B IP 复用答案"
 * - 单 IP 每小时创建数量限流
 * - 图像由 captchaImage.js 纯 JS 渲染为 base64 PNG（零依赖，App 端解码路径最短）
 */
const crypto = require('crypto');
const { pool, getDb } = require('../database/pool');
const cfg = require('../config/riskConfig');
const { render, randomText } = require('./captchaImage');

// single-flight：并发请求共享同一次建表 Promise，
// 避免"先查后改"竞态导致 duplicate column / 重复初始化报错
let initPromise = null;

async function initTable() {
  await pool.query(`
    CREATE TABLE IF NOT EXISTS captchas (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      captchaId VARCHAR(36) NOT NULL UNIQUE,
      code VARCHAR(8) NOT NULL,
      attempts INTEGER NOT NULL DEFAULT 0,
      consumed INTEGER NOT NULL DEFAULT 0,
      ip VARCHAR(50) DEFAULT '',
      deviceId VARCHAR(64) DEFAULT '',
      expiresAt INTEGER NOT NULL,
      createdAt INTEGER NOT NULL
    )
  `);
  await pool.query(
    'CREATE INDEX IF NOT EXISTS idx_captcha_ip ON captchas(ip, createdAt)'
  );
}

function ensureTable() {
  if (!initPromise) {
    initPromise = initTable().catch((err) => {
      initPromise = null; // 失败后允许下次请求重试
      throw err;
    });
  }
  return initPromise;
}

/**
 * 是否需要图形验证码（能力协商 + 三态开关，见 riskConfig.CAPTCHA_ENFORCE）
 * @param {string} capsHeader X-Client-Caps 头的值
 */
function captchaRequiredFor(capsHeader) {
  const mode = cfg.CAPTCHA_ENFORCE;
  if (mode === 'off') return false;
  if (mode === 'all') return true;
  return String(capsHeader || '')
    .split(',')
    .map((s) => s.trim().toLowerCase())
    .includes('captcha');
}

/**
 * 创建图形验证码
 * @returns {Promise<{ok: boolean, message?: string, captchaId?: string, pngBase64?: string}>}
 */
async function createCaptcha({ ip = '', deviceId = '' }) {
  await ensureTable();

  const now = Date.now();
  // 清理过期与已消费记录
  await pool.query('DELETE FROM captchas WHERE expiresAt < ? OR consumed = 1', [now]);

  // 单 IP 创建限流（挡住"批量预生成图形码再慢慢打码"）
  if (ip) {
    const [[count]] = await pool.query(
      'SELECT COUNT(*) AS c FROM captchas WHERE ip = ? AND createdAt > ?',
      [ip, now - 3600 * 1000]
    );
    if (Number(count.c) >= cfg.CAPTCHA_MAX_PER_IP_HOUR) {
      return { ok: false, message: '获取验证码过于频繁，请稍后重试' };
    }
  }

  const text = randomText(cfg.CAPTCHA_LENGTH);
  const captchaId = crypto.randomUUID();
  const image = render(text);

  await pool.query(
    `INSERT INTO captchas (captchaId, code, attempts, consumed, ip, deviceId, expiresAt, createdAt)
     VALUES (?, ?, 0, 0, ?, ?, ?, ?)`,
    [captchaId, text, ip, deviceId, now + cfg.CAPTCHA_TTL_MS, now]
  );

  return { ok: true, captchaId, pngBase64: `data:${image.mime};base64,${image.base64}` };
}

/**
 * 校验并消费图形验证码（一次性）
 * 来源 ip / deviceId 必须与创建时一致，否则视为答案被跨环境复用
 * @returns {Promise<{ok: boolean, message: string}>}
 */
async function verifyAndConsumeCaptcha({ captchaId, code, ip = '', deviceId = '' }) {
  await ensureTable();

  const id = String(captchaId || '').trim();
  const input = String(code || '').trim();
  if (!id || !input) {
    return { ok: false, message: '请先完成图形验证码' };
  }
  if (input.length > 8) {
    return { ok: false, message: '图形验证码错误' };
  }

  const now = Date.now();
  const [rows] = await pool.query(
    `SELECT id, code, attempts, expiresAt, ip, deviceId
     FROM captchas WHERE captchaId = ? AND consumed = 0 ORDER BY id DESC LIMIT 1`,
    [id]
  );

  if (rows.length === 0) {
    return { ok: false, message: '图形验证码已失效，请刷新后重试' };
  }

  const record = rows[0];

  if (now > Number(record.expiresAt)) {
    await pool.query('UPDATE captchas SET consumed = 1 WHERE id = ? AND consumed = 0', [record.id]);
    return { ok: false, message: '图形验证码已过期，请刷新后重试' };
  }

  if (Number(record.attempts) >= cfg.CAPTCHA_MAX_ATTEMPTS) {
    await pool.query('UPDATE captchas SET consumed = 1 WHERE id = ? AND consumed = 0', [record.id]);
    return { ok: false, message: '图形验证码错误次数过多，请刷新后重试' };
  }

  // 计数与消费必须是单条原子 UPDATE（better-sqlite3 同步语句即 SQLite 写锁内完成）：
  // 若"先读 attempts/code 再回写"，并发可各自读到旧值，
  // 绕过尝试次数上限爆破，或让正确码被两个并发请求双双消费
  const bumpAttempts = () =>
    getDb()
      .prepare('UPDATE captchas SET attempts = attempts + 1 WHERE id = ? AND consumed = 0 AND attempts < ?')
      .run(record.id, cfg.CAPTCHA_MAX_ATTEMPTS);

  // 绑定校验：仅当创建时记录了来源且当前也带上了来源时才比对，
  // 避免旧版本客户端（不带 deviceId header）因空值不等被误拒
  if (record.ip && ip && record.ip !== ip) {
    bumpAttempts();
    return { ok: false, message: '图形验证码已失效，请刷新后重试' };
  }
  if (record.deviceId && deviceId && record.deviceId !== deviceId) {
    bumpAttempts();
    return { ok: false, message: '图形验证码已失效，请刷新后重试' };
  }

  if (String(record.code).toLowerCase() !== input.toLowerCase()) {
    const info = bumpAttempts();
    if (info.changes === 0) {
      return { ok: false, message: '图形验证码错误次数过多，请刷新后重试' };
    }
    const cur = getDb().prepare('SELECT attempts FROM captchas WHERE id = ?').get(record.id);
    const remain = Math.max(0, cfg.CAPTCHA_MAX_ATTEMPTS - Number(cur ? cur.attempts : cfg.CAPTCHA_MAX_ATTEMPTS));
    return { ok: false, message: `图形验证码错误，还可尝试 ${remain} 次` };
  }

  const consumed = getDb()
    .prepare('UPDATE captchas SET consumed = 1 WHERE id = ? AND consumed = 0 AND attempts < ?')
    .run(record.id, cfg.CAPTCHA_MAX_ATTEMPTS);
  if (consumed.changes === 0) {
    return { ok: false, message: '图形验证码已失效，请刷新后重试' };
  }
  return { ok: true, message: '验证成功' };
}

module.exports = { createCaptcha, verifyAndConsumeCaptcha, captchaRequiredFor };
