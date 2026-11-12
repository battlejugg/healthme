const express = require('express');
const bcrypt = require('bcryptjs');
const jwt = require('jsonwebtoken');
const { body, validationResult } = require('express-validator');
const { pool, getDb } = require('../database/pool');
const { authenticateToken } = require('../middleware/auth');
const { sendCode, verifyAndConsume } = require('../services/verificationCodeService');
const {
  assessRegistration,
  logRegistration,
  addBan,
  addDeviceBan,
  checkLoginLock,
  recordLoginFailure,
  clearLoginFailure,
} = require('../services/securityService');
const {
  createCaptcha,
  verifyAndConsumeCaptcha,
  captchaRequiredFor,
} = require('../services/captchaService');
const { issueTicket } = require('../services/wsTicketService');
const cfg = require('../config/riskConfig');
const crypto = require('crypto');
const {
  ensureTables,
  revokeJti,
  revokeAllForUser,
  recordLogin,
  pruneExpired,
} = require('../services/sessionService');

const router = express.Router();

// 统一取客户端 IP：依赖 app.js 的 trust proxy 设置，req.ip 即代理链
// 解析出的真实客户端；不得直接取 XFF 首段（可被客户端伪造）
function clientIp(req) {
  return String(req.ip || '').replace(/^::ffff:/, '');
}

// Phase 2：客户端能力声明（决定是否强制图形码）
function clientCaps(req) {
  return String(req.headers['x-client-caps'] || '');
}

// Phase 2：设备指纹（格式校验，拒绝伪造垃圾值；旧版 App 不带则为空）
function deviceIdOf(req) {
  const v = String(req.headers['x-device-id'] || '').trim();
  return /^[0-9a-f]{16,64}$/i.test(v) ? v.toLowerCase() : '';
}

// 获取图形人机验证码（Phase 2）
// 答案只存服务端，响应仅返回 captchaId 与 base64 PNG
router.get('/captcha', async (req, res) => {
  try {
    const result = await createCaptcha({
      ip: clientIp(req),
      deviceId: deviceIdOf(req),
    });
    if (!result.ok) {
      return res.status(429).json({ success: false, message: result.message });
    }
    return res.json({
      success: true,
      data: { captchaId: result.captchaId, pngBase64: result.pngBase64 },
    });
  } catch (error) {
    console.error('生成图形验证码失败:', error);
    res.status(500).json({ success: false, message: '服务器错误，请稍后重试' });
  }
});

