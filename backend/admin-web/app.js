/* HealthMe 管理后台前端逻辑（原生 JS，无构建链） */
const API = '/api/v1';
const token = () => sessionStorage.getItem('hm_admin_token');

async function req(method, path, body) {
  const headers = { 'Content-Type': 'application/json' };
  if (token()) headers['Authorization'] = 'Bearer ' + token();
  const res = await fetch(API + path, {
    method,
    headers,
    body: body ? JSON.stringify(body) : undefined,
  });
  let json;
  try { json = await res.json(); } catch { json = { success: false, message: 'HTTP ' + res.status }; }
  if (res.status === 401 || res.status === 403) {
    if (token()) { toast(json.message || '登录已失效', true); logout(); }
  }
  return json;
}

function toast(msg, isErr) {
  const el = document.getElementById('toast');
  el.textContent = msg;
  el.className = isErr ? 'toast error' : 'toast';
  el.classList.remove('hidden');
  clearTimeout(toast._t);
  toast._t = setTimeout(() => el.classList.add('hidden'), 2600);
}

function show(view) {
  document.getElementById('login-view').classList.toggle('hidden', view !== 'login');
  document.getElementById('main-view').classList.toggle('hidden', view !== 'main');
}

function logout() {
  sessionStorage.removeItem('hm_admin_token');
  sessionStorage.removeItem('hm_admin_user');
  show('login');
}

async function doLogin() {
  const phone = document.getElementById('login-phone').value.trim();
  const password = document.getElementById('login-password').value;
  const errEl = document.getElementById('login-error');
  errEl.textContent = '';
  if (!phone || !password) { errEl.textContent = '请输入手机号和密码'; return; }
  const r = await req('POST', '/auth/login', { phone, password });
  if (!r.success) { errEl.textContent = r.message || '登录失败'; return; }
  if (!r.data.user.isAdmin) { errEl.textContent = '该账号不是管理员'; return; }
  sessionStorage.setItem('hm_admin_token', r.data.token);
  sessionStorage.setItem('hm_admin_user', JSON.stringify(r.data.user));
  enterMain();
}

function enterMain() {
  const u = JSON.parse(sessionStorage.getItem('hm_admin_user') || '{}');
  document.getElementById('whoami').textContent = u.nickname || u.phone || '';
  show('main');
  loadUsers(1);
}

/* ── 分页状态 ── */
const page = { users: 1, payments: 1, adj: 1, ann: 1 };
const SIZE = 20;

/* ── 用户管理 ── */
async function loadUsers(p) {
  page.users = p;
  const kw = encodeURIComponent(document.getElementById('users-keyword').value.trim());
  const r = await req('GET', `/admin/users?page=${p}&pageSize=${SIZE}${kw ? '&keyword=' + kw : ''}`);
  if (!r.success) return;
  const { list, total } = r.data;
  const tb = document.getElementById('users-tbody');
  tb.innerHTML = '';
  for (const u of list) {
    const tr = document.createElement('tr');
    tr.innerHTML = `<td>${u.id}</td><td>${esc(u.phone)}</td><td>${esc(u.nickname)}</td>
      <td>${u.balance}</td><td>${flag(u.isRestricted)}</td><td>${flag(u.isPaidUser)}</td><td>${flag(u.isAdmin)}</td>
      <td>${(u.createdAt || '').slice(0, 10)}</td><td class="ops"></td>`;
    const ops = tr.querySelector('.ops');
    ops.append(
      mkBtn('受限', u.isRestricted, () => patchUser(u.id, 'isRestricted', u.isRestricted ? 0 : 1)),
      mkBtn('会员', u.isPaidUser, () => patchUser(u.id, 'isPaidUser', u.isPaidUser ? 0 : 1)),
      mkBtn('管理员', u.isAdmin, () => {
        if (u.isAdmin && !confirm(`确定取消 ${u.nickname} 的管理员权限？`)) return;
        patchUser(u.id, 'isAdmin', u.isAdmin ? 0 : 1);
      }),
    );
    tb.append(tr);
  }
  renderPager('users', p, total);
}

async function patchUser(id, field, value) {
  const r = await req('PATCH', `/admin/users/${id}`, { [field]: value });
  toast(r.message || (r.success ? '已更新' : '更新失败'), !r.success);
  if (r.success) loadUsers(page.users);
}

