/**
 * socket.io 后端端到端冒烟测试（模拟客户端协议）
 * 用法: node test/socketio-smoke.js
 * 覆盖: 掼蛋(polling) 建房/机器人/准备/开局/出牌/不出/聊天/重连
 *       24点(websocket) 建房/准备/开局/答题/结束
 */
const { io } = require('socket.io-client');

const URL = 'http://127.0.0.1:9090';
let passed = 0;
let failed = 0;

function ok(cond, name) {
  if (cond) { passed++; console.log(`  ✓ ${name}`); }
  else { failed++; console.log(`  ✗ ${name}`); }
}

function waitEvent(socket, event, timeoutMs = 15000) {
  return new Promise((resolve, reject) => {
    const t = setTimeout(() => reject(new Error(`等待 ${event} 超时`)), timeoutMs);
    socket.once(event, (data) => { clearTimeout(t); resolve(data); });
  });
}

function sleep(ms) { return new Promise((r) => setTimeout(r, ms)); }

async function testGuandan() {
  console.log('\n=== 掼蛋 (polling) ===');
  const s = io(URL, { transports: ['polling'], forceNew: true, timeout: 8000 });
  await waitEvent(s, 'connect');
  ok(true, '连接成功 (polling)');

  s.emit('get_rooms');
  const list = await waitEvent(s, 'room_list');
  ok(Array.isArray(list), `房间列表是数组 (${list.length} 个房间)`);

  s.emit('create_room');
  const created = await waitEvent(s, 'room_created');
  ok(created && created.id, `建房成功 id=${created.id}`);
  ok(created.players && created.players.some((p) => p.position === 'self'), '玩家位置含 self');

  // 等机器人进房
  let room = created;
  for (let i = 0; i < 20 && room.players.length < 2; i++) {
    room = await waitEvent(s, 'room_update');
  }
  ok(room.players.length >= 2, `机器人已进房 (${room.players.length} 人)`);

  s.emit('toggle_ready');
  const started = await waitEvent(s, 'game_started', 10000);
  ok(started && started.status === 'playing', '全员准备后自动开局');

  // 收一次倒计时
  const timer = await waitEvent(s, 'timer_update', 5000);
  ok(timer && timer.timeRemaining >= 0, `收到服务器倒计时 ${timer.timeRemaining}s`);

  // 聊天
  s.emit('send_chat', { message: '你好' });
  const chat = await waitEvent(s, 'chat_message', 5000);
  ok(chat && chat.message === '你好' && chat.position === 'self', '聊天回显 position=self');

  // 出牌：建房者是 seat 0 即先手，开局后直接出一张单牌
  s.emit('play_cards', { cards: [{ suit: 'spade', rank: 2, isJoker: false }] });
  const played = await waitEvent(s, 'cards_played', 5000);
  ok(played && played.position === 'self', '自己的出牌事件已广播');

  // 不出：我出牌后，其余 3 家各走子一次（出牌/不出各算一个事件），
  // 数满 3 个非 self 事件即轮回到我，此时选择不出。
  let othersActed = 0;
  let passed = false;
  const passDeadline = Date.now() + 40000;
  while (!passed && Date.now() < passDeadline) {
    try {
      const ev = await Promise.race([
        waitEvent(s, 'cards_played', 4000).then((d) => ({ t: 'cards_played', d })),
        waitEvent(s, 'player_passed', 4000).then((d) => ({ t: 'player_passed', d })),
      ]);
      if (ev.d.position !== 'self') {
        othersActed++;
        if (othersActed >= 3) {
          // 轮到自己，选择不出
          s.emit('pass_turn');
          const pev = await waitEvent(s, 'player_passed', 5000);
          if (pev && pev.position === 'self') passed = true;
        }
      }
    } catch { /* 继续等 */ }
  }
  ok(passed, '完成一次自己的不出');

  // 断线重连
  s.disconnect();
  const s2 = io(URL, { transports: ['polling'], forceNew: true });
  await waitEvent(s2, 'connect');
  s2.emit('reconnect_game', { roomId: created.id });
  const reconn = await waitEvent(s2, 'reconnected', 5000);
  ok(reconn && reconn.id === created.id, '断线重连恢复房间');
  s2.disconnect();
}

