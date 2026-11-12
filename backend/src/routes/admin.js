const express = require('express');
const { body, query, param, validationResult } = require('express-validator');
const { pool, getDb } = require('../database/pool');
const { authenticateToken, requireAdmin } = require('../middleware/auth');
const cfg = require('../config/pointsConfig');
const { ensureTables, computePointsSync, computePointsBatchSync, computePoints } = require('../services/pointsService');
const messageService = require('../services/messageService');
const {
  listBans,
  addBan,
  removeBan,
  listDeviceBans,
  addDeviceBan,
  removeDeviceBan,
} = require('../services/securityService');

const router = express.Router();

// 管理后台所有接口：需登录 + 需管理员
router.use(authenticateToken, requireAdmin);
router.use(async (req, res, next) => {
  try {
    await ensureTables();
    await messageService.ensureTables();
    next();
  } catch (e) { next(e); }
});

function firstError(req, res) {
  const errors = validationResult(req);
  if (!errors.isEmpty()) {
    res.status(400).json({ success: false, message: errors.array()[0].msg });
    return true;
  }
  return false;
}

function ok(res, data, message) {
  res.json({ success: true, message: message || undefined, data });
}

// ── 用户管理 ────────────────────────────────────────────────
router.get('/users', [
  query('keyword').optional().trim(),
  query('page').optional().isInt({ min: 1 }),
  query('pageSize').optional().isInt({ min: 1, max: 100 }),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const page = parseInt(req.query.page || '1', 10);
    const pageSize = parseInt(req.query.pageSize || '20', 10);
    const keyword = req.query.keyword || '';
    let where = '';
    const params = [];
    if (keyword) {
      where = 'WHERE u.phone LIKE ? OR u.nickname LIKE ?';
      params.push(`%${keyword}%`, `%${keyword}%`);
    }
    const [[{ total }]] = await pool.query(
      `SELECT COUNT(*) AS total FROM users u ${where}`,
      params
    );
    const [rows] = await pool.query(
      `SELECT u.id, u.phone, u.nickname, u.avatarUrl, u.isRestricted, u.isPaidUser,
              u.isAdmin, u.createdAt, u.lastLoginAt
       FROM users u ${where}
       ORDER BY u.id DESC LIMIT ? OFFSET ?`,
      [...params, pageSize, (page - 1) * pageSize]
    );
    // 批量聚合计算积分（4 条查询），消除逐行 computePointsSync 的 N+1
    const db = getDb();
    const balances = computePointsBatchSync(db, rows.map((r) => r.id));
    const list = rows.map((r) => ({ ...r, balance: (balances.get(r.id) || { balance: 0 }).balance }));
    ok(res, { list, total: Number(total), page, pageSize });
  } catch (error) {
    console.error('管理员获取用户列表失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

router.patch('/users/:id', [
  param('id').isInt({ min: 1 }).withMessage('无效的用户'),
  body('isRestricted').optional().isIn([0, 1]).withMessage('isRestricted 需为 0/1'),
  body('isPaidUser').optional().isIn([0, 1]).withMessage('isPaidUser 需为 0/1'),
  body('isAdmin').optional().isIn([0, 1]).withMessage('isAdmin 需为 0/1'),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const id = parseInt(req.params.id, 10);
    const [users] = await pool.query('SELECT id, isAdmin FROM users WHERE id = ?', [id]);
    if (users.length === 0) {
      return res.status(404).json({ success: false, message: '用户不存在' });
    }
    const fields = {};
    for (const k of ['isRestricted', 'isPaidUser', 'isAdmin']) {
      if (req.body[k] !== undefined) fields[k] = Number(req.body[k]);
    }
    if (Object.keys(fields).length === 0) {
      return res.status(400).json({ success: false, message: '没有需要更新的字段' });
    }
    // 防锁死：不允许把自己（当前管理员）的 isAdmin 置 0
    if (id === req.user.userId && fields.isAdmin === 0) {
      return res.status(400).json({ success: false, message: '不能取消自己的管理员权限' });
    }
    const sets = Object.keys(fields).map((k) => `${k} = ?`).join(', ');
    await pool.query(`UPDATE users SET ${sets}, updatedAt = datetime('now') WHERE id = ?`, [
      ...Object.values(fields),
      id,
    ]);
    const [rows] = await pool.query(
      'SELECT id, phone, nickname, isRestricted, isPaidUser, isAdmin FROM users WHERE id = ?',
      [id]
    );
    ok(res, rows[0], '用户已更新');
  } catch (error) {
    console.error('管理员更新用户失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ── 交费记录总览 ────────────────────────────────────────────
router.get('/payments', [
  query('userId').optional().isInt({ min: 1 }),
  query('from').optional().matches(/^\d{4}-\d{2}-\d{2}$/).withMessage('from 格式为 YYYY-MM-DD'),
  query('to').optional().matches(/^\d{4}-\d{2}-\d{2}$/).withMessage('to 格式为 YYYY-MM-DD'),
  query('page').optional().isInt({ min: 1 }),
  query('pageSize').optional().isInt({ min: 1, max: 100 }),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const page = parseInt(req.query.page || '1', 10);
    const pageSize = parseInt(req.query.pageSize || '20', 10);
    const where = [];
    const params = [];
    if (req.query.userId) { where.push('p.userId = ?'); params.push(parseInt(req.query.userId, 10)); }
    if (req.query.from) { where.push('p.paidAt >= ?'); params.push(req.query.from); }
    if (req.query.to) { where.push('p.paidAt <= ?'); params.push(req.query.to); }
    const whereSql = where.length ? `WHERE ${where.join(' AND ')}` : '';
    const [[{ total }]] = await pool.query(
      `SELECT COUNT(*) AS total FROM payment_records p ${whereSql}`,
      params
    );
    const [rows] = await pool.query(
      `SELECT p.id, p.userId, u.nickname, p.amount, p.paidAt, p.note, p.status, p.createdAt,
              rb.nickname AS recordedByNickname
       FROM payment_records p
       JOIN users u ON u.id = p.userId
       LEFT JOIN users rb ON rb.id = p.recordedBy
       ${whereSql}
       ORDER BY p.id DESC LIMIT ? OFFSET ?`,
      [...params, pageSize, (page - 1) * pageSize]
    );
    ok(res, { list: rows, total: Number(total), page, pageSize });
  } catch (error) {
    console.error('管理员获取交费总览失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ── 封禁管理：IP ────────────────────────────────────────────
router.get('/bans/ip', async (req, res) => {
  try {
    ok(res, await listBans());
  } catch (error) {
    console.error('获取 IP 封禁列表失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

router.post('/bans/ip', [
  body('ip').trim().notEmpty().withMessage('ip 不能为空'),
  body('reason').optional({ values: 'falsy' }).trim().isLength({ max: 200 }),
  body('ttlHours').optional().isFloat({ gt: 0, max: 24 * 365 }).withMessage('ttlHours 需在 0~8760 之间'),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const ttlHours = Number(req.body.ttlHours || 24);
    await addBan(req.body.ip, req.body.reason || 'manual', ttlHours * 3600 * 1000);
    ok(res, null, 'IP 已拉黑');
  } catch (error) {
    console.error('拉黑 IP 失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

router.delete('/bans/ip/:ip', async (req, res) => {
  try {
    const removed = await removeBan(req.params.ip);
    if (!removed) return res.status(404).json({ success: false, message: '封禁不存在' });
    ok(res, null, '已解除 IP 封禁');
  } catch (error) {
    console.error('解除 IP 封禁失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ── 封禁管理：设备 ──────────────────────────────────────────
router.get('/bans/device', async (req, res) => {
  try {
    ok(res, await listDeviceBans());
  } catch (error) {
    console.error('获取设备封禁列表失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

router.post('/bans/device', [
  body('deviceId').trim().isHexadecimal({ length: { min: 16, max: 64 } }).withMessage('无效的设备指纹'),
  body('reason').optional({ values: 'falsy' }).trim().isLength({ max: 200 }),
  body('permanent').optional().isBoolean().withMessage('permanent 需为布尔'),
  body('ttlHours').optional().isFloat({ gt: 0, max: 24 * 365 }),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const permanent = req.body.permanent === true || req.body.permanent === 'true';
    const ttlHours = Number(req.body.ttlHours || 24);
    await addDeviceBan(req.body.deviceId, req.body.reason || 'manual', permanent ? null : ttlHours * 3600 * 1000);
    ok(res, null, '设备已拉黑');
  } catch (error) {
    console.error('拉黑设备失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

router.delete('/bans/device/:deviceId', async (req, res) => {
  try {
    const removed = await removeDeviceBan(req.params.deviceId);
    if (!removed) return res.status(404).json({ success: false, message: '封禁不存在' });
    ok(res, null, '已解除设备封禁');
  } catch (error) {
    console.error('解除设备封禁失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ── 积分发放/回收 ───────────────────────────────────────────
router.post('/points/adjust', [
  body('userId').isInt({ min: 1 }).withMessage('无效的用户'),
  body('delta').isInt({ min: -1000000, max: 1000000 }).custom((v) => Number(v) !== 0).withMessage('delta 需为非零整数'),
  body('reason').optional({ values: 'falsy' }).trim().isLength({ max: 200 }).withMessage('原因过长'),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const userId = parseInt(req.body.userId, 10);
    const delta = parseInt(req.body.delta, 10);
    const reason = String(req.body.reason || '');
    const operatorId = req.user.userId;

    const db = getDb();
    // BEGIN IMMEDIATE：防多 worker 下"读余额→插调整"竞态导致超上限发放/超额回收
    const adjustTx = db.transaction(() => {
      const target = db.prepare('SELECT id FROM users WHERE id = ?').get(userId);
      if (!target) return { ok: false, message: '用户不存在' };
      const p = computePointsSync(db, userId);
      if (delta > 0 && p.balance + delta > cfg.POINTS_CAP) {
        return { ok: false, message: `发放后超出积分上限（当前 ${p.balance}，上限 ${cfg.POINTS_CAP}）` };
      }
      if (delta < 0 && p.balance + delta < 0) {
        return { ok: false, message: `回收超出余额（当前 ${p.balance}）` };
      }
      db.prepare('INSERT INTO points_adjustments (userId, delta, reason, operatorId) VALUES (?, ?, ?, ?)').run(
        userId, delta, reason, operatorId
      );
      return { ok: true };
    });
    const result = adjustTx.immediate();

    if (!result.ok) {
      return res.status(400).json({ success: false, message: result.message });
    }
    const p = await computePoints(userId);
    ok(res, { balance: p.balance }, delta > 0 ? '积分已发放' : '积分已回收');
  } catch (error) {
    console.error('管理员调整积分失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

router.get('/points/adjustments', [
  query('userId').optional().isInt({ min: 1 }),
  query('page').optional().isInt({ min: 1 }),
  query('pageSize').optional().isInt({ min: 1, max: 100 }),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const page = parseInt(req.query.page || '1', 10);
    const pageSize = parseInt(req.query.pageSize || '20', 10);
    const where = req.query.userId ? 'WHERE a.userId = ?' : '';
    const params = req.query.userId ? [parseInt(req.query.userId, 10)] : [];
    const [rows] = await pool.query(
      `SELECT a.id, a.userId, tu.nickname AS nickname, a.delta, a.reason, a.operatorId,
              ou.nickname AS operatorNickname, a.createdAt
       FROM points_adjustments a
       JOIN users tu ON tu.id = a.userId
       LEFT JOIN users ou ON ou.id = a.operatorId
       ${where}
       ORDER BY a.id DESC LIMIT ? OFFSET ?`,
      [...params, pageSize, (page - 1) * pageSize]
    );
    ok(res, rows);
  } catch (error) {
    console.error('获取积分调整记录失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ── 系统公告：发布（全体送达）/ 列表 ─────────────────────────
router.post('/announcements', [
  body('title').trim().notEmpty().withMessage('标题不能为空').isLength({ max: 100 }).withMessage('标题过长'),
  body('body').optional({ values: 'falsy' }).trim().isLength({ max: 2000 }).withMessage('正文过长'),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const title = String(req.body.title);
    const body = String(req.body.body || '');
    const db = getDb();
    const result = db.transaction(() => {
      const info = db
        .prepare('INSERT INTO announcements (title, body, publisherId) VALUES (?, ?, ?)')
        .run(title, body, req.user.userId);
      const annId = Number(info.lastInsertRowid);
      // 全体用户各插一条消息（dedupeKey 幂等）
      const users = db.prepare('SELECT id FROM users').all();
      const ins = db.prepare(
        `INSERT OR IGNORE INTO messages (userId, type, title, body, refType, refId, dedupeKey)
         VALUES (?, 'announcement', ?, ?, 'announcement', ?, ?)`
      );
      let sent = 0;
      for (const u of users) {
        sent += ins.run(u.id, title, body, annId, `ann:${annId}:${u.id}`).changes;
      }
      return { annId, recipients: sent, total: users.length };
    })();
    ok(res, result, '公告已发布');
  } catch (error) {
    console.error('发布公告失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

router.get('/announcements', [
  query('page').optional().isInt({ min: 1 }),
  query('pageSize').optional().isInt({ min: 1, max: 100 }),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const page = parseInt(req.query.page || '1', 10);
    const pageSize = parseInt(req.query.pageSize || '20', 10);
    const [[{ total }]] = await pool.query('SELECT COUNT(*) AS total FROM announcements');
    const [rows] = await pool.query(
      `SELECT a.id, a.title, a.body, a.publisherId, pu.nickname AS publisherNickname, a.createdAt
       FROM announcements a LEFT JOIN users pu ON pu.id = a.publisherId
       ORDER BY a.id DESC LIMIT ? OFFSET ?`,
      [pageSize, (page - 1) * pageSize]
    );
    ok(res, { list: rows, total: Number(total), page, pageSize });
  } catch (error) {
    console.error('获取公告列表失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

module.exports = router;
