const express = require('express');
const { body, validationResult, query } = require('express-validator');
const { pool } = require('../database/pool');
const { authenticateToken, requireAdmin } = require('../middleware/auth');

const router = express.Router();

// ============================================
// 模块管理 API（管理员）
// ============================================

// 获取所有模块列表
router.get('/', async (req, res) => {
  try {
    const { type, status } = req.query;

    let sql = 'SELECT * FROM modules WHERE 1=1';
    const params = [];

    if (type) {
      sql += ' AND moduleType = ?';
      params.push(type);
    }
    if (status !== undefined) {
      sql += ' AND status = ?';
      params.push(parseInt(status));
    }

    sql += ' ORDER BY installCount DESC, createdAt ASC';

    const [modules] = await pool.query(sql, params);

    res.json({
      success: true,
      data: modules
    });

  } catch (error) {
    console.error('获取模块列表失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 获取模块详情
router.get('/:id', async (req, res) => {
  try {
    const moduleId = req.params.id;

    const [modules] = await pool.query(
      'SELECT * FROM modules WHERE id = ?',
      [moduleId]
    );

    if (modules.length === 0) {
      return res.status(404).json({
        success: false,
        message: '模块不存在'
      });
    }

    res.json({
      success: true,
      data: modules[0]
    });

  } catch (error) {
    console.error('获取模块详情失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 创建新模块（管理员）
router.post('/', authenticateToken, requireAdmin, [
  body('moduleKey').trim().notEmpty().withMessage('moduleKey 不能为空'),
  body('moduleName').trim().notEmpty().withMessage('moduleName 不能为空'),
  body('moduleType').isIn(['health', 'game', 'tool', 'social']).withMessage('moduleType 无效')
], async (req, res) => {
  try {
    const { moduleKey, moduleName, moduleDesc, moduleIcon, moduleType, version, downloadUrl, packageName, minAppVersion, isOfficial } = req.body;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    // 检查 moduleKey 是否已存在
    const [existing] = await pool.query(
      'SELECT id FROM modules WHERE moduleKey = ?',
      [moduleKey]
    );

    if (existing.length > 0) {
      return res.status(400).json({
        success: false,
        message: 'moduleKey 已存在'
      });
    }

    const [result] = await pool.query(
      `INSERT INTO modules (moduleKey, moduleName, moduleDesc, moduleIcon, moduleType, version, downloadUrl, packageName, minAppVersion, isOfficial) 
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      [moduleKey, moduleName, moduleDesc || null, moduleIcon || '', moduleType, version || '1.0.0', downloadUrl || null, packageName || null, minAppVersion || '1.0.0', isOfficial !== undefined ? isOfficial : 1]
    );

    res.status(201).json({
      success: true,
      message: '模块创建成功',
      data: { id: result.insertId }
    });

  } catch (error) {
    console.error('创建模块失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 更新模块（管理员）
router.put('/:id', authenticateToken, requireAdmin, async (req, res) => {
  try {
    const moduleId = req.params.id;
    const { moduleName, moduleDesc, moduleIcon, moduleType, version, downloadUrl, packageName, minAppVersion, isOfficial, status } = req.body;

    const [existing] = await pool.query(
      'SELECT id FROM modules WHERE id = ?',
      [moduleId]
    );

    if (existing.length === 0) {
      return res.status(404).json({
        success: false,
        message: '模块不存在'
      });
    }

    const updates = [];
    const values = [];

    if (moduleName !== undefined) { updates.push('moduleName = ?'); values.push(moduleName); }
    if (moduleDesc !== undefined) { updates.push('moduleDesc = ?'); values.push(moduleDesc); }
    if (moduleIcon !== undefined) { updates.push('moduleIcon = ?'); values.push(moduleIcon); }
    if (moduleType !== undefined) { updates.push('moduleType = ?'); values.push(moduleType); }
    if (version !== undefined) { updates.push('version = ?'); values.push(version); }
    if (downloadUrl !== undefined) { updates.push('downloadUrl = ?'); values.push(downloadUrl); }
    if (packageName !== undefined) { updates.push('packageName = ?'); values.push(packageName); }
    if (minAppVersion !== undefined) { updates.push('minAppVersion = ?'); values.push(minAppVersion); }
    if (isOfficial !== undefined) { updates.push('isOfficial = ?'); values.push(isOfficial); }
    if (status !== undefined) { updates.push('status = ?'); values.push(status); }

    if (updates.length > 0) {
      values.push(moduleId);
      await pool.query(
        `UPDATE modules SET ${updates.join(', ')} WHERE id = ?`,
        values
      );
    }

    res.json({
      success: true,
      message: '模块更新成功'
    });

  } catch (error) {
    console.error('更新模块失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 删除模块（管理员）
router.delete('/:id', authenticateToken, requireAdmin, async (req, res) => {
  try {
    const moduleId = req.params.id;

    const [result] = await pool.query(
      'DELETE FROM modules WHERE id = ?',
      [moduleId]
    );

    if (result.affectedRows === 0) {
      return res.status(404).json({
        success: false,
        message: '模块不存在'
      });
    }

    res.json({
      success: true,
      message: '模块删除成功'
    });

  } catch (error) {
    console.error('删除模块失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// ============================================
// 用户模块安装 API
// ============================================

// 获取用户已安装模块
router.get('/installed', authenticateToken, async (req, res) => {
  try {
    const userId = req.user.userId;

    const [modules] = await pool.query(
      `SELECT m.*, um.installedAt, um.isEnabled
       FROM user_modules um
       JOIN modules m ON um.moduleId = m.id
       WHERE um.userId = ? AND m.status = 1
       ORDER BY um.installedAt DESC`,
      [userId]
    );

    res.json({
      success: true,
      data: modules
    });

  } catch (error) {
    console.error('获取已安装模块失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 安装模块
router.post('/:id/install', authenticateToken, async (req, res) => {
  try {
    const userId = req.user.userId;
    const moduleId = req.params.id;

    // 检查模块是否存在
    const [modules] = await pool.query(
      'SELECT id, status FROM modules WHERE id = ?',
      [moduleId]
    );

    if (modules.length === 0) {
      return res.status(404).json({
        success: false,
        message: '模块不存在'
      });
    }

    if (modules[0].status !== 1) {
      return res.status(400).json({
        success: false,
        message: '模块已下架'
      });
    }

    // 检查是否已安装
    const [existing] = await pool.query(
      'SELECT id FROM user_modules WHERE userId = ? AND moduleId = ?',
      [userId, moduleId]
    );

    if (existing.length > 0) {
      return res.status(400).json({
        success: false,
        message: '模块已安装'
      });
    }

    // 安装模块
    await pool.query(
      'INSERT INTO user_modules (userId, moduleId) VALUES (?, ?)',
      [userId, moduleId]
    );

    // 更新安装次数
    await pool.query(
      'UPDATE modules SET installCount = installCount + 1 WHERE id = ?',
      [moduleId]
    );

    res.status(201).json({
      success: true,
      message: '模块安装成功'
    });

  } catch (error) {
    console.error('安装模块失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 卸载模块
router.post('/:id/uninstall', authenticateToken, async (req, res) => {
  try {
    const userId = req.user.userId;
    const moduleId = req.params.id;

    const [result] = await pool.query(
      'DELETE FROM user_modules WHERE userId = ? AND moduleId = ?',
      [userId, moduleId]
    );

    if (result.affectedRows === 0) {
      return res.status(404).json({
        success: false,
        message: '模块未安装'
      });
    }

    // 更新安装次数
    await pool.query(
      'UPDATE modules SET installCount = MAX(0, installCount - 1) WHERE id = ?',
      [moduleId]
    );

    res.json({
      success: true,
      message: '模块卸载成功'
    });

  } catch (error) {
    console.error('卸载模块失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 启用/禁用模块
router.post('/:id/toggle', authenticateToken, async (req, res) => {
  try {
    const userId = req.user.userId;
    const moduleId = req.params.id;
    const { isEnabled } = req.body;

    if (typeof isEnabled !== 'boolean') {
      return res.status(400).json({
        success: false,
        message: 'isEnabled 必须是布尔值'
      });
    }

    const [result] = await pool.query(
      'UPDATE user_modules SET isEnabled = ? WHERE userId = ? AND moduleId = ?',
      [isEnabled ? 1 : 0, userId, moduleId]
    );

    if (result.affectedRows === 0) {
      return res.status(404).json({
        success: false,
        message: '模块未安装'
      });
    }

    res.json({
      success: true,
      message: isEnabled ? '模块已启用' : '模块已禁用'
    });

  } catch (error) {
    console.error('切换模块状态失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// ============================================
// 模块 API 路由注册
// ============================================

// 获取模块的 API 路由
router.get('/:id/routes', authenticateToken, requireAdmin, async (req, res) => {
  try {
    const moduleId = req.params.id;

    const [routes] = await pool.query(
      'SELECT * FROM module_routes WHERE moduleId = ? ORDER BY routePath',
      [moduleId]
    );

    res.json({
      success: true,
      data: routes
    });

  } catch (error) {
    console.error('获取模块路由失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

// 注册模块 API 路由
router.post('/:id/routes', authenticateToken, requireAdmin, [
  body('routePath').trim().notEmpty().withMessage('routePath 不能为空'),
  body('routeMethod').isIn(['GET', 'POST', 'PUT', 'DELETE']).withMessage('routeMethod 无效'),
  body('routeHandler').trim().notEmpty().withMessage('routeHandler 不能为空')
], async (req, res) => {
  try {
    const moduleId = req.params.id;
    const { routePath, routeMethod, routeHandler, requiresAuth } = req.body;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    const [result] = await pool.query(
      `INSERT INTO module_routes (moduleId, routePath, routeMethod, routeHandler, requiresAuth) 
       VALUES (?, ?, ?, ?, ?)`,
      [moduleId, routePath, routeMethod, routeHandler, requiresAuth !== undefined ? requiresAuth : 1]
    );

    res.status(201).json({
      success: true,
      message: '路由注册成功',
      data: { id: result.insertId }
    });

  } catch (error) {
    console.error('注册路由失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误'
    });
  }
});

module.exports = router;