/* ── 交费总览 ── */
async function loadPayments(p) {
  page.payments = p;
  const uid = document.getElementById('pay-userid').value.trim();
  const from = document.getElementById('pay-from').value;
  const to = document.getElementById('pay-to').value;
  const q = new URLSearchParams({ page: p, pageSize: SIZE });
  if (uid) q.set('userId', uid);
  if (from) q.set('from', from);
  if (to) q.set('to', to);
  const r = await req('GET', '/admin/payments?' + q);
  if (!r.success) return;
  const { list, total } = r.data;
  const tb = document.getElementById('pay-tbody');
  tb.innerHTML = '';
  for (const x of list) {
    const tr = document.createElement('tr');
    tr.innerHTML = `<td>${x.id}</td><td>${esc(x.nickname)}(#${x.userId})</td><td>${x.amount}</td>
      <td>${x.paidAt}</td><td>${esc(x.note || '')}</td><td>${x.status ? '有效' : '已作废'}</td>
      <td>${esc(x.recordedByNickname || '')}</td><td></td>`;
    if (x.status) {
      const td = tr.querySelector('td:last-child');
      td.append(mkBtn('作废', false, () => voidPayment(x.id)));
    }
    tb.append(tr);
  }
  renderPager('payments', p, total);
}

async function voidPayment(id) {
  if (!confirm(`作废交费记录 #${id}？积分将实时回退。`)) return;
  const r = await req('PUT', `/points/payments/${id}/void`);
  toast(r.message || (r.success ? '已作废' : '失败'), !r.success);
  if (r.success) loadPayments(page.payments);
}

/* ── 封禁管理 ── */
async function loadBans() {
  const [ip, dev] = await Promise.all([
    req('GET', '/admin/bans/ip'),
    req('GET', '/admin/bans/device'),
  ]);
  const ipTb = document.getElementById('ban-ip-tbody');
  ipTb.innerHTML = '';
  for (const b of (ip.data || [])) {
    const tr = document.createElement('tr');
    tr.innerHTML = `<td>${esc(b.ip)}</td><td>${esc(b.reason)}</td><td>${b.hits}</td><td>${fmtTs(b.expiresAt)}</td><td></td>`;
    tr.querySelector('td:last-child').append(mkBtn('解除', false, async () => {
      const r = await req('DELETE', '/admin/bans/ip/' + encodeURIComponent(b.ip));
      toast(r.message || '', !r.success); loadBans();
    }));
    ipTb.append(tr);
  }
  const devTb = document.getElementById('ban-dev-tbody');
  devTb.innerHTML = '';
  for (const b of (dev.data || [])) {
    const tr = document.createElement('tr');
    tr.innerHTML = `<td>${esc(b.deviceId.slice(0, 12))}…</td><td>${esc(b.reason)}</td><td>${b.hits}</td><td>${b.expiresAt ? fmtTs(b.expiresAt) : '永久'}</td><td></td>`;
    tr.querySelector('td:last-child').append(mkBtn('解除', false, async () => {
      const r = await req('DELETE', '/admin/bans/device/' + encodeURIComponent(b.deviceId));
      toast(r.message || '', !r.success); loadBans();
    }));
    devTb.append(tr);
  }
}

async function addIpBan() {
  const ip = document.getElementById('ban-ip').value.trim();
  if (!ip) return toast('请输入 IP', true);
  const r = await req('POST', '/admin/bans/ip', { ip, reason: document.getElementById('ban-ip-reason').value.trim(), ttlHours: Number(document.getElementById('ban-ip-ttl').value) || 24 });
  toast(r.message || '', !r.success); if (r.success) loadBans();
}

async function addDevBan() {
  const deviceId = document.getElementById('ban-dev').value.trim();
  if (!deviceId) return toast('请输入设备指纹', true);
  const permanent = document.getElementById('ban-dev-perm').checked;
  const r = await req('POST', '/admin/bans/device', { deviceId, reason: document.getElementById('ban-dev-reason').value.trim(), permanent });
  toast(r.message || '', !r.success); if (r.success) loadBans();
}

/* ── 积分调整 ── */
async function submitAdjust() {
  const userId = Number(document.getElementById('adj-userid').value);
  const delta = Number(document.getElementById('adj-delta').value);
  if (!userId || !delta) return toast('用户ID 与 积分变动 均需非空且变动非零', true);
  const r = await req('POST', '/admin/points/adjust', { userId, delta, reason: document.getElementById('adj-reason').value.trim() });
  toast(r.message || '', !r.success);
  if (r.success) { document.getElementById('adj-delta').value = ''; loadAdjustments(1); }
}

async function loadAdjustments(p) {
  page.adj = p;
  const r = await req('GET', `/admin/points/adjustments?page=${p}&pageSize=${SIZE}`);
  if (!r.success) return;
  const tb = document.getElementById('adj-tbody');
  tb.innerHTML = '';
  for (const a of (r.data || [])) {
    const tr = document.createElement('tr');
    const cls = a.delta > 0 ? 'pos' : 'neg';
    tr.innerHTML = `<td>${a.id}</td><td>${esc(a.nickname)}(#${a.userId})</td>
      <td class="${cls}">${a.delta > 0 ? '+' : ''}${a.delta}</td><td>${esc(a.reason || '')}</td>
      <td>${esc(a.operatorNickname || '')}</td><td>${(a.createdAt || '').slice(0, 16)}</td>`;
    tb.append(tr);
  }
}

