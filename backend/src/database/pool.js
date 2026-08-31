const initSqlJs = require('sql.js');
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
let SQL = null;

// 初始化数据库
async function initDatabase() {
  SQL = await initSqlJs();
  
  // 如果数据库文件存在，则加载
  if (fs.existsSync(dbPath)) {
    const buffer = fs.readFileSync(dbPath);
    db = new SQL.Database(buffer);
  } else {
    db = new SQL.Database();
  }
  
  // 启用 WAL 模式和外键约束
  db.run('PRAGMA journal_mode = WAL');
  db.run('PRAGMA foreign_keys = ON');
  
  console.log('✅ 数据库连接成功');
  return db;
}

// 保存数据库到文件
function saveDatabase() {
  if (db) {
    const data = db.export();
    const buffer = Buffer.from(data);
    fs.writeFileSync(dbPath, buffer);
  }
}

// 测试连接
async function testConnection() {
  try {
    if (!db) {
      await initDatabase();
    }
    db.exec('SELECT 1');
    return true;
  } catch (error) {
    console.error('❌ 数据库连接失败:', error.message);
    return false;
  }
}

// 包装查询方法，使其与 mysql2 兼容
const pool = {
  query: async (sql, params = []) => {
    try {
      if (!db) {
        await initDatabase();
      }
      
      // 判断是查询还是修改操作
      const trimmedSql = sql.trim().toUpperCase();
      if (trimmedSql.startsWith('SELECT') || trimmedSql.startsWith('WITH')) {
        const stmt = db.prepare(sql);
        stmt.bind(params);
        const rows = [];
        while (stmt.step()) {
          rows.push(stmt.getAsObject());
        }
        stmt.free();
        return [rows, []];
      } else {
        db.run(sql, params);
        const lastId = db.exec('SELECT last_insert_rowid()')[0]?.values[0][0] || 0;
        const changes = db.getRowsModified();
        saveDatabase(); // 保存数据库
        return [{ insertId: lastId, affectedRows: changes }, []];
      }
    } catch (error) {
      console.error('SQL 执行错误:', error.message);
      console.error('SQL:', sql);
      console.error('参数:', params);
      throw error;
    }
  },

  getConnection: async () => {
    return {
      release: () => {},
      query: pool.query
    };
  }
};

module.exports = {
  pool,
  testConnection,
  initDatabase,
  saveDatabase,
  getDb: () => db // 获取数据库实例
};
