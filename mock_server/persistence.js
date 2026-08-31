/**
 * 数据持久化模块
 * 负责将游戏记录、聊天记录等保存到 JSON 文件
 * 优化：异步写入 + 内存缓存 + 批量写入 + Worker 线程序列化
 */

const fs = require('fs').promises;
const fsSync = require('fs');
const path = require('path');
const { Worker } = require('worker_threads');
const os = require('os');

// 数据目录
const DATA_DIR = path.join(__dirname, 'data');
const GAME_RECORDS_FILE = path.join(DATA_DIR, 'game_records.json');
const CHAT_RECORDS_FILE = path.join(DATA_DIR, 'chat_records.json');
const USER_STATS_FILE = path.join(DATA_DIR, 'user_stats.json');
const ROOMS_FILE = path.join(DATA_DIR, 'rooms.json');

// 确保数据目录存在
if (!fsSync.existsSync(DATA_DIR)) {
  fsSync.mkdirSync(DATA_DIR, { recursive: true });
}

// 初始化文件
function initFiles() {
  if (!fsSync.existsSync(GAME_RECORDS_FILE)) {
    fsSync.writeFileSync(GAME_RECORDS_FILE, JSON.stringify([]));
  }
  if (!fsSync.existsSync(CHAT_RECORDS_FILE)) {
    fsSync.writeFileSync(CHAT_RECORDS_FILE, JSON.stringify([]));
  }
  if (!fsSync.existsSync(USER_STATS_FILE)) {
    fsSync.writeFileSync(USER_STATS_FILE, JSON.stringify({}));
  }
  if (!fsSync.existsSync(ROOMS_FILE)) {
    fsSync.writeFileSync(ROOMS_FILE, JSON.stringify({}));
  }
}

initFiles();

// ========== Worker 线程池 ==========
// 使用 Worker 线程处理 JSON 序列化，避免阻塞主线程
const WORKER_POOL_SIZE = Math.min(os.cpus().length, 4);
const workerPool = [];
const workerTasks = new Map(); // taskId -> { resolve, reject }
let taskIdCounter = 0;

// 初始化 Worker 线程池
function initWorkerPool() {
  const workerPath = path.join(__dirname, 'persistence-worker.js');
  
  for (let i = 0; i < WORKER_POOL_SIZE; i++) {
    const worker = new Worker(workerPath);
    
    worker.on('message', ({ id, success, error }) => {
      const task = workerTasks.get(id);
      if (task) {
        workerTasks.delete(id);
        if (success) {
          task.resolve();
        } else {
          task.reject(new Error(error));
        }
      }
    });
    
    worker.on('error', (err) => {
      console.error(`[持久化] Worker ${i} 错误:`, err.message);
    });
    
    workerPool.push(worker);
  }
  
  console.log(`[持久化] Worker 线程池已启动: ${WORKER_POOL_SIZE} 个线程`);
}

// 使用 Worker 线程写入文件（JSON 序列化在 Worker 中完成，不阻塞主线程）
function writeWithWorker(filePath, data) {
  return new Promise((resolve, reject) => {
    const id = ++taskIdCounter;
    workerTasks.set(id, { resolve, reject });
    
    // 轮询分配 Worker
    const workerIndex = id % WORKER_POOL_SIZE;
    const worker = workerPool[workerIndex];
    
    worker.postMessage({ id, filePath, data });
    
    // 超时保护（30秒）
    setTimeout(() => {
      if (workerTasks.has(id)) {
        workerTasks.delete(id);
        reject(new Error('Worker 任务超时'));
      }
    }, 30000);
  });
}

// 初始化 Worker 线程池
initWorkerPool();

// 内存缓存层
const cache = {
  gameRecords: null,
  chatRecords: null,
  userStats: null,
  rooms: null,
  lastUpdate: {
    gameRecords: 0,
    chatRecords: 0,
    userStats: 0,
    rooms: 0
  }
};

// 批量写入队列
const writeQueue = new Map();
let isWriting = false;
const WRITE_INTERVAL = 1000; // 1秒批量写入一次

// 读取 JSON 文件（带缓存）
async function readJSON(filePath, cacheKey) {
  // 检查缓存是否有效（10秒内）
  if (cache[cacheKey] && Date.now() - cache.lastUpdate[cacheKey] < 10000) {
    return cache[cacheKey];
  }
  
  try {
    const data = await fs.readFile(filePath, 'utf8');
    const parsed = JSON.parse(data);
    cache[cacheKey] = parsed;
    cache.lastUpdate[cacheKey] = Date.now();
    return parsed;
  } catch (err) {
    console.error(`[持久化] 读取文件失败 ${filePath}:`, err.message);
    return cacheKey === 'userStats' || cacheKey === 'rooms' ? {} : [];
  }
}

// 写入 JSON 文件（异步 + 批量）
async function writeJSON(filePath, data, cacheKey) {
  // 更新缓存
  cache[cacheKey] = data;
  cache.lastUpdate[cacheKey] = Date.now();
  
  // 加入写入队列
  writeQueue.set(filePath, data);
  
  // 触发批量写入
  if (!isWriting) {
    scheduleBatchWrite();
  }
  
  return true;
}