/* ── 系统公告 ── */
async function submitAnnouncement() {
  const title = document.getElementById('ann-title').value.trim();
  const body = document.getElementById('ann-body').value.trim();
  if (!title) return toast('公告标题不能为空', true);
  const r = await req('POST', '/admin/announcements', { title, body });
  toast(r.message || '', !r.success);
  if (r.success) { document.getElementById('ann-title').value = ''; document.getElementById('ann-body').value = ''; loadAnnouncements(1); }
}

async function loadAnnouncements(p) {
  page.ann = p;
  const r = await req('GET', `/admin/announcements?page=${p}&pageSize=${SIZE}`);
  if (!r.success) return;
  const { list, total } = r.data;
  const tb = document.getElementById('ann-tbody');
  tb.innerHTML = '';
  for (const a of (list || [])) {
    const tr = document.createElement('tr');
    tr.innerHTML = `<td>${a.id}</td><td>${esc(a.title)}</td><td>${esc(a.body || '')}</td>
      <td>${esc(a.publisherNickname || '')}</td><td>${(a.createdAt || '').slice(0, 16)}</td>`;
    tb.append(tr);
  }
  renderPager('ann', p, total);
}

/* ── 工具 ── */
function mkBtn(text, active, onClick) {
  const b = document.createElement('button');
  b.className = 'chip' + (active ? ' on' : '');
  b.textContent = text;
  b.onclick = onClick;
  return b;
}
function flag(v) { return v ? '<span class="on-dot">●</span>' : '<span class="off-dot">○</span>'; }
function renderPager(key, p, total) {
  const pages = Math.max(1, Math.ceil(total / SIZE));
  const info = document.getElementById(key === 'payments' ? 'pay-pageinfo' : key + '-pageinfo');
  if (info) info.textContent = `第 ${p} / ${pages} 页 · 共 ${total} 条`;
  const prev = document.getElementById(key === 'payments' ? 'pay-prev' : key + '-prev');
  const next = document.getElementById(key === 'payments' ? 'pay-next' : key + '-next');
  if (prev) prev.disabled = p <= 1;
  if (next) next.disabled = p >= pages;
}
function fmtTs(ms) { return ms ? new Date(Number(ms)).toLocaleString('zh-CN') : ''; }
function esc(s) { return String(s == null ? '' : s).replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c])); }

/* ── 事件绑定 ── */
document.getElementById('login-btn').onclick = doLogin;
document.getElementById('login-password').addEventListener('keydown', (e) => { if (e.key === 'Enter') doLogin(); });
document.getElementById('logout-btn').onclick = logout;
document.getElementById('users-search').onclick = () => loadUsers(1);
document.getElementById('users-prev').onclick = () => loadUsers(page.users - 1);
document.getElementById('users-next').onclick = () => loadUsers(page.users + 1);
document.getElementById('pay-search').onclick = () => loadPayments(1);
document.getElementById('pay-prev').onclick = () => loadPayments(page.payments - 1);
document.getElementById('pay-next').onclick = () => loadPayments(page.payments + 1);
document.getElementById('ban-ip-add').onclick = addIpBan;
document.getElementById('ban-dev-add').onclick = addDevBan;
document.getElementById('adj-submit').onclick = submitAdjust;
document.getElementById('adj-prev').onclick = () => loadAdjustments(page.adj - 1);
document.getElementById('adj-next').onclick = () => loadAdjustments(page.adj + 1);
document.getElementById('ann-submit').onclick = submitAnnouncement;
document.getElementById('ann-prev').onclick = () => loadAnnouncements(page.ann - 1);
document.getElementById('ann-next').onclick = () => loadAnnouncements(page.ann + 1);

const loaders = { users: () => loadUsers(page.users), payments: () => loadPayments(page.payments), bans: loadBans, points: () => loadAdjustments(1), announcements: () => loadAnnouncements(1) };
document.querySelectorAll('#tabs button').forEach((b) => {
  b.onclick = () => {
    document.querySelectorAll('#tabs button').forEach((x) => x.classList.remove('active'));
    b.classList.add('active');
    document.querySelectorAll('main section').forEach((s) => s.classList.add('hidden'));
    document.getElementById('tab-' + b.dataset.tab).classList.remove('hidden');
    loaders[b.dataset.tab]();
  };
});

/* ── 启动：有 token 则直接进入 ── */
(async () => {
  if (!token()) { show('login'); return; }
  const me = await req('GET', '/points/me');
  if (me.success) enterMain(); else logout();
})();
