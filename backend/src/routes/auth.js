const express = require('express');
const bcrypt = require('bcryptjs');
const jwt = require('jsonwebtoken');
const { body, validationResult } = require('express-validator');
const { pool } = require('../database/pool');
const { authenticateToken } = require('../middleware/auth');
const { sendCode, verifyAndConsume } = require('../services/verificationCodeService');

const router = express.Router();

// 发送手机验证码（注册 / 找回密码）
// 开发模式：验证码只写入服务端日志，不通过响应返回
router.post('/send-code', [
  body('phone').matches(/^1[3-9]\d{9}$/).withMessage('请输入有效的手机号'),
  body('purpose').isIn(['register', 'forgot_password']).withMessage('无效的验证码用途')
], async (req, res) => {
  try {
    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({ success: false, message: errors.array()[0].msg });
    }

    const { phone, purpose } = req.body;
    const ip = (req.headers['x-forwarded-for'] || req.ip || '').split(',')[0].trim();
    const result = await sendCode(phone, purpose, ip);

    return res.status(result.ok ? 200 : 429).json({
      success: result.ok,
      message: result.message
    });
  } catch (error) {
    console.error('发送验证码失败:', error);
    res.status(500).json({ success: false, message: '服务器错误，请稍后重试' });
  }
});

// 用户注册（必须携带通过校验的手机验证码）
router.post('/register', [
  body('phone')
    .matches(/^1[3-9]\d{9}$/)
    .withMessage('请输入有效的手机号'),
  body('password')
    .isLength({ min: 6 })
    .withMessage('密码至少6位'),
  body('nickname')
    .trim()
    .isLength({ min: 1, max: 50 })
    .withMessage('昵称不能为空'),
  body('code')
    .matches(/^\d{6}$/)
    .withMessage('请输入6位手机验证码')
], async (req, res) => {
  try {
    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    const { phone, password, nickname, gender, birthDate, securityQuestion, securityAnswer, code } = req.body;

    // 服务端权威校验：手机号与验证码一一对应，一次性消费
    const codeResult = await verifyAndConsume(phone, 'register', code);
    if (!codeResult.ok) {
      return res.status(400).json({ success: false, message: codeResult.message });
    }

    // 检查手机号是否已注册
    const [existingUsers] = await pool.query(
      'SELECT id FROM users WHERE phone = ?',
      [phone]
    );

    if (existingUsers.length > 0) {
      return res.status(400).json({
        success: false,
        message: '该手机号已注册'
      });
    }

    // 密码加密
    const hashedPassword = await bcrypt.hash(password, 10);

    // 插入用户
    const [result] = await pool.query(
      `INSERT INTO users (phone, password, nickname, gender, birthDate, securityQuestion, securityAnswer) 
       VALUES (?, ?, ?, ?, ?, ?, ?)`,
      [phone, hashedPassword, nickname, gender || 0, birthDate || null, securityQuestion || '', securityAnswer || '']
    );

    const userId = result.insertId;

    // 创建用户详细信息
    await pool.query(
      'INSERT INTO user_info (userId) VALUES (?)',
      [userId]
    );

    // 生成 JWT token
    const token = jwt.sign(
      { userId, phone, nickname, isAdmin: false },
      process.env.JWT_SECRET,
      { expiresIn: process.env.JWT_EXPIRES_IN || '7d' }
    );

    // 更新最后登录时间
    await pool.query(
      "UPDATE users SET lastLoginAt = datetime('now') WHERE id = ?",
      [userId]
    );

    res.status(201).json({
      success: true,
      message: '注册成功',
      data: {
        token,
        user: {
          id: userId,
          phone,
          nickname,
          gender: gender || 0,
          birthDate: birthDate || null,
          avatarUrl: '',
          bio: ''
        }
      }
    });

  } catch (error) {
    console.error('注册失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误，请稍后重试'
    });
  }
});