// 批量写入（使用 Worker 线程池）
async function batchWrite() {
  if (writeQueue.size === 0) return;
  
  isWriting = true;
  const writes = [];
  
  for (const [filePath, data] of writeQueue.entries()) {
    writes.push(
      writeWithWorker(filePath, data)
        .catch(err => console.error(`[持久化] 写入文件失败 ${filePath}:`, err.message))
    );
  }
  
  await Promise.all(writes);
  writeQueue.clear();
  isWriting = false;
}

// 调度批量写入
function scheduleBatchWrite() {
  setTimeout(() => {
    batchWrite().catch(err => {
      console.error('[持久化] 批量写入失败:', err);
      isWriting = false;
    });
  }, WRITE_INTERVAL);
}

// 同步读取（用于初始化）
function readJSONSync(filePath) {
  try {
    const data = fsSync.readFileSync(filePath, 'utf8');
    return JSON.parse(data);
  } catch (err) {
    console.error(`[持久化] 读取文件失败 ${filePath}:`, err.message);
    return [];
  }
}

// 保存游戏记录（异步）
async function saveGameRecord(record) {
  const records = await readJSON(GAME_RECORDS_FILE, 'gameRecords');
  records.push({
    ...record,
    id: records.length + 1,
    timestamp: Date.now()
  });
  
  // 只保留最近 10000 条记录
  if (records.length > 10000) {
    records.splice(0, records.length - 10000);
  }
  
  return await writeJSON(GAME_RECORDS_FILE, records, 'gameRecords');
}

// 获取游戏记录（异步 + 缓存）
async function getGameRecords(userId, limit = 50) {
  const records = await readJSON(GAME_RECORDS_FILE, 'gameRecords');
  return records
    .filter(r => r.userId === userId)
    .sort((a, b) => b.timestamp - a.timestamp)
    .slice(0, limit);
}

// 保存聊天记录（异步）
async function saveChatRecord(record) {
  const records = await readJSON(CHAT_RECORDS_FILE, 'chatRecords');
  records.push({
    ...record,
    id: records.length + 1,
    timestamp: Date.now()
  });
  
  // 只保留最近 5000 条记录
  if (records.length > 5000) {
    records.splice(0, records.length - 5000);
  }
  
  return await writeJSON(CHAT_RECORDS_FILE, records, 'chatRecords');
}

// 获取聊天记录（异步 + 缓存）
async function getChatRecords(userId, limit = 100) {
  const records = await readJSON(CHAT_RECORDS_FILE, 'chatRecords');
  return records
    .filter(r => r.userId === userId)
    .sort((a, b) => b.timestamp - a.timestamp)
    .slice(0, limit);
}

// 更新用户统计（异步）
async function updateUserStats(userId, stats) {
  const allStats = await readJSON(USER_STATS_FILE, 'userStats');
  if (!allStats[userId]) {
    allStats[userId] = {
      totalGames: 0,
      guandanWins: 0,
      guandanTotal: 0,
      game24Wins: 0,
      game24Total: 0,
      totalScore: 0,
      createdAt: Date.now(),
      lastActiveAt: Date.now()
    };
  }
  
  const userStats = allStats[userId];
  
  if (stats.gameType === 'guandan') {
    userStats.guandanTotal++;
    userStats.totalGames++;
    if (stats.result === 'win') {
      userStats.guandanWins++;
    }
  } else if (stats.gameType === 'game24') {
    userStats.game24Total++;
    userStats.totalGames++;
    if (stats.result === 'win') {
      userStats.game24Wins++;
    }
  }
  
  if (stats.score) {
    userStats.totalScore += stats.score;
  }
  
  userStats.lastActiveAt = Date.now();
  
  return await writeJSON(USER_STATS_FILE, allStats, 'userStats');
}

// 获取用户统计（异步 + 缓存）
async function getUserStats(userId) {
  const allStats = await readJSON(USER_STATS_FILE, 'userStats');
  return allStats[userId] || null;
}

// 获取所有用户统计（用于排行榜，异步 + 缓存）
async function getAllUserStats() {
  return await readJSON(USER_STATS_FILE, 'userStats');
}

// 保存房间列表（异步）
async function saveRooms(roomsMap) {
  const roomsObj = {};
  for (const [id, room] of roomsMap) {
    roomsObj[id] = room;
  }
  return await writeJSON(ROOMS_FILE, roomsObj, 'rooms');
}

// 加载房间列表（异步 + 缓存）
async function loadRooms() {
  const roomsObj = await readJSON(ROOMS_FILE, 'rooms');
  const roomsMap = new Map();
  for (const [id, room] of Object.entries(roomsObj)) {
    roomsMap.set(id, room);
  }
  return roomsMap;
}

// 强制刷新缓存（用于测试或手动同步）
async function refreshCache() {
  cache.gameRecords = null;
  cache.chatRecords = null;
  cache.userStats = null;
  cache.rooms = null;
  cache.lastUpdate = {
    gameRecords: 0,
    chatRecords: 0,
    userStats: 0,
    rooms: 0
  };
}

// 导出模块
module.exports = {
  saveGameRecord,
  getGameRecords,
  saveChatRecord,
  getChatRecords,
  updateUserStats,
  getUserStats,
  getAllUserStats,
  saveRooms,
  loadRooms,
  refreshCache
};
