/**
 * 短信 provider 工厂
 *
 * 通过 .env 的 SMS_PROVIDER 选择实现：
 *   devConsole（默认）- 不真实发送，验证码写服务端日志
 *   aliyun            - 阿里云短信（需配置密钥，见 aliyunProvider.js 头部注释）
 *   tencent           - 腾讯云短信（需配置密钥，见 tencentProvider.js 头部注释）
 *
 * 选择的 provider 若配置不齐全，自动回退 devConsole 并打告警，保证服务可用。
 */
const devConsole = require('./devConsoleProvider');
const aliyun = require('./aliyunProvider');
const tencent = require('./tencentProvider');

const PROVIDERS = { devConsole, aliyun, tencent };

function getProvider() {
  const name = (process.env.SMS_PROVIDER || 'devConsole').trim();
  const provider = PROVIDERS[name];

  if (!provider) {
    console.warn(`⚠️ 未知 SMS_PROVIDER="${name}"，回退 devConsole`);
    return failoverOrThrow(name);
  }
  if (!provider.isConfigured()) {
    console.warn(`⚠️ SMS_PROVIDER="${name}" 配置不齐全，回退 devConsole`);
    return failoverOrThrow(name);
  }
  return provider;
}

// 非预期回退（配置错误）在生产环境直接拒绝发送，避免验证码只进日志而无人感知；
// 显式配置 SMS_PROVIDER=devConsole 属主动开发行为，不受此限制
function failoverOrThrow(name) {
  if (process.env.NODE_ENV === 'production' && name !== 'devConsole') {
    throw new Error(`SMS_PROVIDER="${name}" 在生产环境配置不可用，已拒绝发送（请检查厂商密钥配置）`);
  }
  return devConsole;
}

/**
 * 发送验证码短信
 * @returns {Promise<{ok: boolean, message?: string}>}
 */
async function sendSms(phone, code, purpose) {
  const provider = getProvider();
  try {
    return await provider.send(phone, code, purpose);
  } catch (e) {
    console.error(`❌ 短信发送异常 [${provider.name}]:`, e.message);
    return { ok: false, message: '短信发送失败，请稍后重试' };
  }
}

module.exports = { sendSms, getProvider };
