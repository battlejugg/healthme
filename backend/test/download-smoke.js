/**
 * 扫码下载功能后端接口冒烟测试
 * 用法: node test/download-smoke.js   （需 http 服务已在 9090 运行）
 * 覆盖: GET /api/v1/download/qrcode（data URL/PNG 魔数/自定义 url 透传）
 *       GET /api/v1/download/page（HTML 落地页含下载按钮）
 *       GET /api/v1/download/apk（附件头 + ZIP 魔数 + 体积）
 */
const http = require('http');

const BASE = 'http://127.0.0.1:9090';
let passed = 0;
let failed = 0;

function ok(cond, name) {
  if (cond) { passed++; console.log(`  ✓ ${name}`); }
  else { failed++; console.log(`  ✗ ${name}`); }
}

function get(path, { raw = false } = {}) {
  return new Promise((resolve, reject) => {
    http.get(BASE + path, (res) => {
      const chunks = [];
      res.on('data', (c) => chunks.push(c));
      res.on('end', () => {
        const buf = Buffer.concat(chunks);
        resolve({ status: res.statusCode, headers: res.headers, body: raw ? buf : buf.toString('utf8') });
      });
    }).on('error', reject);
  });
}

async function testQrcode() {
  console.log('\n=== GET /api/v1/download/qrcode ===');
  const r = await get('/api/v1/download/qrcode');
  ok(r.status === 200, `HTTP 200（实际 ${r.status}）`);
  const j = JSON.parse(r.body);
  ok(j.success === true, 'success=true');
  ok(typeof j.data.qrImage === 'string' && j.data.qrImage.startsWith('data:image/png;base64,'), 'qrImage 为 PNG data URL');
  ok(/^https?:\/\/.+\/api\/v1\/download\/page$/.test(j.data.downloadUrl), `downloadUrl 指向落地页（${j.data.downloadUrl}）`);
  ok(j.data.pageUrl === j.data.downloadUrl, 'pageUrl 与 downloadUrl 一致');

  // 解码 data URL 校验 PNG 魔数
  const b64 = j.data.qrImage.split(',')[1];
  const png = Buffer.from(b64, 'base64');
  ok(png.length > 100, `PNG 字节数合理（${png.length}）`);
  ok(png[0] === 0x89 && png[1] === 0x50 && png[2] === 0x4e && png[3] === 0x47, 'PNG 魔数 89 50 4E 47');

  // 自定义 url 透传
  const r2 = await get('/api/v1/download/qrcode?url=' + encodeURIComponent('https://example.com/app.apk'));
  const j2 = JSON.parse(r2.body);
  ok(j2.success === true && j2.data.downloadUrl === 'https://example.com/app.apk', 'url 查询参数透传进二维码');
  const png2 = Buffer.from(j2.data.qrImage.split(',')[1], 'base64');
  ok(png2[0] === 0x89, '自定义 url 仍产出合法 PNG');
}

async function testPage() {
  console.log('\n=== GET /api/v1/download/page ===');
  const r = await get('/api/v1/download/page');
  ok(r.status === 200, `HTTP 200（实际 ${r.status}）`);
  ok((r.headers['content-type'] || '').includes('text/html'), 'Content-Type 为 HTML');
  ok(r.body.includes('下载 Android APK'), '页面含 APK 下载按钮');
  ok(r.body.includes('/api/v1/download/apk'), '按钮链接指向 apk 接口');
  ok(r.body.includes('<html') && r.body.includes('</html>'), '完整 HTML 文档');
}

async function testApk() {
  console.log('\n=== GET /api/v1/download/apk ===');
  const r = await get('/api/v1/download/apk', { raw: true });
  if (r.status === 200) {
    ok(true, 'HTTP 200');
    const cd = r.headers['content-disposition'] || '';
    ok(cd.includes('attachment') && cd.includes('healthme-debug.apk'), `附件下载头（${cd}）`);
    ok(r.body.length > 1024 * 1024, `APK 体积合理（${(r.body.length / 1024 / 1024).toFixed(1)}MB）`);
    ok(r.body[0] === 0x50 && r.body[1] === 0x4b, 'ZIP 魔数 PK（APK 合法）');
  } else {
    ok(false, `HTTP ${r.status}（public/healthme-debug.apk 未部署？）`);
  }
}

(async () => {
  try {
    await testQrcode();
    await testPage();
    await testApk();
    console.log(`\n结果: ${passed} 通过 / ${failed} 失败`);
    process.exit(failed ? 1 : 0);
  } catch (e) {
    console.error('FATAL:', e.message);
    process.exit(2);
  }
})();
