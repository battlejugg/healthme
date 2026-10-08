/**
 * 一次性运维脚本：将指定手机号的用户提升为管理员（isAdmin=1）
 * 积分功能中"代录交费记录"入口依赖后端 JWT 的 isAdmin 声明。
 *
 * 用法（在 backend 目录下）：
 *   node scripts/set-admin.js 13800138000
 * 撤销：
 *   node scripts/set-admin.js 13800138000 --revoke
 */
const Database = require('better-sqlite3');
const path = require('path');

const phone = process.argv[2];
const revoke = process.argv.includes('--revoke');
if (!phone || !/^1[3-9]\d{9}$/.test(phone)) {
  console.error('用法: node scripts/set-admin.js <手机号> [--revoke]');
  process.exit(1);
}

const dbPath = process.env.DB_PATH || path.join(__dirname, '../data/healthme.db');
const db = new Database(dbPath);
db.pragma('busy_timeout = 5000');

const info = db
  .prepare('UPDATE users SET isAdmin = ? WHERE phone = ?')
  .run(revoke ? 0 : 1, phone);

if (info.changes === 0) {
  console.error(`未找到手机号 ${phone} 的用户`);
  process.exit(1);
}
const row = db.prepare('SELECT id, nickname, isAdmin FROM users WHERE phone = ?').get(phone);
console.log(`${revoke ? '已撤销' : '已设置'}管理员：用户 #${row.id} ${row.nickname}（isAdmin=${row.isAdmin}）`);
console.log('注意：该用户需重新登录以刷新 JWT 中的 isAdmin 声明。');
db.close();
