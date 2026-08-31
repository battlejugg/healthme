const fs = require('fs');
const path = require('path');
const { initDatabase: initPool, getDb, saveDatabase } = require('./pool');
require('dotenv').config();

async function initDatabase() {
  console.log('🚀 开始初始化数据库...\n');

  // 确保 data 目录存在
  const dataDir = path.join(__dirname, '../../data');
  if (!fs.existsSync(dataDir)) {
    fs.mkdirSync(dataDir, { recursive: true });
  }

  // 初始化数据库连接
  const db = await initPool();
  
  // 读取并执行 schema.sql
  const schemaPath = path.join(__dirname, 'schema.sql');
  const schema = fs.readFileSync(schemaPath, 'utf8');

  console.log('📝 执行数据库表结构...\n');
  db.exec(schema);
  console.log('✅ 数据库表结构创建成功\n');

  // 插入默认标签分类和标签
  await seedDefaultTags(db);

  // 插入默认模块
  await seedDefaultModules(db);

  // 保存数据库
  saveDatabase();

  console.log('\n✅ 数据库初始化完成！\n');
}

async function seedDefaultTags(db) {
  console.log('📝 插入默认标签数据...');

  // 插入标签分类
  const categories = [
    ['运动健身', 'FitnessCenter', 0],
    ['饮食健康', 'Restaurant', 1],
    ['游戏娱乐', 'SportsEsports', 2],
    ['生活习惯', 'Bedtime', 3],
    ['健康目标', 'MonitorHeart', 4]
  ];

  for (const [name, icon, order] of categories) {
    db.run(
      'INSERT OR IGNORE INTO tag_categories (categoryName, categoryIcon, sortOrder) VALUES (?, ?, ?)',
      [name, icon, order]
    );
  }

  // 获取分类ID
  const categoryStmt = db.prepare('SELECT id, categoryName FROM tag_categories');
  const categoryMap = {};
  while (categoryStmt.step()) {
    const row = categoryStmt.getAsObject();
    categoryMap[row.categoryName] = row.id;
  }
  categoryStmt.free();

  // 插入标签
  const tags = {
    '运动健身': ['跑步', '游泳', '瑜伽', '骑行', '篮球', '足球', '健身', '登山'],
    '饮食健康': ['素食', '健身餐', '低糖', '低脂', '高蛋白', '有机', '轻食', '养生'],
    '游戏娱乐': ['掼蛋', '24分', '棋牌', '桌游', '电竞', '单机', '手游', '休闲'],
    '生活习惯': ['早起', '夜猫子', '午睡', '运动打卡', '喝水打卡', '冥想', '阅读', '音乐'],
    '健康目标': ['减脂', '增肌', '塑形', '改善睡眠', '调理饮食', '减压', '提高体能', '保持健康']
  };

  for (const [category, tagList] of Object.entries(tags)) {
    const categoryId = categoryMap[category];
    for (const tagName of tagList) {
      db.run(
        'INSERT OR IGNORE INTO tag_library (tagName, categoryId, isCustom) VALUES (?, ?, 0)',
        [tagName, categoryId]
      );
    }
  }

  console.log('✅ 默认标签数据插入成功\n');
}

async function seedDefaultModules(db) {
  console.log('📝 插入默认模块数据...');

  const modules = [
    ['health-steps', '步数记录', '记录每日步数和运动数据', 'Walk', 'health', '1.0.0', null, null],
    ['health-sleep', '睡眠记录', '记录睡眠时间和质量', 'Bedtime', 'health', '1.0.0', null, null],
    ['health-diet', '饮食记录', '记录每日饮食和营养', 'Restaurant', 'health', '1.0.0', null, null],
    ['health-light', '光照记录', '记录户外光照时间', 'WbSunny', 'health', '1.0.0', null, null],
    ['game-guandan', '掼蛋游戏', '经典掼蛋游戏', 'Casino', 'game', '1.0.0', null, null],
    ['game-24', '24点游戏', '数学益智游戏', 'Calculate', 'game', '1.0.0', null, null],
    ['social-friends', '好友系统', '添加好友和互动', 'People', 'social', '1.0.0', null, null],
    ['tools-lifespan', '寿命计算器', '健康寿命评估', 'HealthAndSafety', 'tool', '1.0.0', null, null]
  ];

  for (const [key, name, desc, icon, type, version, url, pkg] of modules) {
    db.run(
      `INSERT OR IGNORE INTO modules (moduleKey, moduleName, moduleDesc, moduleIcon, moduleType, version, downloadUrl, packageName) 
       VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
      [key, name, desc, icon, type, version, url, pkg]
    );
  }

  console.log('✅ 默认模块数据插入成功\n');
}

// 执行初始化
initDatabase().catch(error => {
  console.error('❌ 数据库初始化失败:', error);
  process.exit(1);
});
