/**
 * 心理健康（情绪记录）后端接口测试
 * 用法: node test/mental-health-smoke.js   （需 http 服务已在 9090 运行）
 * 覆盖: 鉴权、POST /mental/mood（含校验）、GET /mental/moods、GET /mental/summary、DELETE /mental/mood/:id
 */
const http = require('http');

const BASE = 'http://127.0.0.1:9090';
let passed = 0, failed = 0;
function ok(cond, name) {
  if (cond) { passed++; console.log(`  ✓ ${name}`); }
  else { failed++; console.log(`  ✗ ${name}`); }
}

function req(method, path, { body, token } = {}) {
  return new Promise((resolve, reject) => {
    const data = body ? JSON.stringify(body) : null;
    const headers = {};
    if (data) { headers['Content-Type'] = 'application/json'; headers['Content-Length'] = Buffer.byteLength(data); }
    if (token) headers['Authorization'] = 'Bearer ' + token;
    const r = http.request(BASE + path, { method, headers }, (res) => {
      const chunks = [];
      res.on('data', (c) => chunks.push(c));
      res.on('end', () => {
        const text = Buffer.concat(chunks).toString('utf8');
        let json = null;
        try { json = JSON.parse(text); } catch (e) {}
        resolve({ status: res.statusCode, json, text });
      });
    });
    r.on('error', reject);
    if (data) r.write(data);
    r.end();
  });
}

const today = new Date().toISOString().split('T')[0];
const yesterday = new Date(Date.now() - 86400000).toISOString().split('T')[0];

async function login() {
  const r = await req('POST', '/api/v1/auth/login', {
    body: { phone: '19900010001', password: 'test654321' }
  });
  if (r.status !== 200 || !r.json || !r.json.success) {
    throw new Error(`登录失败 HTTP ${r.status}: ${r.text}`);
  }
  const token = r.json.data && (r.json.data.token || r.json.data.accessToken) || r.json.token;
  if (!token) throw new Error('登录响应无 token: ' + r.text);
  return token;
}