// 用户登录
router.post('/login', [
  body('phone')
    .matches(/^1[3-9]\d{9}$/)
    .withMessage('请输入有效的手机号'),
  body('password')
    .notEmpty()
    .withMessage('请输入密码')
], async (req, res) => {
  try {
    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    const { phone, password } = req.body;

    // 查找用户
    const [users] = await pool.query(
      'SELECT id, phone, password, nickname, gender, birthDate, avatarUrl, bio, isAdmin, isRestricted FROM users WHERE phone = ?',
      [phone]
    );

    if (users.length === 0) {
      return res.status(401).json({
        success: false,
        message: '手机号或密码错误'
      });
    }

    const user = users[0];

    // 验证密码
    const isPasswordValid = await bcrypt.compare(password, user.password);
    if (!isPasswordValid) {
      return res.status(401).json({
        success: false,
        message: '手机号或密码错误'
      });
    }

    // 检查账号是否受限
    if (user.isRestricted) {
      return res.status(403).json({
        success: false,
        message: '账号已被限制使用'
      });
    }

    // 生成 JWT token
    const token = jwt.sign(
      { 
        userId: user.id, 
        phone: user.phone, 
        nickname: user.nickname,
        isAdmin: user.isAdmin === 1 
      },
      process.env.JWT_SECRET,
      { expiresIn: process.env.JWT_EXPIRES_IN || '7d' }
    );

    // 更新最后登录时间
    await pool.query(
      "UPDATE users SET lastLoginAt = datetime('now') WHERE id = ?",
      [user.id]
    );

    res.json({
      success: true,
      message: '登录成功',
      data: {
        token,
        user: {
          id: user.id,
          phone: user.phone,
          nickname: user.nickname,
          gender: user.gender,
          birthDate: user.birthDate,
          avatarUrl: user.avatarUrl,
          bio: user.bio,
          isAdmin: user.isAdmin === 1
        }
      }
    });

  } catch (error) {
    console.error('登录失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误，请稍后重试'
    });
  }
});

// 找回密码：凭手机验证码重置登录密码
router.post('/reset-password', [
  body('phone').matches(/^1[3-9]\d{9}$/).withMessage('请输入有效的手机号'),
  body('code').matches(/^\d{6}$/).withMessage('请输入6位手机验证码'),
  body('newPassword').isLength({ min: 6 }).withMessage('新密码至少6位')
], async (req, res) => {
  try {
    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({ success: false, message: errors.array()[0].msg });
    }

    const { phone, code, newPassword } = req.body;

    const codeResult = await verifyAndConsume(phone, 'forgot_password', code);
    if (!codeResult.ok) {
      return res.status(400).json({ success: false, message: codeResult.message });
    }

    const [users] = await pool.query('SELECT id FROM users WHERE phone = ?', [phone]);
    if (users.length === 0) {
      return res.status(404).json({ success: false, message: '该手机号未注册' });
    }

    const hashedPassword = await bcrypt.hash(newPassword, 10);
    await pool.query('UPDATE users SET password = ? WHERE id = ?', [hashedPassword, users[0].id]);

    res.json({ success: true, message: '密码重置成功' });
  } catch (error) {
    console.error('重置密码失败:', error);
    res.status(500).json({ success: false, message: '服务器错误，请稍后重试' });
  }
});

// 获取当前用户信息
router.get('/me', authenticateToken, async (req, res) => {
  try {
    const userId = req.user.userId;

    const [users] = await pool.query(
      `SELECT u.id, u.phone, u.nickname, u.gender, u.birthDate, u.avatarUrl, u.bio, 
              u.isAdmin, u.isPaidUser, u.createdAt,
              ui.height, ui.weight, ui.targetSteps, ui.targetSleep, ui.targetCalories, 
              ui.targetWater, ui.city, ui.province
       FROM users u
       LEFT JOIN user_info ui ON u.id = ui.userId
       WHERE u.id = ?`,
      [userId]
    );

    if (users.length === 0) {
      return res.status(404).json({
        success: false,
        message: '用户不存在'
      });
    }

    const user = users[0];

    res.json({
      success: true,
      data: {
        id: user.id,
        phone: user.phone,
        nickname: user.nickname,
        gender: user.gender,
        birthDate: user.birthDate,
        avatarUrl: user.avatarUrl,
        bio: user.bio,
        isAdmin: user.isAdmin === 1,
        isPaidUser: user.isPaidUser === 1,
        createdAt: user.createdAt,
        profile: {
          height: user.height,
          weight: user.weight,
          targetSteps: user.targetSteps,
          targetSleep: user.targetSleep,
          targetCalories: user.targetCalories,
          targetWater: user.targetWater,
          city: user.city,
          province: user.province
        }
      }
    });

  } catch (error) {
    console.error('获取用户信息失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误，请稍后重试'
    });
  }
});

