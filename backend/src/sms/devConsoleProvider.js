/**
 * 开发模式短信 provider：不真实发送，验证码写入服务端日志
 * （logs/server.log 中可查到，仅供开发/测试环境使用）
 */
const PURPOSE_LABELS = {
  register: '注册',
  forgot_password: '找回密码'
};

module.exports = {
  name: 'devConsole',
  isConfigured() {
    return true;
  },
  async send(phone, code, purpose) {
    const label = PURPOSE_LABELS[purpose] || purpose;
    console.log(`📲 [开发短信][${label}] phone=${phone} code=${code}（5分钟内有效）`);
    return { ok: true };
  }
};
