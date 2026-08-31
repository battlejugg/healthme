const express = require('express');
const { body, validationResult, query } = require('express-validator');
const { pool } = require('../database/pool');
const { authenticateToken } = require('../middleware/auth');

const router = express.Router();

// 所有接口都需要认证
router.use(authenticateToken);

// ============================================
// 标签系统 API
// ============================================

// 获取所有标签分类
router.get('/tags/categories', async (req, res) => {
  try {
    const [categories] = await pool.query(
      'SELECT * FROM tag_categories ORDER BY sortOrder ASC'
    );

    res.json({
      success: true,
      data: categories
    });

  } catch (error) {
    console.error('获取标签分类失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 获取标签库（按分类）
router.get('/tags', [
  query('categoryId').optional().isInt()
], async (req, res) => {
  try {
    const { categoryId } = req.query;

    let sql = `
      SELECT t.*, c.categoryName, c.categoryIcon 
      FROM tag_library t
      JOIN tag_categories c ON t.categoryId = c.id
    `;
    const params = [];

    if (categoryId) {
      sql += ' WHERE t.categoryId = ?';
      params.push(categoryId);
    }

    sql += ' ORDER BY t.usageCount DESC, t.createdAt ASC';

    const [tags] = await pool.query(sql, params);

    res.json({
      success: true,
      data: tags
    });

  } catch (error) {
    console.error('获取标签失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 获取用户标签
router.get('/tags/user', async (req, res) => {
  try {
    const userId = req.user.userId;

    const [tags] = await pool.query(
      `SELECT t.id, t.tagName, t.categoryId, c.categoryName, c.categoryIcon, ut.addedAt
       FROM user_tags ut
       JOIN tag_library t ON ut.tagId = t.id
       JOIN tag_categories c ON t.categoryId = c.id
       WHERE ut.userId = ?
       ORDER BY ut.addedAt DESC`,
      [userId]
    );

    res.json({
      success: true,
      data: tags
    });

  } catch (error) {
    console.error('获取用户标签失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 添加用户标签
router.post('/tags/user', [
  body('tagId').isInt().withMessage('tagId 必须是整数')
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { tagId } = req.body;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    // 检查标签是否存在
    const [tags] = await pool.query(
      'SELECT id FROM tag_library WHERE id = ?',
      [tagId]
    );

    if (tags.length === 0) {
      return res.status(404).json({
        success: false,
        message: '标签不存在'
      });
    }

    // 检查是否已添加
    const [existing] = await pool.query(
      'SELECT id FROM user_tags WHERE userId = ? AND tagId = ?',
      [userId, tagId]
    );

    if (existing.length > 0) {
      return res.status(400).json({
        success: false,
        message: '标签已添加'
      });
    }

    // 添加标签
    await pool.query(
      'INSERT INTO user_tags (userId, tagId) VALUES (?, ?)',
      [userId, tagId]
    );

    // 更新使用次数
    await pool.query(
      'UPDATE tag_library SET usageCount = usageCount + 1 WHERE id = ?',
      [tagId]
    );

    res.status(201).json({
      success: true,
      message: '标签添加成功'
    });

  } catch (error) {
    console.error('添加用户标签失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 删除用户标签
router.delete('/tags/user/:tagId', async (req, res) => {
  try {
    const userId = req.user.userId;
    const tagId = req.params.tagId;

    const [result] = await pool.query(
      'DELETE FROM user_tags WHERE userId = ? AND tagId = ?',
      [userId, tagId]
    );

    if (result.affectedRows === 0) {
      return res.status(404).json({
        success: false,
        message: '标签不存在'
      });
    }

    // 更新使用次数
    await pool.query(
      'UPDATE tag_library SET usageCount = MAX(0, usageCount - 1) WHERE id = ?',
      [tagId]
    );

    res.json({
      success: true,
      message: '标签删除成功'
    });

  } catch (error) {
    console.error('删除用户标签失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 创建自定义标签
router.post('/tags/custom', [
  body('tagName').trim().isLength({ min: 1, max: 50 }).withMessage('标签名1-50字符'),
  body('categoryId').isInt().withMessage('categoryId 必须是整数')
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { tagName, categoryId } = req.body;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    // 检查分类是否存在
    const [categories] = await pool.query(
      'SELECT id FROM tag_categories WHERE id = ?',
      [categoryId]
    );

    if (categories.length === 0) {
      return res.status(404).json({
        success: false,
        message: '分类不存在'
      });
    }

    // 检查标签名是否已存在
    const [existing] = await pool.query(
      'SELECT id FROM tag_library WHERE tagName = ?',
      [tagName]
    );

    if (existing.length > 0) {
      return res.status(400).json({
        success: false,
        message: '标签名已存在'
      });
    }

    // 创建自定义标签
    const [result] = await pool.query(
      'INSERT INTO tag_library (tagName, categoryId, isCustom) VALUES (?, ?, 1)',
      [tagName, categoryId]
    );

    res.status(201).json({
      success: true,
      message: '自定义标签创建成功',
      data: { id: result.insertId }
    });

  } catch (error) {
    console.error('创建自定义标签失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// ============================================
// 好友系统 API
// ============================================

// 根据标签匹配用户
router.get('/users/match', [
  query('tagIds').optional().customSanitizer(value => {
    return Array.isArray(value) ? value : [value];
  })
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { tagIds, limit = 20 } = req.query;

    let sql = `
      SELECT DISTINCT u.id, u.nickname, u.avatarUrl, u.bio, u.gender
    `;

    const params = [userId];

    if (tagIds && tagIds.length > 0) {
      // 根据标签匹配
      sql += `, COUNT(ut.tagId) as matchCount
        FROM users u
        JOIN user_tags ut ON u.id = ut.userId
        WHERE u.id != ?
        AND ut.tagId IN (${tagIds.map(() => '?').join(',')})
      `;
      params.push(...tagIds.map(id => parseInt(id)));
      sql += ` GROUP BY u.id ORDER BY matchCount DESC`;
    } else {
      // 随机推荐
      sql += `
        FROM users u
        WHERE u.id != ?
        ORDER BY RANDOM()
      `;
    }

    sql += ' LIMIT ?';
    params.push(parseInt(limit));

    const [users] = await pool.query(sql, params);

    // 获取每个用户的标签
    for (const user of users) {
      const [tags] = await pool.query(
        `SELECT t.id, t.tagName, c.categoryName
         FROM user_tags ut
         JOIN tag_library t ON ut.tagId = t.id
         JOIN tag_categories c ON t.categoryId = c.id
         WHERE ut.userId = ?
         LIMIT 10`,
        [user.id]
      );
      user.tags = tags;
    }

    res.json({
      success: true,
      data: users
    });

  } catch (error) {
    console.error('匹配用户失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 搜索用户
router.get('/users/search', [
  query('keyword').trim().notEmpty().withMessage('keyword 不能为空')
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { keyword, limit = 20 } = req.query;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    const [users] = await pool.query(
      `SELECT id, nickname, avatarUrl, bio, gender
       FROM users
       WHERE id != ? AND (nickname LIKE ? OR phone LIKE ?)
       LIMIT ?`,
      [userId, `%${keyword}%`, `%${keyword}%`, parseInt(limit)]
    );

    // 获取每个用户的标签
    for (const user of users) {
      const [tags] = await pool.query(
        `SELECT t.id, t.tagName, c.categoryName
         FROM user_tags ut
         JOIN tag_library t ON ut.tagId = t.id
         JOIN tag_categories c ON t.categoryId = c.id
         WHERE ut.userId = ?
         LIMIT 10`,
        [user.id]
      );
      user.tags = tags;
    }

    res.json({
      success: true,
      data: users
    });

  } catch (error) {
    console.error('搜索用户失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 获取用户详情
router.get('/users/:id', async (req, res) => {
  try {
    const currentUserId = req.user.userId;
    const targetUserId = req.params.id;

    const [users] = await pool.query(
      `SELECT id, nickname, avatarUrl, bio, gender, createdAt
       FROM users
       WHERE id = ?`,
      [targetUserId]
    );

    if (users.length === 0) {
      return res.status(404).json({
        success: false,
        message: '用户不存在'
      });
    }

    const user = users[0];

    // 获取用户标签
    const [tags] = await pool.query(
      `SELECT t.id, t.tagName, c.categoryName
       FROM user_tags ut
       JOIN tag_library t ON ut.tagId = t.id
       JOIN tag_categories c ON t.categoryId = c.id
       WHERE ut.userId = ?`,
      [targetUserId]
    );
    user.tags = tags;

    // 检查是否是好友
    const [friendship] = await pool.query(
      `SELECT id FROM friends 
       WHERE (userId = ? AND friendId = ?) OR (userId = ? AND friendId = ?)`,
      [currentUserId, targetUserId, targetUserId, currentUserId]
    );
    user.isFriend = friendship.length > 0;

    // 检查是否有待处理的好友请求
    const [pendingRequest] = await pool.query(
      `SELECT id, fromUserId FROM friend_requests 
       WHERE ((fromUserId = ? AND toUserId = ?) OR (fromUserId = ? AND toUserId = ?))
       AND status = 0`,
      [currentUserId, targetUserId, targetUserId, currentUserId]
    );
    user.hasPendingRequest = pendingRequest.length > 0;
    user.requestFromMe = pendingRequest.length > 0 && pendingRequest[0].fromUserId == currentUserId;

    res.json({
      success: true,
      data: user
    });

  } catch (error) {
    console.error('获取用户详情失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 发送好友请求
router.post('/friends/request', [
  body('toUserId').isInt().withMessage('toUserId 必须是整数'),
  body('message').optional().trim().isLength({ max: 200 })
], async (req, res) => {
  try {
    const fromUserId = req.user.userId;
    const { toUserId, message } = req.body;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    // 不能添加自己为好友
    if (fromUserId === toUserId) {
      return res.status(400).json({
        success: false,
        message: '不能添加自己为好友'
      });
    }

    // 检查目标用户是否存在
    const [targetUsers] = await pool.query(
      'SELECT id FROM users WHERE id = ?',
      [toUserId]
    );

    if (targetUsers.length === 0) {
      return res.status(404).json({
        success: false,
        message: '用户不存在'
      });
    }

    // 检查是否已经是好友
    const [existingFriend] = await pool.query(
      'SELECT id FROM friends WHERE (userId = ? AND friendId = ?) OR (userId = ? AND friendId = ?)',
      [fromUserId, toUserId, toUserId, fromUserId]
    );

    if (existingFriend.length > 0) {
      return res.status(400).json({
        success: false,
        message: '已经是好友关系'
      });
    }

    // 检查是否已有待处理的请求
    const [existingRequest] = await pool.query(
      'SELECT id FROM friend_requests WHERE fromUserId = ? AND toUserId = ? AND status = 0',
      [fromUserId, toUserId]
    );

    if (existingRequest.length > 0) {
      return res.status(400).json({
        success: false,
        message: '已发送过好友请求，请等待对方处理'
      });
    }

    // 创建好友请求
    const [result] = await pool.query(
      'INSERT INTO friend_requests (fromUserId, toUserId, message) VALUES (?, ?, ?)',
      [fromUserId, toUserId, message || '']
    );

    res.status(201).json({
      success: true,
      message: '好友请求已发送',
      data: { id: result.insertId }
    });

  } catch (error) {
    console.error('发送好友请求失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 获取好友请求列表
router.get('/friends/requests', async (req, res) => {
  try {
    const userId = req.user.userId;

    // 收到的请求
    const [receivedRequests] = await pool.query(
      `SELECT fr.id, fr.message, fr.status, fr.createdAt,
              u.id as fromUserId, u.nickname as fromNickname, u.avatarUrl as fromAvatar
       FROM friend_requests fr
       JOIN users u ON fr.fromUserId = u.id
       WHERE fr.toUserId = ? AND fr.status = 0
       ORDER BY fr.createdAt DESC`,
      [userId]
    );

    // 发出的请求
    const [sentRequests] = await pool.query(
      `SELECT fr.id, fr.message, fr.status, fr.createdAt,
              u.id as toUserId, u.nickname as toNickname, u.avatarUrl as toAvatar
       FROM friend_requests fr
       JOIN users u ON fr.toUserId = u.id
       WHERE fr.fromUserId = ? AND fr.status = 0
       ORDER BY fr.createdAt DESC`,
      [userId]
    );

    res.json({
      success: true,
      data: {
        received: receivedRequests,
        sent: sentRequests
      }
    });

  } catch (error) {
    console.error('获取好友请求失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 处理好友请求
router.put('/friends/request/:id', [
  body('action').isIn(['accept', 'reject']).withMessage('action 必须是 accept 或 reject')
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const requestId = req.params.id;
    const { action } = req.body;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    // 获取请求信息
    const [requests] = await pool.query(
      'SELECT * FROM friend_requests WHERE id = ? AND toUserId = ? AND status = 0',
      [requestId, userId]
    );

    if (requests.length === 0) {
      return res.status(404).json({
        success: false,
        message: '请求不存在或已处理'
      });
    }

    const request = requests[0];
    const newStatus = action === 'accept' ? 1 : 2;

    // 更新请求状态
    await pool.query(
      'UPDATE friend_requests SET status = ? WHERE id = ?',
      [newStatus, requestId]
    );

    // 如果接受，创建好友关系
    if (action === 'accept') {
      await pool.query(
        'INSERT INTO friends (userId, friendId) VALUES (?, ?)',
        [request.fromUserId, request.toUserId]
      );
      await pool.query(
        'INSERT INTO friends (userId, friendId) VALUES (?, ?)',
        [request.toUserId, request.fromUserId]
      );
    }

    res.json({
      success: true,
      message: action === 'accept' ? '已添加好友' : '已拒绝请求'
    });

  } catch (error) {
    console.error('处理好友请求失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 获取好友列表
router.get('/friends', async (req, res) => {
  try {
    const userId = req.user.userId;

    const [friends] = await pool.query(
      `SELECT u.id, u.nickname, u.avatarUrl, u.bio, u.gender, f.createdAt as friendSince
       FROM friends f
       JOIN users u ON f.friendId = u.id
       WHERE f.userId = ? AND f.status = 1
       ORDER BY f.createdAt DESC`,
      [userId]
    );

    // 获取每个好友的标签
    for (const friend of friends) {
      const [tags] = await pool.query(
        `SELECT t.id, t.tagName, c.categoryName
         FROM user_tags ut
         JOIN tag_library t ON ut.tagId = t.id
         JOIN tag_categories c ON t.categoryId = c.id
         WHERE ut.userId = ?
         LIMIT 5`,
        [friend.id]
      );
      friend.tags = tags;
    }

    res.json({
      success: true,
      data: friends
    });

  } catch (error) {
    console.error('获取好友列表失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 删除好友
router.delete('/friends/:friendId', async (req, res) => {
  try {
    const userId = req.user.userId;
    const friendId = req.params.friendId;

    // 删除双向好友关系
    const [result] = await pool.query(
      'DELETE FROM friends WHERE (userId = ? AND friendId = ?) OR (userId = ? AND friendId = ?)',
      [userId, friendId, friendId, userId]
    );

    if (result.affectedRows === 0) {
      return res.status(404).json({
        success: false,
        message: '好友关系不存在'
      });
    }

    res.json({
      success: true,
      message: '已删除好友'
    });

  } catch (error) {
    console.error('删除好友失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

module.exports = router;
