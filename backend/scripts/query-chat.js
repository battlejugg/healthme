const { initDatabase, getDb } = require('../src/database/pool');

function query() {
  initDatabase();
  const db = getDb();

  console.log('Total messages:', db.prepare('SELECT COUNT(*) AS c FROM chat_messages').get().c);
  console.log('Unread messages:', db.prepare('SELECT COUNT(*) AS c FROM chat_messages WHERE isRead = 0').get().c);

  console.log('\nAll messages:');
  db.prepare('SELECT id, fromUserId, toUserId, content, timestamp, isRead FROM chat_messages ORDER BY timestamp')
    .all()
    .forEach((r) => {
      console.log(`ID:${r.id} User${r.fromUserId}->User${r.toUserId}: "${r.content}" [${r.isRead ? 'READ' : 'UNREAD'}] at ${r.timestamp}`);
    });
}

query();
