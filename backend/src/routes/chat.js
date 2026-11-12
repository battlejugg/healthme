const express = require('express');
const { body, validationResult, query } = require('express-validator');
const { pool } = require('../database/pool');
const { authenticateToken } = require('../middleware/auth');

const router = express.Router();

// 所有接口都需要认证
router.use(authenticateToken);

// ============================================
// 聊天消息 API
// ============================================

// 获取聊天历史
router.get('/messages/:friendId', [
  query('limit').optional().isInt({ min: 1, max: 100 }).withMessage('limit 必须是 1-100 的整数'),
  query('before').optional().isISO8601().withMessage('before 必须是有效的日期格式')
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const friendId = parseInt(req.params.friendId);
    const { limit = 50, before } = req.query;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    // 检查是否是好友关系
    const [friendship] = await pool.query(
      `SELECT id FROM friends 
       WHERE (userId = ? AND friendId = ?) OR (userId = ? AND friendId = ?)`,
      [userId, friendId, friendId, userId]
    );

    if (friendship.length === 0) {
      return res.status(403).json({
        success: false,
        message: '只能与好友聊天'
      });
    }

    // 获取聊天消息
    let sql = `
      SELECT id, fromUserId, toUserId, content, timestamp, isRead
      FROM chat_messages
      WHERE (fromUserId = ? AND toUserId = ?) OR (fromUserId = ? AND toUserId = ?)
    `;
    const params = [userId, friendId, friendId, userId];

    if (before) {
      // 库内 timestamp 为 'YYYY-MM-DD HH:MM:SS'，客户端 before 为 ISO8601（含 T/Z），
      // 字符串直接比较会错判，统一用 datetime() 归一化后再比较
      sql += ' AND timestamp < datetime(?)';
      params.push(before);
    }

    sql += ' ORDER BY timestamp DESC LIMIT ?';
    params.push(parseInt(limit));

    const [messages] = await pool.query(sql, params);

    // 反转消息顺序，使其按时间升序
    messages.reverse();

    res.json({
      success: true,
      data: messages
    });

  } catch (error) {
    console.error('获取聊天消息失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 发送消息
router.post('/messages', [
  body('toUserId').isInt().withMessage('toUserId 必须是整数'),
  body('content').trim().isLength({ min: 1, max: 2000 }).withMessage('消息内容 1-2000 字符')
], async (req, res) => {
  try {
    const fromUserId = req.user.userId;
    const { toUserId, content } = req.body;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    // 不能给自己发消息
    if (fromUserId === toUserId) {
      return res.status(400).json({
        success: false,
        message: '不能给自己发消息'
      });
    }

    // 检查是否是好友关系
    const [friendship] = await pool.query(
      `SELECT id FROM friends 
       WHERE (userId = ? AND friendId = ?) OR (userId = ? AND friendId = ?)`,
      [fromUserId, toUserId, toUserId, fromUserId]
    );

    if (friendship.length === 0) {
      return res.status(403).json({
        success: false,
        message: '只能与好友聊天'
      });
    }

    // 检查目标用户是否存在
    const [users] = await pool.query(
      'SELECT id FROM users WHERE id = ?',
      [toUserId]
    );

    if (users.length === 0) {
      return res.status(404).json({
        success: false,
        message: '接收用户不存在'
      });
    }

    // 插入消息
    const [result] = await pool.query(
      `INSERT INTO chat_messages (fromUserId, toUserId, content, timestamp, isRead) 
       VALUES (?, ?, ?, datetime('now'), 0)`,
      [fromUserId, toUserId, content]
    );

    // 获取刚插入的消息
    const [newMessage] = await pool.query(
      'SELECT * FROM chat_messages WHERE id = ?',
      [result.insertId]
    );

    res.status(201).json({
      success: true,
      message: '消息发送成功',
      data: newMessage[0]
    });

  } catch (error) {
    console.error('发送消息失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 标记消息为已读
router.put('/messages/:friendId/read', async (req, res) => {
  try {
    const userId = req.user.userId;
    const friendId = parseInt(req.params.friendId);

    // 更新所有来自该好友的未读消息为已读
    const [result] = await pool.query(
      `UPDATE chat_messages 
       SET isRead = 1 
       WHERE fromUserId = ? AND toUserId = ? AND isRead = 0`,
      [friendId, userId]
    );

    res.json({
      success: true,
      message: `已标记 ${result.affectedRows} 条消息为已读`
    });

  } catch (error) {
    console.error('标记消息已读失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 获取未读消息数量
router.get('/messages/unread/count', async (req, res) => {
  try {
    const userId = req.user.userId;

    const [result] = await pool.query(
      `SELECT COUNT(*) as count 
       FROM chat_messages 
       WHERE toUserId = ? AND isRead = 0`,
      [userId]
    );

    res.json({
      success: true,
      data: {
        count: result[0].count
      }
    });

  } catch (error) {
    console.error('获取未读消息数量失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 获取最近聊天列表（每个好友的最新消息）
router.get('/conversations', async (req, res) => {
  try {
    const userId = req.user.userId;

    // 获取所有好友及其最新消息
    const [conversations] = await pool.query(
      `
      SELECT 
        f.id as friendshipId,
        f.friendId,
        u.nickname as friendNickname,
        u.avatarUrl as friendAvatar,
        (
          SELECT content 
          FROM chat_messages 
          WHERE (fromUserId = ? AND toUserId = f.friendId) 
             OR (fromUserId = f.friendId AND toUserId = ?)
          ORDER BY timestamp DESC 
          LIMIT 1
        ) as lastMessage,
        (
          SELECT timestamp 
          FROM chat_messages 
          WHERE (fromUserId = ? AND toUserId = f.friendId) 
             OR (fromUserId = f.friendId AND toUserId = ?)
          ORDER BY timestamp DESC 
          LIMIT 1
        ) as lastMessageTime,
        (
          SELECT COUNT(*) 
          FROM chat_messages 
          WHERE fromUserId = f.friendId AND toUserId = ? AND isRead = 0
        ) as unreadCount
      FROM friends f
      JOIN users u ON f.friendId = u.id
      WHERE f.userId = ?
      ORDER BY lastMessageTime DESC
      `,
      [userId, userId, userId, userId, userId, userId]
    );

    res.json({
      success: true,
      data: conversations
    });

  } catch (error) {
    console.error('获取会话列表失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

module.exports = router;
