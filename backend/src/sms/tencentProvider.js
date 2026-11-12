/**
 * 腾讯云短信 provider（SendSms, sms.tencentcloudapi.com, API 3.0 TC3-HMAC-SHA256 签名）
 *
 * 使用 Node 内置 crypto/https 实现，零额外依赖。
 *
 * .env 配置：
 *   SMS_PROVIDER=tencent
 *   TENCENT_SMS_SECRET_ID=xxx
 *   TENCENT_SMS_SECRET_KEY=xxx
 *   TENCENT_SMS_SDK_APP_ID=1400xxxxxx
 *   TENCENT_SMS_SIGN_NAME=短信签名（如：健康我）
 *   TENCENT_SMS_TEMPLATE_ID=248xxxx           # 模板需含 {1} 验证码变量
 *   TENCENT_SMS_REGION=ap-guangzhou           # 可选，默认 ap-guangzhou
 */
const crypto = require('crypto');
const https = require('https');

const HOST = 'sms.tencentcloudapi.com';
const SERVICE = 'sms';
const VERSION = '2021-01-11';
const ACTION = 'SendSms';

function sha256hex(data) {
  return crypto.createHash('sha256').update(data).digest('hex');
}

function hmac(key, data) {
  return crypto.createHmac('sha256', key).update(data).digest();
}

function getConfig() {
  return {
    secretId: process.env.TENCENT_SMS_SECRET_ID || '',
    secretKey: process.env.TENCENT_SMS_SECRET_KEY || '',
    sdkAppId: process.env.TENCENT_SMS_SDK_APP_ID || '',
    signName: process.env.TENCENT_SMS_SIGN_NAME || '',
    templateId: process.env.TENCENT_SMS_TEMPLATE_ID || '',
    region: process.env.TENCENT_SMS_REGION || 'ap-guangzhou'
  };
}

function request(payload, headers) {
  return new Promise((resolve, reject) => {
    const body = JSON.stringify(payload);
    const req = https.request(
      {
        hostname: HOST,
        path: '/',
        method: 'POST',
        // 必须与 canonicalRequest 中的 content-type 完全一致，否则 TC3 签名校验失败
        headers: { 'Content-Type': 'application/json; charset=utf-8', ...headers, 'Content-Length': Buffer.byteLength(body) },
        timeout: 8000
      },
      res => {
        let text = '';
        res.on('data', c => (text += c));
        res.on('end', () => {
          try {
            resolve(JSON.parse(text));
          } catch (e) {
            reject(new Error(`腾讯云短信响应解析失败: ${text.slice(0, 200)}`));
          }
        });
      }
    );
    req.on('error', reject);
    req.on('timeout', () => req.destroy(new Error('腾讯云短信请求超时')));
    req.write(body);
    req.end();
  });
}

module.exports = {
  name: 'tencent',
  isConfigured() {
    const c = getConfig();
    return Boolean(c.secretId && c.secretKey && c.sdkAppId && c.signName && c.templateId);
  },
  async send(phone, code) {
    const c = getConfig();
    const payload = {
      PhoneNumberSet: [`+86${phone}`],
      SmsSdkAppId: c.sdkAppId,
      SignName: c.signName,
      TemplateId: c.templateId,
      TemplateParamSet: [code]
    };

    const timestamp = Math.floor(Date.now() / 1000);
    const date = new Date(timestamp * 1000).toISOString().slice(0, 10);
    const canonicalRequest = [
      'POST',
      '/',
      '',
      `content-type:application/json; charset=utf-8\nhost:${HOST}\n`,
      'content-type;host',
      sha256hex(JSON.stringify(payload))
    ].join('\n');

    const credentialScope = `${date}/${SERVICE}/tc3_request`;
    const stringToSign = ['TC3-HMAC-SHA256', timestamp, credentialScope, sha256hex(canonicalRequest)].join('\n');

    const secretDate = hmac('TC3' + c.secretKey, date);
    const secretService = hmac(secretDate, SERVICE);
    const secretSigning = hmac(secretService, 'tc3_request');
    const signature = crypto.createHmac('sha256', secretSigning).update(stringToSign).digest('hex');

    const headers = {
      Authorization: `TC3-HMAC-SHA256 Credential=${c.secretId}/${credentialScope}, SignedHeaders=content-type;host, Signature=${signature}`,
      'X-TC-Action': ACTION,
      'X-TC-Version': VERSION,
      'X-TC-Timestamp': String(timestamp),
      'X-TC-Region': c.region
    };

    const res = await request(payload, headers);
    const resp = res && res.Response;
    const okSet = resp && Array.isArray(resp.SendStatusSet) && resp.SendStatusSet[0];
    if (okSet && String(okSet.Code).toUpperCase() === 'OK') {
      return { ok: true };
    }
    console.error(`❌ 腾讯云短信发送失败: ${okSet && okSet.Code} ${okSet && okSet.Message}`);
    return { ok: false, message: (okSet && okSet.Message) || '短信发送失败' };
  }
};
