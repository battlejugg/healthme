/**
 * Worker Thread 脚本
 * 负责 JSON 序列化和文件写入，避免阻塞主线程
 * 主线程通过 postMessage 传入数据，Worker 完成后回传结果
 */

const { parentPort } = require('worker_threads');
const fs = require('fs').promises;

parentPort.on('message', async ({ id, filePath, data }) => {
  try {
    // 在 Worker 线程中执行 JSON 序列化（不阻塞主线程）
    const json = JSON.stringify(data, null, 2);

    // 异步写入文件
    await fs.writeFile(filePath, json, 'utf8');

    parentPort.postMessage({ id, success: true });
  } catch (err) {
    parentPort.postMessage({ id, success: false, error: err.message });
  }
});
