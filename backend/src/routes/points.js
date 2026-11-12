const express = require('express');
const { body, query, param, validationResult } = require('express-validator');
const { pool, getDb } = require('../database/pool');
const { localTodayStr, toLocalDateStr, LOCAL_DAY_START_SQL } = require('../utils/localDate');
const { authenticateToken, requireAdmin } = require('../middleware/auth');
const cfg = require('../config/pointsConfig');
const {
  ensureTables,
  computePointsSync,
  computePointsBatchSync,
  computePoints,
  sumGiftOutToday,
} = require('../services/pointsService');
const messageService = require('../services/messageService');

const router = express.Router();

// 所有积分接口都需要登录
router.use(authenticateToken);

// 懒建表：老库（schema.sql 仅在 DB_INIT=1 时全量执行）首次访问积分接口时补建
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

// 校验响应统一 {success, message, data}
function ok(res, data, message) {
  res.json({ success: true, message: message || undefined, data });
}

// ── 我的积分总览 ──────────────────────────────────────────────
router.get('/me', async (req, res) => {
  try {
    const userId = req.user.userId;
    const p = await computePoints(userId);
    const giftOutToday = await sumGiftOutToday(userId);
    ok(res, {
      balance: p.balance,
      cap: cfg.POINTS_CAP,
      earned: p.earned,
      netGift: p.netGift,
      breakdown: {
        paymentPoints: p.paymentPoints,
        milestonePoints: p.milestonePoints,
      },
      registeredDays: p.days,
      milestones: cfg.POINTS_MILESTONES,
      nextMilestone: cfg.POINTS_MILESTONES.find((m) => p.days < m.days) || null,
      giftDailyMax: cfg.POINTS_GIFT_DAILY_MAX,
      giftOutToday,
      giftable: Math.max(0, Math.min(p.balance, cfg.POINTS_GIFT_DAILY_MAX - giftOutToday)),
    });
  } catch (error) {
    console.error('获取积分失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ── 赠送流水（双向，分页） ────────────────────────────────────
router.get('/ledger', [
  query('page').optional().isInt({ min: 1 }),
  query('pageSize').optional().isInt({ min: 1, max: 50 }),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const userId = req.user.userId;
    const page = parseInt(req.query.page || '1', 10);
    const pageSize = parseInt(req.query.pageSize || '20', 10);
    const [rows] = await pool.query(
      `SELECT l.id, l.fromUserId, l.toUserId, l.amount, l.message, l.createdAt,
              fu.nickname AS fromNickname, tu.nickname AS toNickname
       FROM points_ledger l
       JOIN users fu ON fu.id = l.fromUserId
       JOIN users tu ON tu.id = l.toUserId
       WHERE l.fromUserId = ? OR l.toUserId = ?
       ORDER BY l.id DESC LIMIT ? OFFSET ?`,
      [userId, userId, pageSize, (page - 1) * pageSize]
    );
    const list = rows.map((r) => ({
      ...r,
      direction: r.fromUserId === userId ? 'out' : 'in',
      counterparty: r.fromUserId === userId ? { id: r.toUserId, nickname: r.toNickname } : { id: r.fromUserId, nickname: r.fromNickname },
    }));
    ok(res, list);
  } catch (error) {
    console.error('获取积分流水失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ── 赠送候选好友（后端 friends 表为权威） ─────────────────────
router.get('/friends', async (req, res) => {
  try {
    const userId = req.user.userId;
    const [friends] = await pool.query(
      `SELECT u.id, u.nickname, u.avatarUrl
       FROM friends f JOIN users u ON u.id = f.friendId
       WHERE f.userId = ? AND f.status = 1
       ORDER BY f.createdAt DESC`,
      [userId]
    );
    // 附各好友剩余可收额度（好友满额时 UI 可置灰）；批量计算消除 N+1
    if (friends.length > 0) {
      const totals = computePointsBatchSync(getDb(), friends.map((f) => f.id));
      for (const f of friends) {
        const p = totals.get(f.id) || { earned: 0, netGift: 0 };
        f.receivable = Math.max(0, cfg.POINTS_CAP - Math.min(p.earned + p.netGift, cfg.POINTS_CAP));
      }
    }
    ok(res, friends);
  } catch (error) {
    console.error('获取赠送好友列表失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ── 搜索指定用户（昵称/手机号） ───────────────────────────────
router.get('/search', [
  query('keyword').trim().notEmpty().withMessage('keyword 不能为空'),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const userId = req.user.userId;
    const { keyword } = req.query;
    // 管理员（代录交费场景）额外返回手机号，便于确认身份
    const isAdmin = req.user.isAdmin === true;
    // 手机号仅精确匹配，避免 LIKE 模糊搜索被用于枚举探测
    const [users] = await pool.query(
      `SELECT u.id, u.nickname, u.avatarUrl,
              ${isAdmin ? 'u.phone,' : ''}
              EXISTS(SELECT 1 FROM friends f WHERE f.userId = ? AND f.friendId = u.id AND f.status = 1) AS isFriend
       FROM users u
       WHERE u.id != ? AND (u.nickname LIKE ? OR u.phone = ?)
       LIMIT 20`,
      [userId, userId, `%${keyword}%`, keyword]
    );
    ok(res, users);
  } catch (error) {
    console.error('搜索用户失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ── 赠送积分（事务防并发超扣；8 cluster worker 共享 SQLite） ──
router.post('/gift', [
  body('toUserId').isInt({ min: 1 }).withMessage('无效的接收用户'),
  body('amount').isInt({ min: 1 }).withMessage('赠送积分必须为正整数'),
  body('message').optional({ values: 'falsy' }).trim().isLength({ max: 100 }).withMessage('留言过长'),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const fromUserId = req.user.userId;
    const toUserId = parseInt(req.body.toUserId, 10);
    const amount = parseInt(req.body.amount, 10);
    const message = String(req.body.message || '');

    if (toUserId === fromUserId) {
      return res.status(400).json({ success: false, message: '不能赠送给自己' });
    }

    const db = getDb();
    // BEGIN IMMEDIATE：多 cluster worker 下先拿写锁再读余额，防"读余额→插流水"竞态超扣
    const giftTx = db.transaction(() => {
      const target = db.prepare('SELECT id FROM users WHERE id = ?').get(toUserId);
      if (!target) return { ok: false, message: '接收用户不存在' };

      // 每日送出限额：按东八区日界（本地午夜对应的 UTC 值），createdAt 为 UTC DATETIME
      const today = db.prepare(
        `SELECT COALESCE(SUM(amount), 0) AS s FROM points_ledger WHERE fromUserId = ? AND createdAt >= ${LOCAL_DAY_START_SQL}`
      ).get(fromUserId);
      if (Number(today.s) + amount > cfg.POINTS_GIFT_DAILY_MAX) {
        return { ok: false, message: `超出每日赠送上限（${cfg.POINTS_GIFT_DAILY_MAX} 分/天）` };
      }

      const sender = computePointsSync(db, fromUserId);
      if (sender.balance < amount) {
        return { ok: false, message: `积分余额不足（当前 ${sender.balance} 分）` };
      }

      const receiver = computePointsSync(db, toUserId);
      if (receiver.earned + receiver.netGift + amount > cfg.POINTS_CAP) {
        return { ok: false, message: '对方积分已达上限，无法接收赠送' };
      }

      db.prepare('INSERT INTO points_ledger (fromUserId, toUserId, amount, message) VALUES (?, ?, ?, ?)').run(
        fromUserId, toUserId, amount, message
      );
      const ledgerId = Number(
        db.prepare('SELECT last_insert_rowid() AS id').get().id
      );
      // 接收方"积分到账"消息（事务内原子写入；dedupeKey 幂等）
      const senderRow = db.prepare('SELECT nickname FROM users WHERE id = ?').get(fromUserId);
      const senderName = senderRow ? senderRow.nickname : '好友';
      messageService.insertMessage(db, {
        userId: toUserId,
        type: 'gift_in',
        title: '积分到账提醒',
        body: `${senderName} 赠送给你 ${amount} 积分${message ? '：' + message : ''}`,
        refType: 'ledger',
        refId: ledgerId,
        dedupeKey: `gift:${ledgerId}`,
      });
      return { ok: true };
    });
    const result = giftTx.immediate();

    if (!result.ok) {
      return res.status(400).json({ success: false, message: result.message });
    }

    const sender = await computePoints(fromUserId);
    const receiver = await computePoints(toUserId);
    ok(res, {
      fromBalance: sender.balance,
      toBalance: receiver.balance,
    }, '赠送成功');
  } catch (error) {
    console.error('赠送积分失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ── 管理员：代录交费记录 ──────────────────────────────────────
router.post('/payments', requireAdmin, [
  body('userId').isInt({ min: 1 }).withMessage('无效的用户'),
  body('amount').isFloat({ gt: 0, max: 1000000 }).withMessage('金额必须大于 0'),
  body('paidAt').matches(/^\d{4}-\d{2}-\d{2}$/).withMessage('交费日期格式为 YYYY-MM-DD'),
  body('note').optional({ values: 'falsy' }).trim().isLength({ max: 200 }).withMessage('备注过长'),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const { userId, amount, paidAt, note } = req.body;
    const [users] = await pool.query('SELECT id, createdAt FROM users WHERE id = ?', [userId]);
    if (users.length === 0) {
      return res.status(404).json({ success: false, message: '用户不存在' });
    }
    const today = localTodayStr();
    if (paidAt > today) {
      return res.status(400).json({ success: false, message: '交费日期不能晚于今天' });
    }
    const regDate = toLocalDateStr(users[0].createdAt);
    if (paidAt < regDate) {
      return res.status(400).json({ success: false, message: `交费日期不能早于注册日期（${regDate}）` });
    }

    const [result] = await pool.query(
      'INSERT INTO payment_records (userId, amount, paidAt, note, recordedBy) VALUES (?, ?, ?, ?, ?)',
      [userId, Number(amount), paidAt, String(note || ''), req.user.userId]
    );
    const p = await computePoints(userId);
    ok(res, { paymentId: result.insertId, balance: p.balance }, '交费记录已录入');
  } catch (error) {
    console.error('录入交费记录失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ── 管理员：查看某用户交费记录 ────────────────────────────────
router.get('/payments/:userId', requireAdmin, [
  param('userId').isInt({ min: 1 }).withMessage('无效的用户'),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const [rows] = await pool.query(
      `SELECT id, amount, paidAt, note, status, createdAt
       FROM payment_records WHERE userId = ? ORDER BY id DESC LIMIT 100`,
      [parseInt(req.params.userId, 10)]
    );
    ok(res, rows);
  } catch (error) {
    console.error('获取交费记录失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ── 管理员：作废录错的交费记录（积分实时回退） ─────────────────
router.put('/payments/:id/void', requireAdmin, [
  param('id').isInt({ min: 1 }).withMessage('无效的记录'),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const [result] = await pool.query(
      'UPDATE payment_records SET status = 0 WHERE id = ? AND status = 1',
      [parseInt(req.params.id, 10)]
    );
    if (result.affectedRows === 0) {
      return res.status(404).json({ success: false, message: '记录不存在或已作废' });
    }
    ok(res, null, '记录已作废，积分已回退');
  } catch (error) {
    console.error('作废交费记录失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

module.exports = router;
