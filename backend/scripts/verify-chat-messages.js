const { initDatabase, getDb } = require('../src/database/pool');

async function verifyChatMessages() {
  try {
    await initDatabase();
    const db = getDb();
    
    if (!db) {
      console.error('❌ 数据库初始化失败');
      return;
    }
    
    console.log('🔍 查询 chat_messages 表数据...\n');
    
    const result = db.exec('SELECT * FROM chat_messages ORDER BY timestamp');
    
    if (result.length === 0) {
      console.log('❌ 没有找到数据');
      return;
    }
    
    const columns = result[0].columns;
    const rows = result[0].values;
    
    console.log('📊 聊天消息列表:\n');
    console.log('ID | 发送者 | 接收者 | 内容 | 时间 | 已读');
    console.log('-'.repeat(80));
    
    rows.forEach(row => {
      const obj = {};
      columns.forEach((col, i) => obj[col] = row[i]);
      console.log(`${obj.id} | 用户${obj.fromUserId} | 用户${obj.toUserId} | ${obj.content.substring(0, 20)}... | ${obj.timestamp} | ${obj.isRead ? '✓' : '✗'}`);
    });
    
    console.log('\n' + '='.repeat(80));
    console.log(`✅ 共 ${rows.length} 条消息`);
    
  } catch (error) {
    console.error('❌ 查询失败:', error.message);
    process.exit(1);
  }
}

verifyChatMessages();