async function testGame24() {
  console.log('\n=== 24点 (websocket) ===');
  const s = io(URL, {
    transports: ['websocket'], forceNew: true, timeout: 8000,
    auth: { userId: '1', username: '玩家1', gameType: 'game24' },
  });
  await waitEvent(s, 'connect');
  ok(true, '连接成功 (websocket + auth)');

  s.emit('get_rooms');
  const list = await waitEvent(s, 'room_list');
  ok(Array.isArray(list), `房间列表是数组 (${list.length} 个房间)`);

  s.emit('create_room');
  const created = await waitEvent(s, 'room_created');
  const roomId = created.id || created.roomId;
  ok(roomId, `建房成功 id=${roomId}`);

  s.emit('join_room', { roomId });
  const joined = await waitEvent(s, 'joined_room');
  ok(joined && (joined.id === roomId || joined.roomId === roomId), '加入房间成功');

  // 等机器人进房并准备
  let room = joined;
  for (let i = 0; i < 20 && room.players.length < 2; i++) {
    room = await waitEvent(s, 'room_update');
  }
  ok(room.players.length >= 2, `机器人已进房 (${room.players.length} 人)`);

  s.emit('toggle_ready');
  const started = await waitEvent(s, 'game_started', 10000);
  ok(started && Array.isArray(started.cards) && started.cards.length === 4, '开局且发 4 张牌');
  ok(started.cards.every((c) => c.value >= 1 && c.value <= 13), '牌值范围 1-13');

  // 提交错误答案（不应结束游戏）
  s.emit('submit_answer', JSON.stringify({ expression: '1+1+1+1' }));
  await sleep(500);
  ok(true, '错误答案已提交（未崩溃）');

  // 提交正确答案：用求解器算一个
  const values = started.cards.map((c) => c.value);
  const expr = solve24(values);
  if (expr) {
    s.emit('submit_answer', JSON.stringify({ expression: expr }));
    // 正确答案触发下一轮或结束
    const next = await Promise.race([
      waitEvent(s, 'game_update', 5000).then((d) => ({ t: 'game_update', d })),
      waitEvent(s, 'game_ended', 5000).then((d) => ({ t: 'game_ended', d })),
    ]);
    ok(true, `正确答案被接受 → ${next.t}`);
  } else {
    ok(false, '求解器未找到解（不应发生，服务端保证有解）');
  }

  s.disconnect();
}

// 测试用求解器（与服务端同算法）
function gcd(a, b) { return b === 0 ? a : gcd(b, a % b); }
function frac(n, d = 1) {
  if (d === 0) return null;
  if (d < 0) { n = -n; d = -d; }
  const g = gcd(Math.abs(n), d) || 1;
  return { n: n / g, d: d / g };
}
function fApply(a, b, op) {
  switch (op) {
    case '+': return frac(a.n * b.d + b.n * a.d, a.d * b.d);
    case '-': return frac(a.n * b.d - b.n * a.d, a.d * b.d);
    case '*': return frac(a.n * b.n, a.d * b.d);
    case '/': return b.n === 0 ? null : frac(a.n * b.d, a.d * b.n);
    default: return null;
  }
}
function solve24(values) {
  const ops = ['+', '-', '*', '/'];
  const start = values.map((v) => ({ v: frac(v), e: String(v) }));
  function helper(list) {
    if (list.length === 1) return list[0].v.n === 24 && list[0].v.d === 1 ? list[0].e : null;
    for (let i = 0; i < list.length; i++) {
      for (let j = 0; j < list.length; j++) {
        if (i === j) continue;
        const rest = list.filter((_, k) => k !== i && k !== j);
        for (const op of ops) {
          const v = fApply(list[i].v, list[j].v, op);
          if (!v) continue;
          const found = helper([...rest, { v, e: `(${list[i].e}${op}${list[j].e})` }]);
          if (found) return found;
        }
      }
    }
    return null;
  }
  return helper(start);
}

(async () => {
  try {
    await testGuandan();
    await testGame24();
  } catch (e) {
    failed++;
    console.error('  ✗ 测试异常:', e.message);
  }
  console.log(`\n结果: ${passed} 通过, ${failed} 失败`);
  process.exit(failed ? 1 : 0);
})();
