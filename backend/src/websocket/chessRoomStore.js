/**
 * 象棋房间快照持久化（SQLite）
 *
 * 房间内存态（chessHandler.js 的 rooms Map）在进程重启后会丢失，
 * 这里把进行中的对局以 JSON 快照写入 chess_rooms 表，重启后按 roomId 恢复。
 * 对局结束（将死/认输/和棋）即删除快照，结果另行落 game_records。
 *
 * 复用 database/pool.js：better-sqlite3 + WAL + busy_timeout=5000，
 * ws / http 双进程共写同一库文件安全。
 */

const { pool, getDb } = require('../database/pool');

// single-flight：并发请求共享同一次建表 Promise，避免冷启动并发初始化竞态
let initPromise = null;

async function initTable() {
  await pool.query(`
    CREATE TABLE IF NOT EXISTS chess_rooms (
      roomId TEXT PRIMARY KEY,
      state TEXT NOT NULL,
      updatedAt INTEGER NOT NULL,
      emptySince INTEGER
    )`);
}

function ensureTable() {
  if (!initPromise) {
    initPromise = initTable().catch((err) => {
      initPromise = null; // 失败后允许下次请求重试
      throw err;
    });
  }
  return initPromise;
}

/** 序列化房间（players 剔除 ws 句柄） */
function serialize(room) {
  return JSON.stringify({
    gameState: room.gameState,
    players: room.players.map(p => ({ playerId: p.playerId, color: p.color, ready: p.ready })),
    emptySince: room.emptySince
  });
}

/** 状态变更后 write-through 保存（调用点均在低频路径：join/ready/move/断开） */
async function saveRoom(room) {
  try {
    await ensureTable();
    await pool.query(
      `INSERT INTO chess_rooms (roomId, state, updatedAt, emptySince)
       VALUES (?, ?, ?, ?)
       ON CONFLICT(roomId) DO UPDATE SET state=excluded.state, updatedAt=excluded.updatedAt, emptySince=excluded.emptySince`,
      [room.roomId, serialize(room), Date.now(), room.emptySince ?? null]
    );
  } catch (error) {
    console.error('保存象棋房间快照失败:', room.roomId, error.message);
  }
}

/** 恢复房间快照；已结束的对局不恢复 */
async function loadRoom(roomId) {
  try {
    await ensureTable();
    const [rows] = await pool.query('SELECT state FROM chess_rooms WHERE roomId = ?', [roomId]);
    if (!rows.length) return null;
    const snap = JSON.parse(rows[0].state);
    if (snap.gameState && snap.gameState.isGameOver) return null;
    return snap;
  } catch (error) {
    console.error('恢复象棋房间快照失败:', roomId, error.message);
    return null;
  }
}

async function deleteRoom(roomId) {
  try {
    await ensureTable();
    await pool.query('DELETE FROM chess_rooms WHERE roomId = ?', [roomId]);
  } catch (error) {
    console.error('删除象棋房间快照失败:', roomId, error.message);
  }
}

/**
 * 清理超过宽限期仍无人在线的房间。
 * roomsMap 为 chessHandler 的内存 Map，返回被清理的 roomId 列表（供日志）。
 */
async function cleanupExpired(roomsMap, graceMs) {
  try {
    await ensureTable();
    const cutoff = Date.now() - graceMs;
    const [rows] = await pool.query(
      'SELECT roomId FROM chess_rooms WHERE emptySince IS NOT NULL AND emptySince < ?',
      [cutoff]
    );
    const dbIds = rows.map(r => r.roomId);
    // 内存中同样超期的房间一并清掉（可能 DB 行已被覆盖写入但进程内已全员掉线）
    for (const [id, room] of roomsMap) {
      if (room.emptySince && room.emptySince < cutoff) {
        roomsMap.delete(id);
        if (!dbIds.includes(id)) dbIds.push(id);
      }
    }
    for (const id of dbIds) await pool.query('DELETE FROM chess_rooms WHERE roomId = ?', [id]);
    return dbIds;
  } catch (error) {
    console.error('清理过期象棋房间失败:', error.message);
    return [];
  }
}

/** 对局结果写入 game_records（双方各一行）；外键指向 users，账号被删时静默跳过 */
async function recordGameResults(room, winnerColor, reason) {
  const players = room.players;
  if (players.length !== 2) return;
  const now = Date.now();
  const startTs = room.gameState.moveHistory.length ? room.gameState.moveHistory[0].timestamp : now;
  const duration = Math.max(0, now - startTs);
  try {
    await ensureTable();
    const db = getDb();
    const stmt = db.prepare(
      `INSERT INTO game_records (userId, gameType, gameMode, score, result, duration, opponents)
       VALUES (?, 'chess', 'pvp', 0, ?, ?, ?)`
    );
    const insert = db.transaction(() => {
      for (const p of players) {
        const uid = parseInt(String(p.playerId).replace(/^user-/, ''), 10);
        if (!Number.isInteger(uid)) continue;
        const opponent = players.find(x => x !== p);
        const result = reason === 'draw' ? 'draw' : (winnerColor === p.color ? 'win' : 'lose');
        try {
          stmt.run(uid, result, duration, JSON.stringify([opponent.playerId]));
        } catch (e) {
          // 外键失败（用户已注销）等单行错误不阻断另一行
          console.error('写入 game_records 失败: user', uid, e.message);
        }
      }
    });
    insert();
  } catch (error) {
    console.error('记录象棋对局结果失败:', error.message);
  }
}

module.exports = { ensureTable, saveRoom, loadRoom, deleteRoom, cleanupExpired, recordGameResults };
