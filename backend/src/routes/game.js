const express = require('express');
const { body, validationResult, query } = require('express-validator');
const { pool, db } = require('../database/pool');
const { authenticateToken } = require('../middleware/auth');

const router = express.Router();

// 所有接口都需要认证
router.use(authenticateToken);

// ============================================
// 游戏记录 API
// ============================================

// 获取游戏记录列表
router.get('/records', [
  query('gameType').optional().isIn(['guandan', 'game24', 'chess']).withMessage('gameType 无效'),
  query('startDate').optional().isDate(),
  query('endDate').optional().isDate(),
  query('limit').optional().isInt({ min: 1, max: 100 })
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { gameType, startDate, endDate, limit = 30 } = req.query;

    let sql = 'SELECT * FROM game_records WHERE userId = ?';
    const params = [userId];

    if (gameType) {
      sql += ' AND gameType = ?';
      params.push(gameType);
    }
    if (startDate) {
      sql += ' AND playedAt >= ?';
      params.push(startDate);
    }
    if (endDate) {
      sql += ' AND playedAt <= ?';
      params.push(endDate);
    }

    sql += ' ORDER BY playedAt DESC LIMIT ?';
    params.push(parseInt(limit));

    const [records] = await pool.query(sql, params);

    res.json({
      success: true,
      data: records
    });

  } catch (error) {
    console.error('获取游戏记录失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 获取游戏统计
router.get('/stats', [
  query('gameType').optional().isIn(['guandan', 'game24', 'chess'])
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { gameType } = req.query;

    let sql = `
      SELECT 
        gameType,
        COUNT(*) as totalGames,
        SUM(CASE WHEN result = 'win' THEN 1 ELSE 0 END) as wins,
        SUM(CASE WHEN result = 'lose' THEN 1 ELSE 0 END) as losses,
        SUM(CASE WHEN result = 'draw' THEN 1 ELSE 0 END) as draws,
        AVG(score) as avgScore,
        MAX(score) as maxScore,
        SUM(duration) as totalDuration
      FROM game_records
      WHERE userId = ?
    `;
    const params = [userId];

    if (gameType) {
      sql += ' AND gameType = ?';
      params.push(gameType);
    }

    sql += ' GROUP BY gameType';

    const [stats] = await pool.query(sql, params);

    // 计算胜率
    const result = stats.map(stat => ({
      gameType: stat.gameType,
      totalGames: stat.totalGames,
      wins: stat.wins,
      losses: stat.losses,
      draws: stat.draws,
      winRate: stat.totalGames > 0 ? (stat.wins / stat.totalGames * 100).toFixed(2) : 0,
      avgScore: stat.avgScore ? stat.avgScore.toFixed(2) : 0,
      maxScore: stat.maxScore || 0,
      totalDuration: stat.totalDuration || 0
    }));

    res.json({
      success: true,
      data: result
    });

  } catch (error) {
    console.error('获取游戏统计失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 添加游戏记录
router.post('/records', [
  body('gameType').isIn(['guandan', 'game24', 'chess']).withMessage('gameType 无效'),
  body('score').isInt({ min: 0 }).withMessage('score 必须为非负整数'),
  body('result').isIn(['win', 'lose', 'draw']).withMessage('result 无效')
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { gameType, gameMode, score, result, duration, opponents } = req.body;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    const [gameResult] = await pool.query(
      `INSERT INTO game_records (userId, gameType, gameMode, score, result, duration, opponents) 
       VALUES (?, ?, ?, ?, ?, ?, ?)`,
      [userId, gameType, gameMode || 'multiplayer', score, result, duration || 0, JSON.stringify(opponents || null)]
    );

    res.status(201).json({
      success: true,
      message: '游戏记录添加成功',
      data: { id: gameResult.insertId }
    });

  } catch (error) {
    console.error('添加游戏记录失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 批量添加游戏记录
router.post('/records/batch', async (req, res) => {
  try {
    const userId = req.user.userId;
    const { records } = req.body;

    if (!Array.isArray(records) || records.length === 0) {
      return res.status(400).json({
        success: false,
        message: 'records 必须是非空数组'
      });
    }

    if (records.length > 100) {
      return res.status(400).json({
        success: false,
        message: '单次最多同步100条记录'
      });
    }

    // 批量插入 - 使用事务
    const insertStmt = db.prepare(`
      INSERT INTO game_records (userId, gameType, gameMode, score, result, duration, opponents)
      VALUES (?, ?, ?, ?, ?, ?, ?)
    `);

    const insertMany = db.transaction((records) => {
      for (const r of records) {
        insertStmt.run(userId, r.gameType, r.gameMode || 'multiplayer', r.score || 0, r.result || '', r.duration || 0, JSON.stringify(r.opponents || null));
      }
    });

    insertMany(records);

    res.json({
      success: true,
      message: `成功同步 ${records.length} 条游戏记录`
    });

  } catch (error) {
    console.error('批量添加游戏记录失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 获取排行榜
router.get('/leaderboard', [
  query('gameType').isIn(['guandan', 'game24', 'chess']).withMessage('gameType 无效'),
  query('period').optional().isIn(['day', 'week', 'month', 'all']).withMessage('period 无效'),
  query('limit').optional().isInt({ min: 1, max: 100 })
], async (req, res) => {
  try {
    const { gameType, period = 'all', limit = 50 } = req.query;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    let dateFilter = '';
    if (period === 'day') {
      dateFilter = "AND playedAt >= datetime('now', '-1 day')";
    } else if (period === 'week') {
      dateFilter = "AND playedAt >= datetime('now', '-7 days')";
    } else if (period === 'month') {
      dateFilter = "AND playedAt >= datetime('now', '-30 days')";
    }

    const sql = `
      SELECT 
        u.id,
        u.nickname,
        u.avatarUrl,
        SUM(gr.score) as totalScore,
        COUNT(*) as totalGames,
        SUM(CASE WHEN gr.result = 'win' THEN 1 ELSE 0 END) as wins
      FROM game_records gr
      JOIN users u ON gr.userId = u.id
      WHERE gr.gameType = ? ${dateFilter}
      GROUP BY gr.userId
      ORDER BY totalScore DESC
      LIMIT ?
    `;

    const [leaderboard] = await pool.query(sql, [gameType, parseInt(limit)]);

    // 添加排名
    const result = leaderboard.map((item, index) => ({
      rank: index + 1,
      ...item
    }));

    res.json({
      success: true,
      data: result
    });

  } catch (error) {
    console.error('获取排行榜失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// ============================================
// 用户成就 API
// ============================================

// 获取用户成就
router.get('/achievements', async (req, res) => {
  try {
    const userId = req.user.userId;

    const [achievements] = await pool.query(
      `SELECT * FROM user_achievements 
       WHERE userId = ? 
       ORDER BY unlockedAt DESC`,
      [userId]
    );

    res.json({
      success: true,
      data: achievements
    });

  } catch (error) {
    console.error('获取用户成就失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 解锁成就
router.post('/achievements', [
  body('achievementKey').trim().notEmpty().withMessage('achievementKey 不能为空'),
  body('achievementName').trim().notEmpty().withMessage('achievementName 不能为空')
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { achievementKey, achievementName } = req.body;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    // 检查是否已解锁
    const [existing] = await pool.query(
      'SELECT id FROM user_achievements WHERE userId = ? AND achievementKey = ?',
      [userId, achievementKey]
    );

    if (existing.length > 0) {
      return res.status(400).json({
        success: false,
        message: '成就已解锁'
      });
    }

    // 解锁成就
    await pool.query(
      'INSERT INTO user_achievements (userId, achievementKey, achievementName) VALUES (?, ?, ?)',
      [userId, achievementKey, achievementName]
    );

    res.status(201).json({
      success: true,
      message: '成就解锁成功'
    });

  } catch (error) {
    console.error('解锁成就失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

module.exports = router;
