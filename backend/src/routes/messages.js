const express = require('express');
const { query, param, body, validationResult } = require('express-validator');
const { pool, getDb } = require('../database/pool');
const { localTodayStr, toLocalDateStr } = require('../utils/localDate');
const { authenticateToken } = require('../middleware/auth');
const {
  ensureTables,
  ensureAnniversaryMessage,
  insertMessage,
  countUnread,
} = require('../services/messageService');

const router = express.Router();

// 所有消息接口都需要登录
router.use(authenticateToken);

// 懒建表：老库首次访问消息接口时补建
router.use(async (req, res, next) => {
  try { await ensureTables(); next(); } catch (e) { next(e); }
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

// ── 消息列表（分页；进入时懒生成周年祝福） ────────────────────
router.get('/', [
  query('page').optional().isInt({ min: 1 }),
  query('pageSize').optional().isInt({ min: 1, max: 50 }),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const userId = req.user.userId;
    const page = parseInt(req.query.page || '1', 10);
    const pageSize = parseInt(req.query.pageSize || '20', 10);

    const db = getDb();
    const [users] = await pool.query('SELECT createdAt FROM users WHERE id = ?', [userId]);
    if (users.length > 0) {
      const today = localTodayStr();
      // 注册日期同样换算为本地日，避免 UTC 存储导致周年提醒错一天
      ensureAnniversaryMessage(db, userId, toLocalDateStr(users[0].createdAt), today);
    }

    const [[{ total }]] = await pool.query(
      'SELECT COUNT(*) AS total FROM messages WHERE userId = ?',
      [userId]
    );
    const [rows] = await pool.query(
      `SELECT id, type, title, body, refType, refId, isRead, createdAt
       FROM messages WHERE userId = ?
       ORDER BY id DESC LIMIT ? OFFSET ?`,
      [userId, pageSize, (page - 1) * pageSize]
    );
    const unread = await countUnread(userId);
    ok(res, { list: rows, total: Number(total), unread, page, pageSize });
  } catch (error) {
    console.error('获取消息列表失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ── 未读数（供角标轮询） ──────────────────────────────────────
router.get('/unread-count', async (req, res) => {
  try {
    ok(res, { unread: await countUnread(req.user.userId) });
  } catch (error) {
    console.error('获取未读数失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ── 全部标记已读 ──────────────────────────────────────────────
router.put('/read-all', async (req, res) => {
  try {
    await pool.query('UPDATE messages SET isRead = 1 WHERE userId = ? AND isRead = 0', [
      req.user.userId,
    ]);
    ok(res, null, '已全部标记为已读');
  } catch (error) {
    console.error('全部标记已读失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ── 单条标记已读 ──────────────────────────────────────────────
router.put('/:id/read', [
  param('id').isInt({ min: 1 }).withMessage('无效的消息'),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const [result] = await pool.query(
      'UPDATE messages SET isRead = 1 WHERE id = ? AND userId = ?',
      [parseInt(req.params.id, 10), req.user.userId]
    );
    if (result.affectedRows === 0) {
      // 可能已读或不存在；已读视为成功
      const [rows] = await pool.query('SELECT id FROM messages WHERE id = ? AND userId = ?', [
        parseInt(req.params.id, 10),
        req.user.userId,
      ]);
      if (rows.length === 0) {
        return res.status(404).json({ success: false, message: '消息不存在' });
      }
    }
    ok(res, null, '已标记为已读');
  } catch (error) {
    console.error('标记已读失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ── 删除消息（仅自己的） ──────────────────────────────────────
router.delete('/:id', [
  param('id').isInt({ min: 1 }).withMessage('无效的消息'),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const [result] = await pool.query(
      'DELETE FROM messages WHERE id = ? AND userId = ?',
      [parseInt(req.params.id, 10), req.user.userId]
    );
    if (result.affectedRows === 0) {
      return res.status(404).json({ success: false, message: '消息不存在' });
    }
    ok(res, null, '消息已删除');
  } catch (error) {
    console.error('删除消息失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ── 健康周报生成提醒（App 本地聚合后调用；同一周幂等） ────────
router.post('/report-generated', [
  body('weekStart').matches(/^\d{4}-\d{2}-\d{2}$/).withMessage('weekStart 格式为 YYYY-MM-DD'),
  body('avgScore').isInt({ min: 0, max: 100 }).withMessage('avgScore 必须为 0-100'),
  body('days').isInt({ min: 0, max: 7 }).withMessage('days 必须为 0-7'),
], async (req, res) => {
  if (firstError(req, res)) return;
  try {
    const userId = req.user.userId;
    const weekStart = String(req.body.weekStart);
    const avgScore = parseInt(req.body.avgScore, 10);
    const days = parseInt(req.body.days, 10);
    const info = insertMessage(getDb(), {
      userId,
      type: 'report',
      title: '本周健康周报已生成',
      body: `本周共 ${days} 天记录，平均健康评分 ${avgScore} 分，点击查看周报`,
      refType: 'weekly_report',
      refId: 0,
      dedupeKey: `weekly:${userId}:${weekStart}`,
    });
    ok(res, { created: info.changes > 0 }, info.changes > 0 ? '周报提醒已发送' : '本周周报提醒已存在');
  } catch (error) {
    console.error('周报提醒失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

module.exports = router;