// 修改密码
router.put('/password', authenticateToken, [
  body('currentPassword').notEmpty().withMessage('请输入当前密码'),
  body('newPassword').isLength({ min: 6 }).withMessage('新密码至少 6 位')
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { currentPassword, newPassword } = req.body;

    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

    // 获取用户当前密码
    const [users] = await pool.query(
      'SELECT password FROM users WHERE id = ?',
      [userId]
    );

    if (users.length === 0) {
      return res.status(404).json({
        success: false,
        message: '用户不存在'
      });
    }

    // 验证当前密码
    const isPasswordValid = await bcrypt.compare(currentPassword, users[0].password);
    if (!isPasswordValid) {
      return res.status(401).json({
        success: false,
        message: '当前密码错误'
      });
    }

    // 加密新密码
    const hashedPassword = await bcrypt.hash(newPassword, 10);

    // 更新密码
    await pool.query(
      'UPDATE users SET password = ? WHERE id = ?',
      [hashedPassword, userId]
    );

    res.json({
      success: true,
      message: '密码修改成功'
    });

  } catch (error) {
    console.error('修改密码失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误，请稍后重试'
    });
  }
});

// 更新用户信息
router.put('/me', authenticateToken, [
  body('nickname')
    .optional()
    .trim()
    .isLength({ min: 1, max: 50 })
    .withMessage('昵称长度1-50字符'),
  body('bio')
    .optional()
    .isLength({ max: 200 })
    .withMessage('个性签名最多200字符')
], async (req, res) => {
  try {
    const userId = req.user.userId;
    const { nickname, gender, birthDate, avatarUrl, bio, height, weight, targetSteps, targetSleep, targetCalories, targetWater, city, province } = req.body;

    // 更新用户基本信息
    if (nickname || gender !== undefined || birthDate !== undefined || avatarUrl !== undefined || bio !== undefined) {
      const updates = [];
      const values = [];

      if (nickname !== undefined) {
        updates.push('nickname = ?');
        values.push(nickname);
      }
      if (gender !== undefined) {
        updates.push('gender = ?');
        values.push(gender);
      }
      if (birthDate !== undefined) {
        updates.push('birthDate = ?');
        values.push(birthDate);
      }
      if (avatarUrl !== undefined) {
        updates.push('avatarUrl = ?');
        values.push(avatarUrl);
      }
      if (bio !== undefined) {
        updates.push('bio = ?');
        values.push(bio);
      }

      if (updates.length > 0) {
        values.push(userId);
        await pool.query(
          `UPDATE users SET ${updates.join(', ')} WHERE id = ?`,
          values
        );
      }
    }

    // 更新用户详细信息
    const profileUpdates = [];
    const profileValues = [];

    if (height !== undefined) {
      profileUpdates.push('height = ?');
      profileValues.push(height);
    }
    if (weight !== undefined) {
      profileUpdates.push('weight = ?');
      profileValues.push(weight);
    }
    if (targetSteps !== undefined) {
      profileUpdates.push('targetSteps = ?');
      profileValues.push(targetSteps);
    }
    if (targetSleep !== undefined) {
      profileUpdates.push('targetSleep = ?');
      profileValues.push(targetSleep);
    }
    if (targetCalories !== undefined) {
      profileUpdates.push('targetCalories = ?');
      profileValues.push(targetCalories);
    }
    if (targetWater !== undefined) {
      profileUpdates.push('targetWater = ?');
      profileValues.push(targetWater);
    }
    if (city !== undefined) {
      profileUpdates.push('city = ?');
      profileValues.push(city);
    }
    if (province !== undefined) {
      profileUpdates.push('province = ?');
      profileValues.push(province);
    }

    if (profileUpdates.length > 0) {
      // 检查是否存在 user_info 记录
      const [existingInfo] = await pool.query(
        'SELECT id FROM user_info WHERE userId = ?',
        [userId]
      );

      if (existingInfo.length === 0) {
        // 创建新记录
        await pool.query(
          'INSERT INTO user_info (userId) VALUES (?)',
          [userId]
        );
      }

      profileValues.push(userId);
      await pool.query(
        `UPDATE user_info SET ${profileUpdates.join(', ')} WHERE userId = ?`,
        profileValues
      );
    }

    res.json({
      success: true,
      message: '更新成功'
    });

  } catch (error) {
    console.error('更新用户信息失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误，请稍后重试'
    });
  }
});

module.exports = router;
