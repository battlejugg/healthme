/**
 * 阿里云短信 provider（dysmsapi）
 *
 * 使用 Node 内置 crypto/https 实现 RPC 风格签名（HMAC-SHA1），零额外依赖。
 *
 * .env 配置：
 *   SMS_PROVIDER=aliyun
 *   ALIYUN_SMS_ACCESS_KEY_ID=xxx
 *   ALIYUN_SMS_ACCESS_KEY_SECRET=xxx
 *   ALIYUN_SMS_SIGN_NAME=短信签名（如：健康我）
 *   ALIYUN_SMS_TEMPLATE_CODE=SMS_123456789   # 模板需含 ${code} 变量
 */
const crypto = require('crypto');
const https = require('https');
const querystring = require('querystring');

const HOST = 'dysmsapi.aliyuncs.com';

function percentEncode(str) {
  return encodeURIComponent(str)
    .replace(/!/g, '%21')
    .replace(/'/g, '%27')
    .replace(/\(/g, '%28')
    .replace(/\)/g, '%29')
    .replace(/\*/g, '%2A');
}

function getConfig() {
  return {
    accessKeyId: process.env.ALIYUN_SMS_ACCESS_KEY_ID || '',
    accessKeySecret: process.env.ALIYUN_SMS_ACCESS_KEY_SECRET || '',
    signName: process.env.ALIYUN_SMS_SIGN_NAME || '',
    templateCode: process.env.ALIYUN_SMS_TEMPLATE_CODE || ''
  };
}

function request(params) {
  return new Promise((resolve, reject) => {
    const req = https.request(
      {
        hostname: HOST,
        path: `/?${querystring.stringify(params)}`,
        method: 'GET',
        timeout: 8000
      },
      res => {
        let body = '';
        res.on('data', c => (body += c));
        res.on('end', () => {
          try {
            resolve(JSON.parse(body));
          } catch (e) {
            reject(new Error(`阿里云短信响应解析失败: ${body.slice(0, 200)}`));
          }
        });
      }
    );
    req.on('error', reject);
    req.on('timeout', () => {
      req.destroy(new Error('阿里云短信请求超时'));
    });
    req.end();
  });
}

module.exports = {
  name: 'aliyun',
  isConfigured() {
    const c = getConfig();
    return Boolean(c.accessKeyId && c.accessKeySecret && c.signName && c.templateCode);
  },
  async send(phone, code) {
    const c = getConfig();
    const params = {
      AccessKeyId: c.accessKeyId,
      Action: 'SendSms',
      Format: 'JSON',
      PhoneNumbers: phone,
      RegionId: 'cn-hangzhou',
      SignName: c.signName,
      SignatureMethod: 'HMAC-SHA1',
      SignatureNonce: crypto.randomUUID(),
      SignatureVersion: '1.0',
      TemplateCode: c.templateCode,
      TemplateParam: JSON.stringify({ code }),
      Timestamp: new Date().toISOString().replace(/\.\d{3}Z$/, 'Z'),
      Version: '2017-05-25'
    };

    // RPC 签名：排序 query -> percentEncode -> StringToSign -> HMAC-SHA1
    const sorted = Object.keys(params).sort().map(k => `${percentEncode(k)}=${percentEncode(params[k])}`).join('&');
    const stringToSign = `GET&${percentEncode('/')}&${percentEncode(sorted)}`;
    const signature = crypto
      .createHmac('sha1', c.accessKeySecret + '&')
      .update(stringToSign)
      .digest('base64');
    params.Signature = signature;

    const res = await request(params);
    if (res && res.Code === 'OK') {
      return { ok: true };
    }
    console.error(`❌ 阿里云短信发送失败: ${res && res.Code} ${res && res.Message}`);
    return { ok: false, message: (res && res.Message) || '短信发送失败' };
  }
};
