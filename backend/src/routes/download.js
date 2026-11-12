const express = require('express');
const QRCode = require('qrcode');
const path = require('path');
const fs = require('fs');

const router = express.Router();

/** 落地页 HTML 构建（纯函数，便于单测） */
function buildDownloadPage(hasApk) {
  return `<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>HealthMe 下载</title>
<style>
*{margin:0;padding:0;box-sizing:border-box}
body{font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;background:linear-gradient(135deg,#667eea 0%,#764ba2 100%);min-height:100vh;display:flex;align-items:center;justify-content:center;padding:20px}
.card{background:#fff;border-radius:24px;padding:40px 32px;max-width:400px;width:100%;text-align:center;box-shadow:0 20px 60px rgba(0,0,0,.15)}
.logo{width:80px;height:80px;border-radius:20px;background:linear-gradient(135deg,#667eea,#764ba2);margin:0 auto 24px;display:flex;align-items:center;justify-content:center;font-size:36px;color:#fff;font-weight:bold}
h1{font-size:24px;color:#333;margin-bottom:8px}
.subtitle{color:#666;font-size:14px;margin-bottom:32px}
.btn{display:inline-block;padding:14px 40px;background:linear-gradient(135deg,#667eea,#764ba2);color:#fff;text-decoration:none;border-radius:12px;font-size:16px;font-weight:600;margin:8px;transition:transform .2s}
.btn:hover{transform:scale(1.05)}
.btn-secondary{background:#f0f0f0;color:#333}
.note{margin-top:24px;font-size:12px;color:#999;line-height:1.6}
.qr{margin-top:24px}
.qr canvas{border-radius:12px}
</style>
</head>
<body>
<div class="card">
  <div class="logo">H</div>
  <h1>HealthMe</h1>
  <p class="subtitle">健康生活，从这里开始</p>
  ${hasApk ? `<a class="btn" href="/api/v1/download/apk">下载 Android APK</a>` : '<p style="color:#999">APK 文件暂未部署</p>'}
  <p class="note">
    扫码或点击上方按钮下载<br>
    Android 用户需允许"安装未知来源应用"<br>
    版本：v1.0.0（调试版）
  </p>
</div>
</body>
</html>`;
}

// 下载页面（扫码后落地页）
router.get('/page', (req, res) => {
  const apkPath = path.join(__dirname, '../../public/healthme-debug.apk');
  const hasApk = fs.existsSync(apkPath);
  res.type('html').send(buildDownloadPage(hasApk));
});

// 生成二维码（返回 base64 PNG）
router.get('/qrcode', async (req, res) => {
  try {
    const baseUrl = `${req.protocol}://${req.get('host')}`;
    // 仅允许本站链接生成二维码，防止接口被用作钓鱼二维码中转
    let downloadUrl = `${baseUrl}/api/v1/download/page`;
    const raw = req.query.url;
    if (raw) {
      const s = String(raw);
      if (s.startsWith('/') && !s.startsWith('//')) {
        downloadUrl = `${baseUrl}${s}`;
      } else {
        let parsed = null;
        try { parsed = new URL(s); } catch (e) {}
        if (!parsed || (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') || parsed.host !== req.get('host')) {
          return res.status(400).json({ success: false, message: '仅允许本站链接生成二维码' });
        }
        downloadUrl = parsed.href;
      }
    }
    
    const qrDataUrl = await QRCode.toDataURL(downloadUrl, {
      width: 300,
      margin: 2,
      color: { dark: '#333333', light: '#ffffff' }
    });
    
    res.json({
      success: true,
      data: {
        qrImage: qrDataUrl,
        downloadUrl: downloadUrl,
        pageUrl: `${baseUrl}/api/v1/download/page`
      }
    });
  } catch (e) {
    res.status(500).json({ success: false, message: '二维码生成失败：' + e.message });
  }
});

// APK 直接下载
router.get('/apk', (req, res) => {
  const apkPath = path.join(__dirname, '../../public/healthme-debug.apk');
  if (fs.existsSync(apkPath)) {
    res.download(apkPath, 'healthme-debug.apk');
  } else {
    res.status(404).json({ success: false, message: 'APK 文件不存在，请将 healthme-debug.apk 放入 backend/public/ 目录' });
  }
});

module.exports = router;
module.exports.buildDownloadPage = buildDownloadPage;
module.exports.QRCode = QRCode;
