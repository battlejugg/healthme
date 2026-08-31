const { initDatabase, getDb } = require('../src/database/pool');

async function query() {
  await initDatabase();
  const db = getDb();
  
  const total = db.exec('SELECT COUNT(*) FROM chat_messages');
  console.log('Total messages:', total[0].values[0][0]);
  
  const unread = db.exec('SELECT COUNT(*) FROM chat_messages WHERE isRead = 0');
  console.log('Unread messages:', unread[0].values[0][0]);
  
  const messages = db.exec('SELECT id, fromUserId, toUserId, content, timestamp, isRead FROM chat_messages ORDER BY timestamp');
  console.log('\nAll messages:');
  messages[0].values.forEach(row => {
    console.log(`ID:${row[0]} User${row[1]}->User${row[2]}: "${row[3]}" [${row[5] ? 'READ' : 'UNREAD'}] at ${row[4]}`);
  });
}

query();
