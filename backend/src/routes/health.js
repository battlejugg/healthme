const express = require('express');
const { body, validationResult, query } = require('express-validator');
const { pool, getDb } = require('../database/pool');
const { localTodayStr } = require('../utils/localDate');
const { authenticateToken } = require('../middleware/auth');
const { generateAdvice } = require('../services/healthAdvice');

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
    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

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
    const today = localTodayStr();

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
    const db = getDb();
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
    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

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
    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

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
    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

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
    const today = localTodayStr();
    const weekAgo = localTodayStr(new Date(Date.now() - 7 * 24 * 60 * 60 * 1000));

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

// ============================================
// 每日健康记录 API（App 本地 Room daily_health_records 的云端备份）
// 单向备份+恢复：本地是唯一录入源，这里只做 upsert 存储
// ============================================

const DAILY_FIELDS = [
  'waterGlasses', 'vegetableServings', 'fruitServings', 'exerciseMinutes',
  'sleepBeforeMidnight', 'sleepHours', 'breakfastEaten', 'sunExposureMinutes',
  'readingMinutes', 'cigarettesSmoked', 'alcoholDrinks', 'sugarIntake',
  'friedFoodServings', 'screenTimeHours', 'lateNightSnack', 'sedentaryHours',
  'teethBrushings', 'dentalCleaning',
  'totalScore', 'bonusScore', 'penaltyScore'
];
const BOOL_FIELDS = new Set(['sleepBeforeMidnight', 'breakfastEaten', 'lateNightSnack', 'dentalCleaning']);

// single-flight：并发请求共享同一次建表 Promise，避免冷启动并发初始化竞态
let dailyInitPromise = null;
async function initDailyTable() {
  await pool.query(`
    CREATE TABLE IF NOT EXISTS daily_health_records (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      userId INTEGER NOT NULL,
      date TEXT NOT NULL,
      waterGlasses INTEGER DEFAULT 0,
      vegetableServings INTEGER DEFAULT 0,
      fruitServings INTEGER DEFAULT 0,
      exerciseMinutes INTEGER DEFAULT 0,
      sleepBeforeMidnight INTEGER DEFAULT 0,
      sleepHours REAL DEFAULT 0,
      breakfastEaten INTEGER DEFAULT 0,
      sunExposureMinutes INTEGER DEFAULT 0,
      readingMinutes INTEGER DEFAULT 0,
      cigarettesSmoked INTEGER DEFAULT 0,
      alcoholDrinks INTEGER DEFAULT 0,
      sugarIntake INTEGER DEFAULT 0,
      friedFoodServings INTEGER DEFAULT 0,
      screenTimeHours REAL DEFAULT 0,
      lateNightSnack INTEGER DEFAULT 0,
      sedentaryHours INTEGER DEFAULT 0,
      teethBrushings INTEGER DEFAULT 0,
      dentalCleaning INTEGER DEFAULT 0,
      totalScore INTEGER DEFAULT 0,
      bonusScore INTEGER DEFAULT 0,
      penaltyScore INTEGER DEFAULT 0,
      updatedAt DATETIME DEFAULT CURRENT_TIMESTAMP,
      UNIQUE(userId, date),
      FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE
    )
  `);
  await pool.query(
    'CREATE INDEX IF NOT EXISTS idx_daily_health_user_date ON daily_health_records(userId, date)'
  );
  // 存量表懒加列（刷牙/洗牙）
  const cols = await pool.query(
    "SELECT name FROM pragma_table_info('daily_health_records')"
  );
  const colNames = new Set(cols[0].map((c) => c.name));
  if (!colNames.has('teethBrushings')) {
    try {
      await pool.query('ALTER TABLE daily_health_records ADD COLUMN teethBrushings INTEGER DEFAULT 0');
    } catch {
      // 跨进程并发：另一 worker 已补列，duplicate column 可安全忽略
    }
  }
  if (!colNames.has('dentalCleaning')) {
    try {
      await pool.query('ALTER TABLE daily_health_records ADD COLUMN dentalCleaning INTEGER DEFAULT 0');
    } catch {
      // 跨进程并发：另一 worker 已补列，duplicate column 可安全忽略
    }
  }
}

function ensureDailyTable() {
  if (!dailyInitPromise) {
    dailyInitPromise = initDailyTable().catch((err) => {
      dailyInitPromise = null; // 失败后允许下次请求重试
      throw err;
    });
  }
  return dailyInitPromise;
}

