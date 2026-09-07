/**
 * 短信发送 Provider 接口约定
 *
 * 每个 provider 导出：
 *   name: string
 *   isConfigured(): boolean          // 配置是否齐全（不齐全时工厂回退 devConsole）
 *   send(phone, code, purpose): Promise<{ok: boolean, message?: string}>
 */
module.exports = {};