(async () => {
  let token;
  try {
    token = await login();
  } catch (e) {
    console.error('FATAL:', e.message);
    console.error('提示：需后端 9090 运行且测试账号 19900010001/test654321 存在');
    process.exit(2);
  }

  console.log('\n=== 鉴权 ===');
  const noAuth = await req('GET', '/api/v1/health/mental/moods');
  ok(noAuth.status === 401 || noAuth.status === 403, `无 token 被拒（HTTP ${noAuth.status}）`);

  console.log('\n=== POST /api/v1/health/mental/mood（校验）===');
  const badMood = await req('POST', '/api/v1/health/mental/mood', { token, body: { date: today, mood: 9 } });
  ok(badMood.status === 400, `mood 越界(9) 返回 400（实际 ${badMood.status}）`);
  ok(badMood.json && badMood.json.success === false, '校验失败 success=false');

  const noDate = await req('POST', '/api/v1/health/mental/mood', { token, body: { mood: 4 } });
  ok(noDate.status === 400, `缺 date 返回 400（实际 ${noDate.status}）`);

  const badDate = await req('POST', '/api/v1/health/mental/mood', { token, body: { date: 'not-a-date', mood: 4 } });
  ok(badDate.status === 400, `date 非法 返回 400（实际 ${badDate.status}）`);

  console.log('\n=== POST /api/v1/health/mental/mood（成功）===');
  const add1 = await req('POST', '/api/v1/health/mental/mood', {
    token, body: { date: today, mood: 5, note: '今天很开心', tags: '开心,感恩' }
  });
  ok(add1.status === 201, `新增返回 201（实际 ${add1.status}）`);
  ok(add1.json && add1.json.success === true && add1.json.data && add1.json.data.id, '返回新记录 id');
  const id1 = add1.json && add1.json.data && add1.json.data.id;

  const add2 = await req('POST', '/api/v1/health/mental/mood', {
    token, body: { date: yesterday, mood: 3, note: '一般般', tags: '疲惫' }
  });
  ok(add2.status === 201, '第二条新增 201');

  const fixedTs = Date.now() + 999999;
  const addTs = await req('POST', '/api/v1/health/mental/mood', {
    token, body: { date: today, mood: 4, timestamp: fixedTs }
  });
  ok(addTs.status === 201, `带自定义 timestamp 新增 201（实际 ${addTs.status}）`);
  const listTs = await req('GET', '/api/v1/health/mental/moods?limit=50', { token });
  const tsRec = (listTs.json.data || []).find((m) => m.timestamp === fixedTs);
  ok(tsRec != null, `客户端 timestamp 被服务端保留（${fixedTs}）`);

  // 幂等：同一 (userId,timestamp) 重复推送返回 200 + 原 id，不产生重复记录
  const addDup = await req('POST', '/api/v1/health/mental/mood', {
    token, body: { date: today, mood: 4, timestamp: fixedTs }
  });
  ok(addDup.status === 200, `重复 timestamp 推送幂等返回 200（实际 ${addDup.status}）`);
  ok(addDup.json && addDup.json.data && addDup.json.data.id === addTs.json.data.id, '幂等返回原记录 id');
  const listDup = await req('GET', '/api/v1/health/mental/moods?limit=100', { token });
  const dupCount = (listDup.json.data || []).filter((m) => m.timestamp === fixedTs).length;
  ok(dupCount === 1, `重复推送未产生第二条（同 ts 记录数=${dupCount}）`);

  console.log('\n=== GET /api/v1/health/mental/moods ===');
  const list = await req('GET', '/api/v1/health/mental/moods?limit=50', { token });
  ok(list.status === 200 && list.json.success === true, '列表 200 success');
  const arr = list.json.data || [];
  ok(Array.isArray(arr) && arr.length >= 2, `列表含刚写入记录（${arr.length} 条）`);
  ok(arr.every((m) => m.mood >= 1 && m.mood <= 5), '所有 mood 在 1-5');
  const found = arr.find((m) => m.id === id1);
  ok(found && found.note === '今天很开心' && found.tags === '开心,感恩', '刚记录内容回读一致');
  // 倒序：timestamp 递减
  const tsDesc = arr.every((m, i) => i === 0 || arr[i - 1].timestamp >= m.timestamp);
  ok(tsDesc, '列表按时间倒序');

  console.log('\n=== GET /api/v1/health/mental/summary ===');
  const sum = await req('GET', '/api/v1/health/mental/summary?days=7', { token });
  ok(sum.status === 200 && sum.json.success === true, '概览 200 success');
  ok(sum.json.data.count >= 2, `近7天记录数>=2（实际 ${sum.json.data.count}）`);
  ok(sum.json.data.avgMood >= 1 && sum.json.data.avgMood <= 5, `平均心情在 1-5（实际 ${sum.json.data.avgMood}）`);
  ok(sum.json.data.total >= sum.json.data.count, '总数>=近7天数');
  const badDays = await req('GET', '/api/v1/health/mental/summary?days=999', { token });
  ok(badDays.status === 400, `days 越界 返回 400（实际 ${badDays.status}）`);

  console.log('\n=== DELETE /api/v1/health/mental/mood/:id ===');
  const del = await req('DELETE', `/api/v1/health/mental/mood/${id1}`, { token });
  ok(del.status === 200 && del.json.success === true, '删除本人记录 200');
  const list2 = await req('GET', '/api/v1/health/mental/moods?limit=50', { token });
  ok(!(list2.json.data || []).some((m) => m.id === id1), '删除后列表不再包含该记录');
  const delAgain = await req('DELETE', `/api/v1/health/mental/mood/${id1}`, { token });
  ok(delAgain.status === 404, `重复删除返回 404（实际 ${delAgain.status}）`);

  console.log(`\n结果: ${passed} 通过 / ${failed} 失败`);
  process.exit(failed ? 1 : 0);
})().catch((e) => { console.error('FATAL:', e.message); process.exit(2); });
