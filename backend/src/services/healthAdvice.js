// AI 健康建议服务
// 付费用户优先调用 OpenAI 兼容 LLM 接口；免费用户、未配置 LLM_API_KEY
// 或调用失败/超时时，回退到本地规则引擎
require('dotenv').config();

const { getDb } = require('../database/pool');

// ============================================
// DB 限流：每个 userId 每个整点小时窗口最多 10 次
// 内存 Map 在 cluster 多 worker 下各算各的，实际限额被放大 N 倍；
// 计数落库后所有 worker 共享同一限额
// ============================================
const RATE_LIMIT_MAX = 10;
const RATE_LIMIT_WINDOW_MS = 60 * 60 * 1000;

let initPromise = null;
function ensureTable() {
  if (!initPromise) {
    initPromise = (async () => {
      getDb()
        .prepare(
          `CREATE TABLE IF NOT EXISTS advice_rate (
             userId INTEGER NOT NULL,
             windowStart INTEGER NOT NULL,
             calls INTEGER NOT NULL DEFAULT 0,
             PRIMARY KEY (userId, windowStart)
           )`
        )
        .run();
    })().catch((err) => {
      initPromise = null; // 失败后允许下次请求重试
      throw err;
    });
  }
  return initPromise;
}

let lastSweepAt = 0;
function enforceRateLimit(userId) {
  if (userId === undefined || userId === null) return;

  const db = getDb();
  const now = Date.now();
  const windowStart = Math.floor(now / RATE_LIMIT_WINDOW_MS) * RATE_LIMIT_WINDOW_MS;

  // 定期清扫过期窗口，防表只增不减
  if (now - lastSweepAt > RATE_LIMIT_WINDOW_MS) {
    lastSweepAt = now;
    db.prepare('DELETE FROM advice_rate WHERE windowStart < ?').run(windowStart - RATE_LIMIT_WINDOW_MS);
  }

  // 单语句原子递增（SQLite 写锁内完成），并发下计数不丢
  db.prepare(
    `INSERT INTO advice_rate (userId, windowStart, calls) VALUES (?, ?, 1)
     ON CONFLICT(userId, windowStart) DO UPDATE SET calls = calls + 1`
  ).run(userId, windowStart);

  const row = db
    .prepare('SELECT calls FROM advice_rate WHERE userId = ? AND windowStart = ?')
    .get(userId, windowStart);
  if (row && Number(row.calls) > RATE_LIMIT_MAX) {
    const error = new Error('请求过于频繁，每小时最多 10 次，请稍后再试');
    error.status = 429;
    throw error;
  }
}

// ============================================
// LLM 调用（OpenAI 兼容 chat/completions）
// ============================================
const SYSTEM_PROMPT =
  '你是注册营养师兼健康管理师。根据用户近7天健康数据摘要，输出 3-5 条具体、可执行、口语化的中文建议' +
  '（涵盖饮食结构、光照/运动、睡眠），不要空话，总字数 150-300 字。';

async function callLlm(summary) {
  const apiBase = process.env.LLM_API_BASE || 'https://api.openai.com/v1';
  const model = process.env.LLM_MODEL || 'gpt-4o-mini';

  // 30 秒超时
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 30 * 1000);

  try {
    const response = await fetch(`${apiBase}/chat/completions`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${process.env.LLM_API_KEY}`
      },
      body: JSON.stringify({
        model,
        messages: [
          { role: 'system', content: SYSTEM_PROMPT },
          { role: 'user', content: JSON.stringify(summary) }
        ],
        temperature: 0.7,
        max_tokens: 800
      }),
      signal: controller.signal
    });

    if (!response.ok) {
      throw new Error(`LLM 接口返回 HTTP ${response.status}`);
    }

    const data = await response.json();
    const content = data?.choices?.[0]?.message?.content?.trim();
    if (!content) {
      throw new Error('LLM 返回内容为空');
    }

    return { advice: content, source: 'llm' };
  } finally {
    clearTimeout(timer);
  }
}

// ============================================
// 本地规则引擎兜底（阈值判断生成中文建议列表）
// ============================================
function toNumber(value) {
  return typeof value === 'number' && isFinite(value) ? value : null;
}

function buildRuleAdvice(summary) {
  const s = summary || {};
  const items = [];

  const vegetable = toNumber(s.avgVegetableServings);
  if (vegetable !== null && vegetable < 3) {
    items.push('蔬菜不足，建议每天≥3份深色蔬菜');
  }

  const sun = toNumber(s.avgSunExposureMinutes);
  if (sun !== null && sun < 15) {
    items.push('户外光照不足，日出后1小时内晒15-20分钟');
  }

  const sleep = toNumber(s.avgSleepHours);
  if (sleep !== null && sleep < 7) {
    items.push('睡眠偏少，尽量23点前入睡，保证7-8小时');
  }

  const breakfast = toNumber(s.breakfastRate);
  if (breakfast !== null && breakfast < 0.8) {
    items.push('早餐经常漏吃，每天吃早餐有助于稳定全天血糖');
  }

  const sugar = toNumber(s.avgSugarIntake);
  if (sugar !== null && sugar > 2) {
    items.push('糖摄入偏高，少喝含糖饮料、少吃甜点');
  }

  const fried = toNumber(s.avgFriedFoodServings);
  if (fried !== null && fried > 2) {
    items.push('油炸吃得多，换成蒸、煮、炖的做法');
  }

  const lateNight = toNumber(s.lateNightSnackRate);
  if (lateNight !== null && lateNight > 0.3) {
    items.push('夜宵频率偏高，睡前2-3小时尽量不再进食');
  }

  const exercise = toNumber(s.avgExerciseMinutes);
  if (exercise !== null && exercise < 30) {
    items.push('运动量不足，每天安排30分钟中等强度运动，快走也算');
  }

  const water = toNumber(s.avgWaterGlasses);
  if (water !== null && water < 6) {
    items.push('喝水偏少，每天喝够6-8杯水');
  }

  const bmi = toNumber(s.bmi);
  if (bmi !== null) {
    if (bmi >= 24) {
      items.push('BMI偏高，控制主食分量并搭配力量训练，稳步减重');
    } else if (bmi < 18.5) {
      items.push('BMI偏低，适当增加优质蛋白和全谷物摄入');
    }
  }

  if (items.length === 0) {
    items.push('最近保持得很好，饮食、光照和睡眠都比较稳定');
    items.push('想更进一步的话，可以试着把晚餐提前1小时，睡眠质量会更好');
    items.push('每周安排1-2次户外快走或慢跑，把运动变成习惯');
  }

  // 最多保留 5 条，编号输出
  return items
    .slice(0, 5)
    .map((text, i) => `${i + 1}. ${text}`)
    .join('\n');
}

// ============================================
// 对外入口
// ============================================
async function generateAdvice(summary, userId, isPaidUser) {
  await ensureTable();
  // 限流（超限抛出 status=429 的错误）
  enforceRateLimit(userId);

  // 功能门控：仅付费用户可调用 LLM，免费用户统一走本地规则引擎（零 API 成本）
  if (isPaidUser && process.env.LLM_API_KEY) {
    try {
      return await callLlm(summary);
    } catch (error) {
      console.error('LLM 调用失败，使用本地规则兜底:', error);
    }
  }

  return { advice: buildRuleAdvice(summary), source: 'rules' };
}

module.exports = {
  generateAdvice
};
