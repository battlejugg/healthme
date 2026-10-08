const express = require('express');
const { body, validationResult, query } = require('express-validator');
const { pool, getDb } = require('../database/pool');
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

let dailyTableReady = false;
async function ensureDailyTable() {
  if (dailyTableReady) return;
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
    await pool.query('ALTER TABLE daily_health_records ADD COLUMN teethBrushings INTEGER DEFAULT 0');
  }
  if (!colNames.has('dentalCleaning')) {
    await pool.query('ALTER TABLE daily_health_records ADD COLUMN dentalCleaning INTEGER DEFAULT 0');
  }
  dailyTableReady = true;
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

module.exports = router;