function normalizeDaily(r) {
  const out = {};
  for (const f of DAILY_FIELDS) {
    let v = r[f];
    if (v === undefined || v === null) v = 0;
    if (BOOL_FIELDS.has(f)) v = v ? 1 : 0;
    out[f] = v;
  }
  return out;
}

async function touchSyncLog(userId) {
  await pool.query(
    `INSERT INTO sync_logs (userId, dataType, lastSyncAt, syncVersion)
     VALUES (?, 'daily_health', datetime('now'), 1)
     ON CONFLICT(userId, dataType) DO UPDATE SET
       lastSyncAt = datetime('now'),
       syncVersion = syncVersion + 1`,
    [userId]
  );
}

const UPSERT_DAILY = `
  INSERT INTO daily_health_records (userId, date, ${DAILY_FIELDS.join(', ')})
  VALUES (?, ?, ${DAILY_FIELDS.map(() => '?').join(', ')})
  ON CONFLICT(userId, date) DO UPDATE SET
    ${DAILY_FIELDS.map((f) => `${f} = excluded.${f}`).join(',\n    ')},
    updatedAt = CURRENT_TIMESTAMP
`;

// 单条上传（保存即推）
router.post('/daily-records', [
  body('date').matches(/^\d{4}-\d{2}-\d{2}$/).withMessage('date 格式为 YYYY-MM-DD')
], async (req, res) => {
  try {
    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({ success: false, message: errors.array()[0].msg });
    }
    const userId = req.user.userId;
    await ensureDailyTable();
    const n = normalizeDaily(req.body);
    await pool.query(UPSERT_DAILY, [userId, req.body.date, ...DAILY_FIELDS.map((f) => n[f])]);
    await touchSyncLog(userId);
    res.json({ success: true, message: '健康记录同步成功' });
  } catch (error) {
    console.error('同步每日健康记录失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// 批量上传（手动全量备份）
router.post('/daily-records/batch', async (req, res) => {
  try {
    const userId = req.user.userId;
    const { records } = req.body;
    if (!Array.isArray(records) || records.length === 0) {
      return res.status(400).json({ success: false, message: 'records 必须是非空数组' });
    }
    if (records.length > 500) {
      return res.status(400).json({ success: false, message: '单次最多同步500条记录' });
    }
    for (const r of records) {
      if (!r || typeof r.date !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(r.date)) {
        return res.status(400).json({ success: false, message: '存在 date 格式非法的记录' });
      }
    }
    await ensureDailyTable();
    const stmt = getDb().prepare(UPSERT_DAILY);
    const insertMany = getDb().transaction((rows) => {
      for (const r of rows) {
        const n = normalizeDaily(r);
        stmt.run(userId, r.date, ...DAILY_FIELDS.map((f) => n[f]));
      }
    });
    insertMany(records);
    await touchSyncLog(userId);
    res.json({ success: true, data: { received: records.length } });
  } catch (error) {
    console.error('批量同步每日健康记录失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// 全量拉取（云端恢复）
router.get('/daily-records', [
  query('startDate').optional().matches(/^\d{4}-\d{2}-\d{2}$/),
  query('endDate').optional().matches(/^\d{4}-\d{2}-\d{2}$/)
], async (req, res) => {
  try {
    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    const userId = req.user.userId;
    await ensureDailyTable();
    let sql = 'SELECT * FROM daily_health_records WHERE userId = ?';
    const params = [userId];
    if (req.query.startDate) {
      sql += ' AND date >= ?';
      params.push(req.query.startDate);
    }
    if (req.query.endDate) {
      sql += ' AND date <= ?';
      params.push(req.query.endDate);
    }
    sql += ' ORDER BY date ASC LIMIT 1000';
    const [records] = await pool.query(sql, params);
    res.json({ success: true, data: records });
  } catch (error) {
    console.error('获取每日健康记录失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// 云端备份概况
router.get('/daily-records/stats', async (req, res) => {
  try {
    const userId = req.user.userId;
    await ensureDailyTable();
    const [[stat]] = await pool.query(
      'SELECT COUNT(*) AS count, MAX(date) AS latestDate FROM daily_health_records WHERE userId = ?',
      [userId]
    );
    const [logs] = await pool.query(
      "SELECT lastSyncAt FROM sync_logs WHERE userId = ? AND dataType = 'daily_health'",
      [userId]
    );
    res.json({
      success: true,
      data: {
        count: stat?.count || 0,
        latestDate: stat?.latestDate || null,
        lastSyncAt: logs[0]?.lastSyncAt || null
      }
    });
  } catch (error) {
    console.error('获取健康备份概况失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// ============================================
// AI 健康建议 API
// ============================================

// 根据近 N 天健康数据摘要生成 AI 健康建议（LLM 优先，规则兜底）
router.post('/advice', [
  body('summary').isObject().withMessage('summary 必须是对象'),
  body('summary.days').isInt({ min: 1, max: 90 }).withMessage('summary.days 范围1-90'),
  body('summary.avgVegetableServings').isFloat().withMessage('summary.avgVegetableServings 必须为数值'),
  body('summary.avgFruitServings').isFloat().withMessage('summary.avgFruitServings 必须为数值'),
  body('summary.avgWaterGlasses').isFloat().withMessage('summary.avgWaterGlasses 必须为数值'),
  body('summary.breakfastRate').isFloat({ min: 0, max: 1 }).withMessage('summary.breakfastRate 范围0-1'),
  body('summary.avgSugarIntake').isFloat().withMessage('summary.avgSugarIntake 必须为数值'),
  body('summary.avgFriedFoodServings').isFloat().withMessage('summary.avgFriedFoodServings 必须为数值'),
  body('summary.lateNightSnackRate').isFloat({ min: 0, max: 1 }).withMessage('summary.lateNightSnackRate 范围0-1'),
  body('summary.avgSunExposureMinutes').isFloat().withMessage('summary.avgSunExposureMinutes 必须为数值'),
  body('summary.avgSleepHours').isFloat().withMessage('summary.avgSleepHours 必须为数值'),
  body('summary.avgExerciseMinutes').isFloat().withMessage('summary.avgExerciseMinutes 必须为数值'),
  body('summary.avgScore').isFloat().withMessage('summary.avgScore 必须为数值'),
  body('summary.bmi').optional().isFloat().withMessage('summary.bmi 必须为数值'),
  body('summary.age').optional().isInt({ min: 0, max: 150 }).withMessage('summary.age 范围0-150'),
  body('summary.gender').optional().isString().withMessage('summary.gender 必须为字符串')
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { summary } = req.body;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    // 付费门控：查用户 isPaidUser，免费用户仅规则引擎（LLM 有 API 成本）
    const [userRows] = await pool.query(
      'SELECT isPaidUser FROM users WHERE id = ?',
      [userId]
    );
    const isPaidUser = userRows.length > 0 && userRows[0].isPaidUser === 1;

    const result = await generateAdvice(summary, userId, isPaidUser);

    res.json({
      success: true,
      data: {
        advice: result.advice,
        source: result.source,
        isPaidUser,
        generatedAt: new Date().toISOString()
      }
    });

  } catch (error) {
    // 限流错误
    if (error.status === 429) {
      return res.status(429).json({
        success: false,
        message: error.message
      });
    }
    console.error('生成健康建议失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// ============================================
// 心理健康——情绪记录 API
// ============================================

// 懒建表：老库（schema.sql 仅 DB_INIT=1 全量执行）首次访问时补建 mood_records
let moodTableEnsured = false;
async function ensureMoodTable() {
  if (moodTableEnsured) return;
  await pool.query(`
    CREATE TABLE IF NOT EXISTS mood_records (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      userId INTEGER NOT NULL,
      date DATE NOT NULL,
      timestamp INTEGER NOT NULL,
      mood INTEGER NOT NULL,
      note TEXT DEFAULT '',
      tags TEXT DEFAULT '',
      createdAt DATETIME DEFAULT CURRENT_TIMESTAMP
    )`);
  await pool.query('CREATE INDEX IF NOT EXISTS idx_mood_records_userId ON mood_records(userId)');
  await pool.query('CREATE INDEX IF NOT EXISTS idx_mood_records_date ON mood_records(date)');
  moodTableEnsured = true;
}

// 获取情绪记录列表
router.get('/mental/moods', [
  query('startDate').optional().isDate().withMessage('startDate 格式错误'),
  query('endDate').optional().isDate().withMessage('endDate 格式错误'),
  query('limit').optional().isInt({ min: 1, max: 100 }).withMessage('limit 范围1-100')
], async (req, res) => {
  try {
    await ensureMoodTable();
    const userId = req.user.userId;
    const { startDate, endDate, limit = 30 } = req.query;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({ success: false, message: errors.array()[0].msg });
    }

    let sql = 'SELECT id, date, timestamp, mood, note, tags FROM mood_records WHERE userId = ?';
    const params = [userId];
    if (startDate) { sql += ' AND date >= ?'; params.push(startDate); }
    if (endDate) { sql += ' AND date <= ?'; params.push(endDate); }
    sql += ' ORDER BY timestamp DESC LIMIT ?';
    params.push(parseInt(limit));

    const [records] = await pool.query(sql, params);
    res.json({ success: true, data: records });
  } catch (error) {
    console.error('获取情绪记录失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// 添加情绪记录
router.post('/mental/mood', [
  body('date').isDate().withMessage('date 格式错误'),
  body('mood').isInt({ min: 1, max: 5 }).withMessage('mood 范围1-5'),
  body('note').optional().isString().isLength({ max: 500 }).withMessage('note 最多500字'),
  body('tags').optional().isString().isLength({ max: 200 }).withMessage('tags 最多200字')
], async (req, res) => {
  try {
    await ensureMoodTable();
    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({ success: false, message: errors.array()[0].msg });
    }

    const userId = req.user.userId;
    const { date, mood, note, tags, timestamp } = req.body;
    // 客户端可传自己的 timestamp（用于离线写入后双向同步按时间戳去重）；缺省用服务器时间
    const ts = Number.isFinite(parseInt(timestamp, 10)) && parseInt(timestamp, 10) > 0
      ? parseInt(timestamp, 10)
      : Date.now();

    // 幂等：同一 (userId, timestamp) 视为同一条记录，重复推送直接返回原 id，避免同步补传产生重复
    const [existing] = await pool.query(
      'SELECT id FROM mood_records WHERE userId = ? AND timestamp = ? LIMIT 1',
      [userId, ts]
    );
    if (existing.length > 0) {
      return res.status(200).json({
        success: true,
        message: '情绪记录已存在',
        data: { id: existing[0].id }
      });
    }

    const [result] = await pool.query(
      'INSERT INTO mood_records (userId, date, timestamp, mood, note, tags) VALUES (?, ?, ?, ?, ?, ?)',
      [userId, date, ts, parseInt(mood), note || '', tags || '']
    );

    res.status(201).json({
      success: true,
      message: '情绪记录添加成功',
      data: { id: result.insertId }
    });
  } catch (error) {
    console.error('添加情绪记录失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// 情绪概览：近 N 天平均心情与记录数
router.get('/mental/summary', [
  query('days').optional().isInt({ min: 1, max: 365 }).withMessage('days 范围1-365')
], async (req, res) => {
  try {
    await ensureMoodTable();
    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({ success: false, message: errors.array()[0].msg });
    }

    const userId = req.user.userId;
    const days = parseInt(req.query.days || 7);
    const since = localTodayStr(new Date(Date.now() - (days - 1) * 86400000));

    const [rows] = await pool.query(
      'SELECT COUNT(*) AS count, AVG(mood) AS avgMood FROM mood_records WHERE userId = ? AND date >= ?',
      [userId, since]
    );
    const [totalRows] = await pool.query(
      'SELECT COUNT(*) AS total FROM mood_records WHERE userId = ?',
      [userId]
    );

    res.json({
      success: true,
      data: {
        days,
        sinceDate: since,
        count: rows[0].count,
        avgMood: rows[0].avgMood != null ? Math.round(rows[0].avgMood * 100) / 100 : null,
        total: totalRows[0].total
      }
    });
  } catch (error) {
    console.error('获取情绪概览失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

// 删除情绪记录（仅本人）
router.delete('/mental/mood/:id', async (req, res) => {
  try {
    await ensureMoodTable();
    const userId = req.user.userId;
    const recordId = req.params.id;

    const [records] = await pool.query(
      'SELECT id FROM mood_records WHERE id = ? AND userId = ?',
      [recordId, userId]
    );
    if (records.length === 0) {
      return res.status(404).json({ success: false, message: '记录不存在' });
    }

    await pool.query('DELETE FROM mood_records WHERE id = ? AND userId = ?', [recordId, userId]);
    res.json({ success: true, message: '删除成功' });
  } catch (error) {
    console.error('删除情绪记录失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
  }
});

module.exports = router;
