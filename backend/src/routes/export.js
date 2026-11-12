const express = require('express');
const { authenticateToken } = require('../middleware/auth');
const { pool } = require('../database/pool');

const router = express.Router();

// 所有接口都需要认证
router.use(authenticateToken);

// CSV 字段转义：
// 1) 含逗号/引号/换行的字段加引号、内部引号翻倍，防格式破坏
// 2) 以 = + - @ 制表符 回车开头的字段前置单引号，防 Excel/Sheets 公式注入
function csvField(value) {
  let s = value === null || value === undefined ? '' : String(value);
  if (/^[=+\-@\t\r]/.test(s)) s = `'${s}`;
  if (/[",\n\r]/.test(s)) s = `"${s.replace(/"/g, '""')}"`;
  return s;
}

// ============================================
// 数据导出 API
// ============================================

// 导出所有数据
router.get('/all', async (req, res) => {
  try {
    const userId = req.user.userId;
    const { format = 'json' } = req.query;

    // 获取用户基本信息
    const [users] = await pool.query(
      `SELECT id, phone, nickname, gender, birthDate, avatarUrl, bio, createdAt
       FROM users WHERE id = ?`,
      [userId]
    );

    if (users.length === 0) {
      return res.status(404).json({
        success: false,
        message: '用户不存在'
      });
    }

    const user = users[0];

    // 获取健康数据
    const [steps] = await pool.query(
      'SELECT * FROM step_records WHERE userId = ? ORDER BY recordDate DESC LIMIT 10000',
      [userId]
    );

    const [sleep] = await pool.query(
      'SELECT * FROM sleep_records WHERE userId = ? ORDER BY date DESC LIMIT 10000',
      [userId]
    );

    const [diet] = await pool.query(
      'SELECT * FROM taste_records WHERE userId = ? ORDER BY date DESC LIMIT 10000',
      [userId]
    );

    const [light] = await pool.query(
      'SELECT * FROM light_records WHERE userId = ? ORDER BY date DESC LIMIT 10000',
      [userId]
    );

    // 获取游戏数据
    const [games] = await pool.query(
      'SELECT * FROM game_records WHERE userId = ? ORDER BY playedAt DESC LIMIT 10000',
      [userId]
    );

    // 获取社交数据
    const [friends] = await pool.query(
      `SELECT f.*, u.nickname, u.avatarUrl 
       FROM friends f 
       JOIN users u ON f.friendId = u.id 
       WHERE f.userId = ?`,
      [userId]
    );

    const [messages] = await pool.query(
      `SELECT * FROM chat_messages 
       WHERE fromUserId = ? OR toUserId = ? 
       ORDER BY timestamp DESC LIMIT 1000`,
      [userId, userId]
    );

    // 构建导出数据
    const exportData = {
      user: {
        id: user.id,
        phone: user.phone,
        nickname: user.nickname,
        gender: user.gender,
        birthDate: user.birthDate,
        avatarUrl: user.avatarUrl,
        bio: user.bio,
        createdAt: user.createdAt
      },
      health: {
        steps,
        sleep,
        diet,
        light
      },
      games,
      social: {
        friends,
        messages
      },
      exportDate: new Date().toISOString()
    };

    if (format === 'csv') {
      // CSV 格式（简化版）
      res.setHeader('Content-Type', 'text/csv');
      res.setHeader('Content-Disposition', 'attachment; filename=healthme_export.csv');

      let csv = '类型,日期,数据\n';

      // 步数数据
      steps.forEach(record => {
        csv += ['步数', record.recordDate, `${record.steps}步`].map(csvField).join(',') + '\n';
      });

      // 睡眠数据
      sleep.forEach(record => {
        csv += ['睡眠', record.date, `${record.duration}小时`, `质量${record.quality}`].map(csvField).join(',') + '\n';
      });

      // 饮食数据
      diet.forEach(record => {
        csv += ['饮食', record.date, record.foodName, `${record.calories}千卡`].map(csvField).join(',') + '\n';
      });

      // 光照数据
      light.forEach(record => {
        csv += ['光照', record.date, `${record.duration}小时`, record.lightType].map(csvField).join(',') + '\n';
      });

      res.send(csv);
    } else {
      // JSON 格式
      res.setHeader('Content-Type', 'application/json');
      res.setHeader('Content-Disposition', 'attachment; filename=healthme_export.json');
      res.json({
        success: true,
        data: exportData
      });
    }

  } catch (error) {
    console.error('导出数据失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 导出健康数据
router.get('/health', async (req, res) => {
  try {
    const userId = req.user.userId;

    const [steps] = await pool.query(
      'SELECT * FROM step_records WHERE userId = ? ORDER BY recordDate DESC LIMIT 10000',
      [userId]
    );

    const [sleep] = await pool.query(
      'SELECT * FROM sleep_records WHERE userId = ? ORDER BY date DESC LIMIT 10000',
      [userId]
    );

    const [diet] = await pool.query(
      'SELECT * FROM taste_records WHERE userId = ? ORDER BY date DESC LIMIT 10000',
      [userId]
    );

    const [light] = await pool.query(
      'SELECT * FROM light_records WHERE userId = ? ORDER BY date DESC LIMIT 10000',
      [userId]
    );

    res.json({
      success: true,
      data: {
        steps,
        sleep,
        diet,
        light,
        exportDate: new Date().toISOString()
      }
    });

  } catch (error) {
    console.error('导出健康数据失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 导出游戏数据
router.get('/games', async (req, res) => {
  try {
    const userId = req.user.userId;

    const [games] = await pool.query(
      'SELECT * FROM game_records WHERE userId = ? ORDER BY playedAt DESC LIMIT 10000',
      [userId]
    );

    res.json({
      success: true,
      data: {
        games,
        exportDate: new Date().toISOString()
      }
    });

  } catch (error) {
    console.error('导出游戏数据失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 导出社交数据
router.get('/social', async (req, res) => {
  try {
    const userId = req.user.userId;

    const [friends] = await pool.query(
      `SELECT f.*, u.nickname, u.avatarUrl 
       FROM friends f 
       JOIN users u ON f.friendId = u.id 
       WHERE f.userId = ?`,
      [userId]
    );

    const [messages] = await pool.query(
      `SELECT * FROM chat_messages 
       WHERE fromUserId = ? OR toUserId = ? 
       ORDER BY timestamp DESC LIMIT 1000`,
      [userId, userId]
    );

    res.json({
      success: true,
      data: {
        friends,
        messages,
        exportDate: new Date().toISOString()
      }
    });

  } catch (error) {
    console.error('导出社交数据失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

module.exports = router;
