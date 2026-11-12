const Database = require('better-sqlite3');
const path = require('path');
const fs = require('fs');
require('dotenv').config();

// SQLite 数据库文件路径
const dbPath = process.env.DB_PATH || path.join(__dirname, '../../data/healthme.db');

// 确保数据库目录存在
const dbDir = path.dirname(dbPath);
if (!fs.existsSync(dbDir)) {
  fs.mkdirSync(dbDir, { recursive: true });
}

let db = null;

/**
 * 初始化数据库（better-sqlite3 原生绑定）
 *
 * 相比旧 sql.js 方案：
 * - WAL 日志模式：写操作只追加 WAL 文件，不再每次全库序列化落盘
 * - synchronous=NORMAL：WAL 下兼顾安全与吞吐
 * - busy_timeout：多进程/多连接偶发锁冲突时自动等待
 */
function initDatabase() {
  if (db) return db;
  db = new Database(dbPath);
  db.pragma('journal_mode = WAL');
  db.pragma('foreign_keys = ON');
  db.pragma('busy_timeout = 5000');
  db.pragma('synchronous = NORMAL');
  // 好友位置共享表（GPS/北斗上报坐标，sharing 控制是否对外可见）
  db.exec(`
    CREATE TABLE IF NOT EXISTS user_locations (
      userId INTEGER PRIMARY KEY,
      lat REAL NOT NULL,
      lng REAL NOT NULL,
      accuracy REAL DEFAULT 0,
      sharing INTEGER DEFAULT 1,
      updatedAt INTEGER NOT NULL
    )`);
  console.log('✅ 数据库连接成功（better-sqlite3 / WAL）');
  return db;
}

// 参数兼容：旧 sql.js 接受 boolean（内部转 0/1），better-sqlite3 直接抛错，统一转换
function normalizeParams(params) {
  return params.map((p) => (typeof p === 'boolean' ? (p ? 1 : 0) : p));
}

// 测试连接
async function testConnection() {
  try {
    if (!db) {
      initDatabase();
    }
    db.prepare('SELECT 1').get();
    return true;
  } catch (error) {
    console.error('❌ 数据库连接失败:', error.message);
    return false;
  }
}

// 包装查询方法，使其与 mysql2 兼容（业务代码统一入口，勿改签名）
const pool = {
  query: async (sql, params = []) => {
    try {
      if (!db) {
        initDatabase();
      }

      // 判断是查询还是修改操作
      const trimmedSql = sql.trim().toUpperCase();
      if (trimmedSql.startsWith('SELECT') || trimmedSql.startsWith('WITH')) {
        const rows = db.prepare(sql).all(...normalizeParams(params));
        return [rows, []];
      } else {
        const info = db.prepare(sql).run(...normalizeParams(params));
        return [{ insertId: Number(info.lastInsertRowid), affectedRows: info.changes }, []];
      }
    } catch (error) {
      // 参数可能含密码哈希/验证码等敏感值，只记录 SQL 与错误信息，不打印参数
      console.error('SQL 执行错误:', error.message);
      console.error('SQL:', sql);
      throw error;
    }
  }
};

module.exports = {
  pool,
  testConnection,
  initDatabase,
  getDb: () => db // 获取数据库实例（better-sqlite3 Database）
};
