const jwt = require('jsonwebtoken');
require('dotenv').config();
const { isJtiRevoked, ensureTables } = require('../services/sessionService');

// JWT 认证中间件
async function authenticateToken(req, res, next) {
  const authHeader = req.headers['authorization'];
  const token = authHeader && authHeader.split(' ')[1]; // Bearer TOKEN

  if (!token) {
    return res.status(401).json({
      success: false,
      message: '未提供认证令牌'
    });
  }

  try {
    const decoded = jwt.verify(token, process.env.JWT_SECRET);
    // 会话撤销检查：仅对带 jti 的新 token 查黑名单（主键单行查）。
    // 无 jti 的存量旧 token 放行——最长 7 天自然过期，拒绝会全体踢人。
    if (decoded.jti) {
      await ensureTables();
      if (await isJtiRevoked(decoded.jti)) {
        return res.status(401).json({
          success: false,
          message: '登录已失效，请重新登录'
        });
      }
    }
    req.user = decoded;
    next();
  } catch (error) {
    if (error.name === 'TokenExpiredError') {
      return res.status(401).json({
        success: false,
        message: '令牌已过期，请重新登录'
      });
    }
    return res.status(403).json({
      success: false,
      message: '无效的认证令牌'
    });
  }
}

// 管理员权限检查：JWT 声明仅作快速拒绝，最终以库内实时值为准，
// 避免管理员被降级后其旧 token 在 7 天有效期内仍保留全部管理权限
async function requireAdmin(req, res, next) {
  if (!req.user || !req.user.isAdmin) {
    return res.status(403).json({
      success: false,
      message: '需要管理员权限'
    });
  }
  try {
    const { pool } = require('../database/pool');
    const [rows] = await pool.query('SELECT isAdmin FROM users WHERE id = ?', [req.user.userId]);
    if (!rows.length || !rows[0].isAdmin) {
      return res.status(403).json({
        success: false,
        message: '需要管理员权限'
      });
    }
    next();
  } catch (error) {
    console.error('管理员权限实时校验失败:', error.message);
    return res.status(403).json({
      success: false,
      message: '权限校验暂不可用'
    });
  }
}

module.exports = {
  authenticateToken,
  requireAdmin
};
