/**
 * 扫码下载功能后端路由逻辑单元测试（纯逻辑，无需启动服务）
 * 用法: node test/download-unit.js
 * 覆盖: buildDownloadPage 的 APK 按钮分支、二维码 PNG 生成、data URL 解码
 */
const assert = require('assert');
const { buildDownloadPage, QRCode } = require('../src/routes/download');

let passed = 0;
let failed = 0;
function ok(cond, name) {
  if (cond) { passed++; console.log(`  ✓ ${name}`); }
  else { failed++; console.log(`  ✗ ${name}`); }
}

console.log('=== buildDownloadPage ===');
const withApk = buildDownloadPage(true);
ok(withApk.startsWith('<!DOCTYPE html>'), 'hasApk=true 返回完整 HTML 文档');
ok(withApk.includes('下载 Android APK'), 'hasApk=true 含下载按钮文本');
ok(withApk.includes('href="/api/v1/download/apk"'), 'hasApk=true 按钮链接指向 apk 接口');
ok(!withApk.includes('APK 文件暂未部署'), 'hasApk=true 不显示未部署提示');

const withoutApk = buildDownloadPage(false);
ok(withoutApk.includes('APK 文件暂未部署'), 'hasApk=false 显示未部署提示');
ok(!withoutApk.includes('下载 Android APK'), 'hasApk=false 不渲染下载按钮');
ok(withoutApk.includes('HealthMe'), 'hasApk=false 仍含品牌标题');

(async () => {
  console.log('\n=== QRCode 生成 ===');
  const url = 'http://127.0.0.1:9090/api/v1/download/page';
  const dataUrl = await QRCode.toDataURL(url, { width: 300, margin: 2 });
  ok(typeof dataUrl === 'string' && dataUrl.startsWith('data:image/png;base64,'), '返回 PNG data URL');

  const png = Buffer.from(dataUrl.split(',')[1], 'base64');
  ok(png.length > 100, `PNG 字节数合理（${png.length}）`);
  ok(png[0] === 0x89 && png[1] === 0x50 && png[2] === 0x4e && png[3] === 0x47, 'PNG 魔数 89 50 4E 47');

  // 不同 URL 生成不同二维码
  const dataUrl2 = await QRCode.toDataURL('https://example.com/app.apk', { width: 300, margin: 2 });
  ok(dataUrl2 !== dataUrl, '不同输入 URL 产出不同二维码');

  console.log(`\n结果: ${passed} 通过 / ${failed} 失败`);
  process.exit(failed ? 1 : 0);
})().catch((e) => { console.error('FATAL:', e.message); process.exit(2); });