// 发送手机验证码（注册 / 找回密码）
// 开发模式：验证码只写入服务端日志，不通过响应返回
// Phase 2：声明 captcha 能力的客户端必须先通过图形人机验证码（CAPTCHA_ENFORCE 三态）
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
    const ip = clientIp(req);
    const deviceId = deviceIdOf(req);

    if (captchaRequiredFor(clientCaps(req))) {
      const cap = await verifyAndConsumeCaptcha({
        captchaId: req.body.captchaId,
        code: req.body.captchaCode,
        ip,
        deviceId,
      });
      if (!cap.ok) {
        return res.status(400).json({ success: false, message: cap.message });
      }
    }

    const result = await sendCode(phone, purpose, ip, deviceId);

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

    // ── 注册风控：设备拉黑 / 号段情报 / 行为时序 / 蜜罐 / 客户端特征 / 速度 ──
    const ip = clientIp(req);
    const ua = String(req.headers['user-agent'] || '').slice(0, 200);
    const deviceId = deviceIdOf(req);
    const risk = await assessRegistration({
      phone,
      ip,
      ua,
      body: req.body,
      sentAt: codeResult.meta ? codeResult.meta.sentAt : null,
      deviceId,
    });
    await logRegistration({
      phone,
      ip,
      ua,
      flags: risk.reasons.join(','),
      outcome: risk.level === 'blocked' ? 'blocked' : (risk.level === 'restricted' ? 'restricted' : 'ok'),
      deviceId,
    });

    if (risk.level === 'blocked') {
      await addBan(ip, risk.reasons.join(','), cfg.IP_BAN_TTL_MS);
      // Phase 2：设备维度命中时永久拉黑（换 IP 也无效）；
      // banned_ip 单独命中不拉设备，避免 NAT 出口误伤同网络用户
      if (deviceId && risk.reasons.some((r) => r !== 'banned_ip' && r !== 'bad_ua')) {
        await addDeviceBan(deviceId, risk.reasons.join(','), cfg.DEVICE_BAN_TTL_MS);
      }
      return res.status(403).json({
        success: false,
        message: '检测到异常注册行为，请稍后重试或联系客服'
      });
    }
    const isRestricted = risk.level === 'restricted' ? 1 : 0;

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
    // 密保答案同样只存哈希，禁止明文入库
    const hashedSecurityAnswer = securityAnswer ? await bcrypt.hash(String(securityAnswer), 10) : '';

    // 插入用户（虚拟运营商号段建号即置受限标记）。
    // users + user_info + lastLoginAt 必须同事务：任一失败整体回滚，
    // 否则会留下无 user_info 的孤儿账号；phone UNIQUE 撞库返回 409 而非 500
    const db = getDb();
    let userId;
    try {
      db.transaction(() => {
        const info = db.prepare(
          `INSERT INTO users (phone, password, nickname, gender, birthDate, securityQuestion, securityAnswer, isRestricted) 
           VALUES (?, ?, ?, ?, ?, ?, ?, ?)`
        ).run(phone, hashedPassword, nickname, gender || 0, birthDate || null, securityQuestion || '', hashedSecurityAnswer, isRestricted);
        userId = Number(info.lastInsertRowid);
        db.prepare('INSERT INTO user_info (userId) VALUES (?)').run(userId);
        db.prepare("UPDATE users SET lastLoginAt = datetime('now') WHERE id = ?").run(userId);
      }).immediate();
    } catch (e) {
      if (String(e.message).includes('UNIQUE')) {
        return res.status(409).json({ success: false, message: '该手机号已注册' });
      }
      throw e;
    }

    // 生成 JWT token（注册即自动登录：同样签发 jti 并记录设备，使会话可被撤销）
    const jti = crypto.randomUUID();
    const token = jwt.sign(
      { userId, phone, nickname, isAdmin: false, jti },
      process.env.JWT_SECRET,
      { expiresIn: process.env.JWT_EXPIRES_IN || '7d' }
    );

    await ensureTables();
    await recordLogin({
      userId,
      deviceId: deviceIdOf(req),
      deviceName: String(req.body.deviceName || '').trim().slice(0, 60),
      ip,
      jti,
      // 按 token 实际签发 exp 记录，避免与 JWT_EXPIRES_IN 配置脱钩
      tokenExpiresAt: jwt.decode(token).exp * 1000
    });
    pruneExpired().catch(() => {});

    res.status(201).json({
      success: true,
      message: isRestricted
        ? '注册成功，该号码为虚拟运营商号段，部分功能需实名申诉后开放'
        : '注册成功',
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

    // 登录防爆破：单账号 / 单 IP 失败次数锁定
    const ip = clientIp(req);
    const lock = await checkLoginLock(phone, ip);
    if (lock.locked) {
      return res.status(429).json({
        success: false,
        message: `尝试过于频繁，请 ${Math.ceil(lock.waitMs / 60000)} 分钟后重试`
      });
    }

    // 查找用户（先确保会话表与 users.isDeleted 列就绪——存量库需懒 ALTER）
    await ensureTables();
    const [users] = await pool.query(
      'SELECT id, phone, password, nickname, gender, birthDate, avatarUrl, bio, isAdmin, isRestricted, isDeleted, isPaidUser FROM users WHERE phone = ?',
      [phone]
    );

    if (users.length === 0) {
      await recordLoginFailure(phone, ip);
      return res.status(401).json({
        success: false,
        message: '手机号或密码错误'
      });
    }

    const user = users[0];

    // 验证密码
    const isPasswordValid = await bcrypt.compare(password, user.password);
    if (!isPasswordValid) {
      await recordLoginFailure(phone, ip);
      return res.status(401).json({
        success: false,
        message: '手机号或密码错误'
      });
    }

    // 已注销账号：与密码错误同文案，不泄露注销状态
    if (user.isDeleted === 1) {
      await recordLoginFailure(phone, ip);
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

    // 生成 JWT token（jti 用于会话撤销：踢出设备/改密/注销后旧 token 立即失效）
    const jti = crypto.randomUUID();
    const token = jwt.sign(
      { 
        userId: user.id, 
        phone: user.phone, 
        nickname: user.nickname,
        isAdmin: user.isAdmin === 1,
        jti
      },
      process.env.JWT_SECRET,
      { expiresIn: process.env.JWT_EXPIRES_IN || '7d' }
    );

    // 记录登录设备（账号安全中心）+ 清理过期黑名单
    await ensureTables();
    await recordLogin({
      userId: user.id,
      deviceId: deviceIdOf(req),
      deviceName: String(req.body.deviceName || '').trim().slice(0, 60),
      ip,
      jti,
      // 按 token 实际签发 exp 记录，避免与 JWT_EXPIRES_IN 配置脱钩
      tokenExpiresAt: jwt.decode(token).exp * 1000
    });
    pruneExpired().catch(() => {});

    // 更新最后登录时间
    await pool.query(
      "UPDATE users SET lastLoginAt = datetime('now') WHERE id = ?",
      [user.id]
    );

    // 登录成功，清除该账号失败计数
    await clearLoginFailure(phone);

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
          isAdmin: user.isAdmin === 1,
          isPaidUser: user.isPaidUser === 1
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

    await ensureTables();
    const [users] = await pool.query('SELECT id, isDeleted FROM users WHERE phone = ?', [phone]);
    if (users.length === 0 || users[0].isDeleted === 1) {
      return res.status(404).json({ success: false, message: '账号不存在或已注销' });
    }

    const hashedPassword = await bcrypt.hash(newPassword, 10);
    await pool.query('UPDATE users SET password = ? WHERE id = ?', [hashedPassword, users[0].id]);

    // 密码已变更：撤销该账号全部会话（含盗号者持有的旧 token），全部设备需重新登录
    await revokeAllForUser(users[0].id);

    res.json({ success: true, message: '密码重置成功，请使用新密码重新登录' });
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

// 修改密码（成功后撤销该账号全部会话，含当前设备，App 需清 token 回登录页）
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

    // 防爆破：持 token 者暴力试当前密码同样受 login_fails 滑动窗口约束
    const ip = clientIp(req);
    const lockKey = `uid:${userId}`;
    const lock = await checkLoginLock(lockKey, '');
    if (lock.locked) {
      return res.status(429).json({
        success: false,
        message: `尝试过于频繁，请 ${Math.ceil(lock.waitMs / 60000)} 分钟后重试`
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
      await recordLoginFailure(lockKey, ip);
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

    // 密码已变更：撤销全部会话（旧 token 立即失效）
    await ensureTables();
    await revokeAllForUser(userId);
    await clearLoginFailure(lockKey);

    res.json({
      success: true,
      message: '密码修改成功，请重新登录'
    });

  } catch (error) {
    console.error('修改密码失败:', error);
    res.status(500).json({
      success: false,
      message: '服务器错误，请稍后重试'
    });
  }
});

// ── 账号安全中心：会话管理 ──────────────────────────────────

// 退出登录：撤销当前会话的 jti（幂等，恒成功）
router.post('/logout', authenticateToken, async (req, res) => {
  try {
    if (req.user.jti) {
      await ensureTables();
      await revokeJti(req.user.jti, req.user.userId, Date.now() + 7 * 24 * 3600 * 1000);
    }
    res.json({ success: true, message: '已退出登录' });
  } catch (error) {
    console.error('退出登录失败:', error);
    res.status(500).json({ success: false, message: '服务器错误，请稍后重试' });
  }
});

// 登录设备列表（当前会话标记 isCurrent）
router.get('/devices', authenticateToken, async (req, res) => {
  try {
    await ensureTables();
    const [rows] = await pool.query(
      'SELECT deviceId, deviceName, ip, lastLoginAt, currentJti FROM login_devices WHERE userId = ? ORDER BY lastLoginAt DESC',
      [req.user.userId]
    );
    const list = rows.map((r) => ({
      deviceId: r.deviceId,
      deviceName: r.deviceName,
      ip: r.ip,
      lastLoginAt: r.lastLoginAt,
      isCurrent: req.user.jti
        ? r.currentJti === req.user.jti
        : r.deviceId === deviceIdOf(req)
    }));
    res.json({ success: true, data: { list } });
  } catch (error) {
    console.error('获取设备列表失败:', error);
    res.status(500).json({ success: false, message: '服务器错误，请稍后重试' });
  }
});

// 踢出指定设备（撤销其活跃 jti；不提供撤销当前设备，App 用退出登录）
router.post('/devices/revoke', authenticateToken, [
  body('deviceId').isString().withMessage('缺少 deviceId')
], async (req, res) => {
  try {
    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({ success: false, message: errors.array()[0].msg });
    }
    await ensureTables();
    const deviceId = String(req.body.deviceId);
    const [rows] = await pool.query(
      'SELECT currentJti, tokenExpiresAt FROM login_devices WHERE userId = ? AND deviceId = ?',
      [req.user.userId, deviceId]
    );
    if (rows.length === 0) {
      return res.status(404).json({ success: false, message: '设备不存在' });
    }
    if (req.user.jti && rows[0].currentJti === req.user.jti) {
      return res.status(400).json({ success: false, message: '不能下线当前设备，请使用退出登录' });
    }
    // currentJti 为空表示该设备会话已失效，幂等成功
    if (rows[0].currentJti) {
      await revokeJti(rows[0].currentJti, req.user.userId, rows[0].tokenExpiresAt);
    }
    res.json({ success: true, message: '设备已下线' });
  } catch (error) {
    console.error('撤销设备失败:', error);
    res.status(500).json({ success: false, message: '服务器错误，请稍后重试' });
  }
});

// 注销账号（软删除）：验证当前密码后置 isDeleted=1 并撤销全部会话。
// 数据保留在库中可审计；手机号仍占号，不支持同号重新注册。
router.delete('/account', authenticateToken, [
  body('password').notEmpty().withMessage('请输入当前密码')
], async (req, res) => {
  try {
    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({ success: false, message: errors.array()[0].msg });
    }
    const userId = req.user.userId;
    await ensureTables();

    const ip = clientIp(req);
    const lockKey = `uid:${userId}`;
    const lock = await checkLoginLock(lockKey, '');
    if (lock.locked) {
      return res.status(429).json({
        success: false,
        message: `尝试过于频繁，请 ${Math.ceil(lock.waitMs / 60000)} 分钟后重试`
      });
    }

    const [users] = await pool.query('SELECT password FROM users WHERE id = ?', [userId]);
    if (users.length === 0) {
      return res.status(404).json({ success: false, message: '用户不存在' });
    }
    if (!(await bcrypt.compare(req.body.password, users[0].password))) {
      await recordLoginFailure(lockKey, ip);
      return res.status(401).json({ success: false, message: '当前密码错误' });
    }

    await pool.query('UPDATE users SET isDeleted = 1 WHERE id = ?', [userId]);
    await ensureTables();
    await revokeAllForUser(userId);
    await clearLoginFailure(lockKey);

    res.json({ success: true, message: '账号已注销' });
  } catch (error) {
    console.error('注销账号失败:', error);
    res.status(500).json({ success: false, message: '服务器错误，请稍后重试' });
  }
});

// WS 一次性连接 ticket：客户端先走 HTTPS 换 ticket，再用 ?ticket= 建连，
// 避免把长效 JWT 放进 WS URL/访问日志（见 services/wsTicketService.js）
router.post('/ws-ticket', authenticateToken, async (req, res) => {
  try {
    const { ticket, expiresInSec } = await issueTicket({
      userId: req.user.userId,
      jti: req.user.jti,
    });
    res.json({ success: true, data: { ticket, expiresIn: expiresInSec } });
  } catch (error) {
    console.error('签发 WS ticket 失败:', error);
    res.status(500).json({ success: false, message: '服务器错误' });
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
    const errors = validationResult(req);
    if (!errors.isEmpty()) {
      return res.status(400).json({
        success: false,
        message: errors.array()[0].msg
      });
    }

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
