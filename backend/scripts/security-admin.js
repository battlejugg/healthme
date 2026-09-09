/**
 * 注册/登录风控运维 CLI
 *
 * 用法（在 backend 目录执行）：
 *   node scripts/security-admin.js bans              列出未过期 IP 拉黑
 *   node scripts/security-admin.js unban <ip>        解除指定 IP 拉黑
 *   node scripts/security-admin.js unban --all       清空所有拉黑
 *   node scripts/security-admin.js device-bans       列出设备拉黑（Phase 2）
 *   node scripts/security-admin.js unban-device <deviceId>  解除指定设备拉黑
 *   node scripts/security-admin.js unban-device --all       清空所有设备拉黑
 *   node scripts/security-admin.js restricted        列出受限（isRestricted=1）账号
 *   node scripts/security-admin.js allow <phone>     解除账号受限
 *   node scripts/security-admin.js reg [N]           查看最近 N（默认 30）条注册审计
 *
 * 注意：服务运行期间直接改库文件可能与内存实例冲突，
 * 建议先停 node 再执行本脚本，跑完 schtasks /run /tn HealthMe-Backend 重启。
 */
const { pool } = require('../src/database/pool');

function fmtRemain(expiresAt) {
  const ms = Number(expiresAt) - Date.now();
  if (ms <= 0) return '已过期';
  const min = Math.ceil(ms / 60000);
  return min >= 60 ? `${Math.floor(min / 60)} 小时 ${min % 60} 分` : `${min} 分钟`;
}

async function main() {
  const [cmd, arg1, arg2] = process.argv.slice(2);

  await pool.query(`
    CREATE TABLE IF NOT EXISTS security_bans (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      ip VARCHAR(50) NOT NULL UNIQUE,
      reason VARCHAR(200) DEFAULT '',
      hits INTEGER NOT NULL DEFAULT 1,
      expiresAt INTEGER NOT NULL,
      createdAt INTEGER NOT NULL
    )
  `);
  await pool.query(`
    CREATE TABLE IF NOT EXISTS registration_log (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      phone VARCHAR(20) NOT NULL,
      ip VARCHAR(50) DEFAULT '',
      ua VARCHAR(200) DEFAULT '',
      flags VARCHAR(200) DEFAULT '',
      outcome VARCHAR(20) NOT NULL,
      createdAt INTEGER NOT NULL
    )
  `);
  await pool.query(`
    CREATE TABLE IF NOT EXISTS device_bans (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      deviceId VARCHAR(64) NOT NULL UNIQUE,
      reason VARCHAR(200) DEFAULT '',
      hits INTEGER NOT NULL DEFAULT 1,
      expiresAt INTEGER,
      createdAt INTEGER NOT NULL
    )
  `);
  // Phase 2：registration_log 补 deviceId 列（与 securityService 同一幂等模式）
  const [reglogCols] = await pool.query(
    "SELECT name FROM pragma_table_info('registration_log')"
  );
  if (!reglogCols.some((c) => c.name === 'deviceId')) {
    await pool.query(
      "ALTER TABLE registration_log ADD COLUMN deviceId VARCHAR(64) DEFAULT ''"
    );
  }

  if (cmd === 'bans') {
    const [rows] = await pool.query(
      'SELECT ip, reason, hits, expiresAt FROM security_bans WHERE expiresAt > ? ORDER BY expiresAt DESC',
      [Date.now()]
    );
    if (rows.length === 0) {
      console.log('当前无有效 IP 拉黑记录');
      return;
    }
    console.log(`有效拉黑 ${rows.length} 条：`);
    for (const r of rows) {
      console.log(`  ${r.ip}  命中${r.hits}次  剩余${fmtRemain(r.expiresAt)}  原因: ${r.reason}`);
    }
    return;
  }

  if (cmd === 'unban') {
    if (arg1 === '--all') {
      const [r] = await pool.query('DELETE FROM security_bans');
      console.log(`已清空拉黑表（删除 ${r.affectedRows} 条）`);
    } else if (arg1) {
      const [r] = await pool.query('DELETE FROM security_bans WHERE ip = ?', [arg1]);
      console.log(r.affectedRows > 0 ? `已解除 ${arg1} 的拉黑` : `未找到 ${arg1} 的拉黑记录`);
    } else {
      console.log('用法: unban <ip> 或 unban --all');
    }
    return;
  }

  if (cmd === 'device-bans') {
    const [rows] = await pool.query(
      'SELECT deviceId, reason, hits, expiresAt FROM device_bans ORDER BY id DESC'
    );
    if (rows.length === 0) {
      console.log('当前无设备拉黑记录');
      return;
    }
    console.log(`设备拉黑 ${rows.length} 条：`);
    for (const r of rows) {
      const scope = r.expiresAt === null ? '永久' : `剩余${fmtRemain(r.expiresAt)}`;
      console.log(`  ${r.deviceId}  命中${r.hits}次  ${scope}  原因: ${r.reason}`);
    }
    return;
  }

  if (cmd === 'unban-device') {
    if (arg1 === '--all') {
      const [r] = await pool.query('DELETE FROM device_bans');
      console.log(`已清空设备拉黑表（删除 ${r.affectedRows} 条）`);
    } else if (arg1) {
      const [r] = await pool.query('DELETE FROM device_bans WHERE deviceId = ?', [arg1.toLowerCase()]);
      console.log(r.affectedRows > 0 ? `已解除设备 ${arg1} 的拉黑` : `未找到设备 ${arg1} 的拉黑记录`);
    } else {
      console.log('用法: unban-device <deviceId> 或 unban-device --all');
    }
    return;
  }

  if (cmd === 'restricted') {
    const [rows] = await pool.query(
      'SELECT id, phone, nickname, createdAt FROM users WHERE isRestricted = 1 ORDER BY id'
    );
    if (rows.length === 0) {
      console.log('当前无受限账号');
      return;
    }
    console.log(`受限账号 ${rows.length} 个：`);
    for (const r of rows) {
      console.log(`  #${r.id} ${r.phone} ${r.nickname}  注册于 ${r.createdAt}`);
    }
    return;
  }

  if (cmd === 'allow') {
    if (!arg1) {
      console.log('用法: allow <phone>');
      return;
    }
    const [r] = await pool.query('UPDATE users SET isRestricted = 0 WHERE phone = ?', [arg1]);
    console.log(r.affectedRows > 0 ? `已解除 ${arg1} 的受限状态` : `未找到手机号 ${arg1}`);
    return;
  }

  if (cmd === 'reg') {
    const n = Math.min(Number(arg1) || 30, 500);
    const [rows] = await pool.query(
      'SELECT phone, ip, flags, outcome, createdAt, deviceId FROM registration_log ORDER BY id DESC LIMIT ?',
      [n]
    );
    if (rows.length === 0) {
      console.log('注册审计日志为空');
      return;
    }
    console.log(`最近 ${rows.length} 条注册审计：`);
    for (const r of rows) {
      const t = new Date(Number(r.createdAt)).toLocaleString('zh-CN', { hour12: false });
      const dev = r.deviceId ? `${r.deviceId.slice(0, 8)}..` : '-';
      console.log(`  [${t}] ${r.phone}  ip=${r.ip}  dev=${dev}  ${r.outcome}${r.flags ? '  flags=' + r.flags : ''}`);
    }
    return;
  }

  console.log(`未知命令: ${cmd || '(空)'}`);
  console.log('可用命令: bans | unban <ip>|--all | device-bans | unban-device <deviceId>|--all | restricted | allow <phone> | reg [N]');
}

main().catch((e) => {
  console.error('执行失败:', e.message);
  process.exit(1);
});
