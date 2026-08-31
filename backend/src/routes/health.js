const express = require('express');
const { body, validationResult, query } = require('express-validator');
const { pool, db } = require('../database/pool');
const { authenticateToken } = require('../middleware/auth');

const router = express.Router();

// 所有健康数据接口都需要认证
router.use(authenticateToken);

// ============================================
// 步数数据 API
// ============================================

// 获取步数记录列表
router.get('/steps', [
  query('startDate').optional().isDate().withMessage('startDate 格式错误'),
  query('endDate').optional().isDate().withMessage('endDate 格式错误'),
  query('limit').optional().isInt({ min: 1, max: 100 }).withMessage('limit 范围1-100')
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { startDate, endDate, limit = 30 } = req.query;

    let sql = 'SELECT * FROM step_records WHERE userId = ?';
    const params = [userId];

    if (startDate) {
      sql += ' AND recordDate >= ?';
      params.push(startDate);
    }
    if (endDate) {
      sql += ' AND recordDate <= ?';
      params.push(endDate);
    }

    sql += ' ORDER BY recordDate DESC LIMIT ?';
    params.push(parseInt(limit));

    const [records] = await pool.query(sql, params);

    res.json({
      success: true,
      data: records
    });

  } catch (error) {
    console.error('获取步数记录失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 获取今日步数
router.get('/steps/today', async (req, res) => {
  try {
    const userId = req.user.userId;
    const today = new Date().toISOString().split('T')[0];

    const [records] = await pool.query(
      'SELECT * FROM step_records WHERE userId = ? AND recordDate = ?',
      [userId, today]
    );

    res.json({
      success: true,
      data: records[0] || {
        userId,
        steps: 0,
        distance: 0,
        calories: 0,
        recordDate: today
      }
    });

  } catch (error) {
    console.error('获取今日步数失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 同步步数数据（创建或更新）
router.post('/steps', [
  body('recordDate').isDate().withMessage('recordDate 格式错误'),
  body('steps').isInt({ min: 0 }).withMessage('steps 必须为非负整数')
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { recordDate, steps, distance, calories } = req.body;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    // 使用 INSERT ... ON CONFLICT UPDATE
    await pool.query(
      `INSERT INTO step_records (userId, steps, distance, calories, recordDate) 
       VALUES (?, ?, ?, ?, ?)
       ON CONFLICT(userId, recordDate) DO UPDATE SET 
         steps = excluded.steps,
         distance = excluded.distance,
         calories = excluded.calories,
         updatedAt = CURRENT_TIMESTAMP`,
      [userId, steps, distance || 0, calories || 0, recordDate]
    );

    // 更新同步日志
    await pool.query(
      `INSERT INTO sync_logs (userId, dataType, lastSyncAt, syncVersion) 
       VALUES (?, 'steps', datetime('now'), 1)
       ON CONFLICT(userId, dataType) DO UPDATE SET 
         lastSyncAt = datetime('now'),
         syncVersion = syncVersion + 1`,
      [userId]
    );

    res.json({
      success: true,
      message: '步数数据同步成功'
    });

  } catch (error) {
    console.error('同步步数数据失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 批量同步步数数据
router.post('/steps/batch', async (req, res) => {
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
      INSERT INTO step_records (userId, steps, distance, calories, recordDate) 
      VALUES (?, ?, ?, ?, ?)
      ON CONFLICT(userId, recordDate) DO UPDATE SET 
        steps = excluded.steps,
        distance = excluded.distance,
        calories = excluded.calories
    `);

    const insertMany = db.transaction((records) => {
      for (const r of records) {
        insertStmt.run(userId, r.steps || 0, r.distance || 0, r.calories || 0, r.recordDate);
      }
    });

    insertMany(records);

    res.json({
      success: true,
      message: `成功同步 ${records.length} 条步数记录`
    });

  } catch (error) {
    console.error('批量同步步数失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// ============================================
// 睡眠数据 API
// ============================================

// 获取睡眠记录列表
router.get('/sleep', [
  query('startDate').optional().isDate(),
  query('endDate').optional().isDate(),
  query('limit').optional().isInt({ min: 1, max: 100 })
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { startDate, endDate, limit = 30 } = req.query;

    let sql = 'SELECT * FROM sleep_records WHERE userId = ?';
    const params = [userId];

    if (startDate) {
      sql += ' AND date >= ?';
      params.push(startDate);
    }
    if (endDate) {
      sql += ' AND date <= ?';
      params.push(endDate);
    }

    sql += ' ORDER BY date DESC LIMIT ?';
    params.push(parseInt(limit));

    const [records] = await pool.query(sql, params);

    res.json({
      success: true,
      data: records
    });

  } catch (error) {
    console.error('获取睡眠记录失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 添加睡眠记录
router.post('/sleep', [
  body('date').isDate().withMessage('date 格式错误'),
  body('startTime').notEmpty().withMessage('startTime 不能为空'),
  body('endTime').notEmpty().withMessage('endTime 不能为空'),
  body('duration').isFloat({ min: 0, max: 24 }).withMessage('duration 范围0-24')
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { date, startTime, endTime, duration, quality, note } = req.body;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    const [result] = await pool.query(
      `INSERT INTO sleep_records (userId, date, startTime, endTime, duration, quality, note) 
       VALUES (?, ?, ?, ?, ?, ?, ?)`,
      [userId, date, startTime, endTime, duration, quality || 0, note || null]
    );

    res.status(201).json({
      success: true,
      message: '睡眠记录添加成功',
      data: { id: result.insertId }
    });

  } catch (error) {
    console.error('添加睡眠记录失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 更新睡眠记录
router.put('/sleep/:id', async (req, res) => {
  try {
    const userId = req.user.userId;
    const recordId = req.params.id;
    const { startTime, endTime, duration, quality, note } = req.body;

    // 验证记录是否属于当前用户
    const [records] = await pool.query(
      'SELECT id FROM sleep_records WHERE id = ? AND userId = ?',
      [recordId, userId]
    );

    if (records.length === 0) {
      return res.status(404).json({
        success: false,
        message: '记录不存在'
      });
    }

    const updates = [];
    const values = [];

    if (startTime !== undefined) {
      updates.push('startTime = ?');
      values.push(startTime);
    }
    if (endTime !== undefined) {
      updates.push('endTime = ?');
      values.push(endTime);
    }
    if (duration !== undefined) {
      updates.push('duration = ?');
      values.push(duration);
    }
    if (quality !== undefined) {
      updates.push('quality = ?');
      values.push(quality);
    }
    if (note !== undefined) {
      updates.push('note = ?');
      values.push(note);
    }

    if (updates.length > 0) {
      values.push(recordId, userId);
      await pool.query(
        `UPDATE sleep_records SET ${updates.join(', ')} WHERE id = ? AND userId = ?`,
        values
      );
    }

    res.json({
      success: true,
      message: '睡眠记录更新成功'
    });

  } catch (error) {
    console.error('更新睡眠记录失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 删除睡眠记录
router.delete('/sleep/:id', async (req, res) => {
  try {
    const userId = req.user.userId;
    const recordId = req.params.id;

    const [result] = await pool.query(
      'DELETE FROM sleep_records WHERE id = ? AND userId = ?',
      [recordId, userId]
    );

    if (result.affectedRows === 0) {
      return res.status(404).json({
        success: false,
        message: '记录不存在'
      });
    }

    res.json({
      success: true,
      message: '睡眠记录删除成功'
    });

  } catch (error) {
    console.error('删除睡眠记录失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// ============================================
// 饮食数据 API
// ============================================

// 获取饮食记录列表
router.get('/diet', [
  query('startDate').optional().isDate(),
  query('endDate').optional().isDate(),
  query('mealType').optional().isIn(['breakfast', 'lunch', 'dinner', 'snack']),
  query('limit').optional().isInt({ min: 1, max: 100 })
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { startDate, endDate, mealType, limit = 30 } = req.query;

    let sql = 'SELECT * FROM taste_records WHERE userId = ?';
    const params = [userId];

    if (startDate) {
      sql += ' AND date >= ?';
      params.push(startDate);
    }
    if (endDate) {
      sql += ' AND date <= ?';
      params.push(endDate);
    }
    if (mealType) {
      sql += ' AND mealType = ?';
      params.push(mealType);
    }

    sql += ' ORDER BY date DESC, createdAt DESC LIMIT ?';
    params.push(parseInt(limit));

    const [records] = await pool.query(sql, params);

    res.json({
      success: true,
      data: records
    });

  } catch (error) {
    console.error('获取饮食记录失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 添加饮食记录
router.post('/diet', [
  body('date').isDate().withMessage('date 格式错误'),
  body('mealType').isIn(['breakfast', 'lunch', 'dinner', 'snack']).withMessage('mealType 无效'),
  body('foodName').trim().notEmpty().withMessage('foodName 不能为空')
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { date, mealType, foodName, calories, tasteLevel, note, imageUrl } = req.body;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    const [result] = await pool.query(
      `INSERT INTO taste_records (userId, date, mealType, foodName, calories, tasteLevel, note, imageUrl) 
       VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
      [userId, date, mealType, foodName, calories || 0, tasteLevel || 0, note || null, imageUrl || null]
    );

    res.status(201).json({
      success: true,
      message: '饮食记录添加成功',
      data: { id: result.insertId }
    });

  } catch (error) {
    console.error('添加饮食记录失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 更新饮食记录
router.put('/diet/:id', async (req, res) => {
  try {
    const userId = req.user.userId;
    const recordId = req.params.id;
    const { mealType, foodName, calories, tasteLevel, note, imageUrl } = req.body;

    const [records] = await pool.query(
      'SELECT id FROM taste_records WHERE id = ? AND userId = ?',
      [recordId, userId]
    );

    if (records.length === 0) {
      return res.status(404).json({
        success: false,
        message: '记录不存在'
      });
    }

    const updates = [];
    const values = [];

    if (mealType !== undefined) {
      updates.push('mealType = ?');
      values.push(mealType);
    }
    if (foodName !== undefined) {
      updates.push('foodName = ?');
      values.push(foodName);
    }
    if (calories !== undefined) {
      updates.push('calories = ?');
      values.push(calories);
    }
    if (tasteLevel !== undefined) {
      updates.push('tasteLevel = ?');
      values.push(tasteLevel);
    }
    if (note !== undefined) {
      updates.push('note = ?');
      values.push(note);
    }
    if (imageUrl !== undefined) {
      updates.push('imageUrl = ?');
      values.push(imageUrl);
    }

    if (updates.length > 0) {
      values.push(recordId, userId);
      await pool.query(
        `UPDATE taste_records SET ${updates.join(', ')} WHERE id = ? AND userId = ?`,
        values
      );
    }

    res.json({
      success: true,
      message: '饮食记录更新成功'
    });

  } catch (error) {
    console.error('更新饮食记录失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 删除饮食记录
router.delete('/diet/:id', async (req, res) => {
  try {
    const userId = req.user.userId;
    const recordId = req.params.id;

    const [result] = await pool.query(
      'DELETE FROM taste_records WHERE id = ? AND userId = ?',
      [recordId, userId]
    );

    if (result.affectedRows === 0) {
      return res.status(404).json({
        success: false,
        message: '记录不存在'
      });
    }

    res.json({
      success: true,
      message: '饮食记录删除成功'
    });

  } catch (error) {
    console.error('删除饮食记录失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// ============================================
// 光照数据 API
// ============================================

// 获取光照记录列表
router.get('/light', [
  query('startDate').optional().isDate(),
  query('endDate').optional().isDate(),
  query('limit').optional().isInt({ min: 1, max: 100 })
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { startDate, endDate, limit = 30 } = req.query;

    let sql = 'SELECT * FROM light_records WHERE userId = ?';
    const params = [userId];

    if (startDate) {
      sql += ' AND date >= ?';
      params.push(startDate);
    }
    if (endDate) {
      sql += ' AND date <= ?';
      params.push(endDate);
    }

    sql += ' ORDER BY date DESC LIMIT ?';
    params.push(parseInt(limit));

    const [records] = await pool.query(sql, params);

    res.json({
      success: true,
      data: records
    });

  } catch (error) {
    console.error('获取光照记录失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 添加光照记录
router.post('/light', [
  body('date').isDate().withMessage('date 格式错误'),
  body('startTime').notEmpty().withMessage('startTime 不能为空'),
  body('endTime').notEmpty().withMessage('endTime 不能为空'),
  body('duration').isFloat({ min: 0, max: 24 }).withMessage('duration 范围0-24')
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { date, startTime, endTime, duration, lightType, note } = req.body;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    const [result] = await pool.query(
      `INSERT INTO light_records (userId, date, startTime, endTime, duration, lightType, note) 
       VALUES (?, ?, ?, ?, ?, ?, ?)`,
      [userId, date, startTime, endTime, duration, lightType || 'natural', note || null]
    );

    res.status(201).json({
      success: true,
      message: '光照记录添加成功',
      data: { id: result.insertId }
    });

  } catch (error) {
    console.error('添加光照记录失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 更新光照记录
router.put('/light/:id', async (req, res) => {
  try {
    const userId = req.user.userId;
    const recordId = req.params.id;
    const { startTime, endTime, duration, lightType, note } = req.body;

    const [records] = await pool.query(
      'SELECT id FROM light_records WHERE id = ? AND userId = ?',
      [recordId, userId]
    );

    if (records.length === 0) {
      return res.status(404).json({
        success: false,
        message: '记录不存在'
      });
    }

    const updates = [];
    const values = [];

    if (startTime !== undefined) {
      updates.push('startTime = ?');
      values.push(startTime);
    }
    if (endTime !== undefined) {
      updates.push('endTime = ?');
      values.push(endTime);
    }
    if (duration !== undefined) {
      updates.push('duration = ?');
      values.push(duration);
    }
    if (lightType !== undefined) {
      updates.push('lightType = ?');
      values.push(lightType);
    }
    if (note !== undefined) {
      updates.push('note = ?');
      values.push(note);
    }

    if (updates.length > 0) {
      values.push(recordId, userId);
      await pool.query(
        `UPDATE light_records SET ${updates.join(', ')} WHERE id = ? AND userId = ?`,
        values
      );
    }

    res.json({
      success: true,
      message: '光照记录更新成功'
    });

  } catch (error) {
    console.error('更新光照记录失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 删除光照记录
router.delete('/light/:id', async (req, res) => {
  try {
    const userId = req.user.userId;
    const recordId = req.params.id;

    const [result] = await pool.query(
      'DELETE FROM light_records WHERE id = ? AND userId = ?',
      [recordId, userId]
    );

    if (result.affectedRows === 0) {
      return res.status(404).json({
        success: false,
        message: '记录不存在'
      });
    }

    res.json({
      success: true,
      message: '光照记录删除成功'
    });

  } catch (error) {
    console.error('删除光照记录失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// ============================================
// 健康数据汇总 API
// ============================================

// 获取健康数据汇总（用于首页展示）
router.get('/summary', async (req, res) => {
  try {
    const userId = req.user.userId;
    const today = new Date().toISOString().split('T')[0];
    const weekAgo = new Date(Date.now() - 7 * 24 * 60 * 60 * 1000).toISOString().split('T')[0];

    // 今日步数
    const [todaySteps] = await pool.query(
      'SELECT steps FROM step_records WHERE userId = ? AND recordDate = ?',
      [userId, today]
    );

    // 本周平均睡眠
    const [weekSleep] = await pool.query(
      'SELECT AVG(duration) as avgDuration FROM sleep_records WHERE userId = ? AND date >= ?',
      [userId, weekAgo]
    );

    // 今日饮食卡路里
    const [todayCalories] = await pool.query(
      'SELECT SUM(calories) as total FROM taste_records WHERE userId = ? AND date = ?',
      [userId, today]
    );

    // 今日光照时长
    const [todayLight] = await pool.query(
      'SELECT SUM(duration) as total FROM light_records WHERE userId = ? AND date = ?',
      [userId, today]
    );

    res.json({
      success: true,
      data: {
        todaySteps: todaySteps[0]?.steps || 0,
        avgSleepDuration: weekSleep[0]?.avgDuration || 0,
        todayCalories: todayCalories[0]?.total || 0,
        todayLightDuration: todayLight[0]?.total || 0
      }
    });

  } catch (error) {
    console.error('获取健康数据汇总失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

module.exports = router;
