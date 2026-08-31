const { initDatabase, getDb, saveDatabase } = require('../src/database/pool');

async function insertChatMessages() {
  try {
    // 初始化数据库
    await initDatabase();
    const db = getDb();
    
    if (!db) {
      console.error('❌ 数据库初始化失败');
      return;
    }
    
    console.log('📝 开始插入聊天消息模拟数据...\n');
    
    // 检查 chat_messages 表是否存在
    const tableCheck = db.exec("SELECT name FROM sqlite_master WHERE type='table' AND name='chat_messages'");
    if (tableCheck.length === 0) {
      console.log('📋 创建 chat_messages 表...');
      db.run(`
        CREATE TABLE chat_messages (
          id INTEGER PRIMARY KEY AUTOINCREMENT,
          fromUserId INTEGER NOT NULL,
          toUserId INTEGER NOT NULL,
          content TEXT NOT NULL,
          timestamp DATETIME DEFAULT CURRENT_TIMESTAMP,
          isRead INTEGER DEFAULT 0,
          createdAt DATETIME DEFAULT CURRENT_TIMESTAMP
        )
      `);
      db.run(`CREATE INDEX idx_chat_from_user ON chat_messages(fromUserId)`);
      db.run(`CREATE INDEX idx_chat_to_user ON chat_messages(toUserId)`);
      db.run(`CREATE INDEX idx_chat_timestamp ON chat_messages(timestamp)`);
      console.log('✅ chat_messages 表创建成功\n');
    }
    
    // 清空现有数据（可选）
    db.run('DELETE FROM chat_messages');
    console.log('🗑️ 已清空现有聊天消息数据\n');
    
    // 插入模拟数据
    const messages = [
      // 用户 1 发给用户 2 的消息
      { id: 1, fromUserId: 1, toUserId: 2, content: '你好，李四！最近怎么样？', timestamp: '2026-08-12 09:00:00', isRead: 1 },
      { id: 2, fromUserId: 1, toUserId: 2, content: '周末有空一起打球吗？', timestamp: '2026-08-12 09:01:00', isRead: 1 },
      
      // 用户 2 回复用户 1 的消息
      { id: 3, fromUserId: 2, toUserId: 1, content: '张三你好！我最近挺好的', timestamp: '2026-08-12 09:05:00', isRead: 1 },
      { id: 4, fromUserId: 2, toUserId: 1, content: '周末可以啊，周六下午怎么样？', timestamp: '2026-08-12 09:06:00', isRead: 1 },
      
      // 用户 1 继续回复
      { id: 5, fromUserId: 1, toUserId: 2, content: '周六下午没问题！老地方见？', timestamp: '2026-08-12 09:10:00', isRead: 1 },
      
      // 用户 2 回复
      { id: 6, fromUserId: 2, toUserId: 1, content: '好的，那就这么说定了', timestamp: '2026-08-12 09:15:00', isRead: 1 },
      
      // 用户 1 发送未读消息
      { id: 7, fromUserId: 1, toUserId: 2, content: '对了，记得带上你的新球拍', timestamp: '2026-08-12 09:20:00', isRead: 0 },
      { id: 8, fromUserId: 1, toUserId: 2, content: '我买了个新的，想试试手感', timestamp: '2026-08-12 09:21:00', isRead: 0 },
      
      // 用户 2 回复未读消息
      { id: 9, fromUserId: 2, toUserId: 1, content: '好的，没问题！', timestamp: '2026-08-12 09:30:00', isRead: 0 },
      { id: 10, fromUserId: 2, toUserId: 1, content: '我也换了新装备，到时候比比看', timestamp: '2026-08-12 09:31:00', isRead: 0 }
    ];
    
    for (const msg of messages) {
      db.run(
        'INSERT INTO chat_messages (id, fromUserId, toUserId, content, timestamp, isRead) VALUES (?, ?, ?, ?, ?, ?)',
        [msg.id, msg.fromUserId, msg.toUserId, msg.content, msg.timestamp, msg.isRead]
      );
      console.log(`✅ 插入消息 ${msg.id}: ${msg.fromUserId} -> ${msg.toUserId}: "${msg.content.substring(0, 20)}..."`);
    }
    
    // 保存数据库
    saveDatabase();
    
    console.log('\n📊 数据插入统计:');
    console.log(`   - 总消息数: ${messages.length}`);
    console.log(`   - 用户1 -> 用户2: ${messages.filter(m => m.fromUserId === 1).length} 条`);
    console.log(`   - 用户2 -> 用户1: ${messages.filter(m => m.fromUserId === 2).length} 条`);
    console.log(`   - 已读消息: ${messages.filter(m => m.isRead === 1).length} 条`);
    console.log(`   - 未读消息: ${messages.filter(m => m.isRead === 0).length} 条`);
    
    // 验证插入结果
    console.log('\n🔍 验证插入结果:');
    const result = db.exec('SELECT COUNT(*) as count FROM chat_messages');
    console.log(`   - 数据库中的消息总数: ${result[0].values[0][0]}`);
    
    const unreadResult = db.exec('SELECT COUNT(*) as count FROM chat_messages WHERE isRead = 0');
    console.log(`   - 未读消息数: ${unreadResult[0].values[0][0]}`);
    
    console.log('\n✅ 模拟数据插入完成！');
    
  } catch (error) {
    console.error('❌ 插入数据失败:', error.message);
    process.exit(1);
  }
}

// 执行插入
insertChatMessages();
