/**
 * 注册/登录风控参数集中配置
 *
 * 所有阈值支持环境变量覆盖（便于真机联调时放宽），生产默认值见下。
 * 规则说明与运维申诉流程见 backend/SECURITY.md。
 */
const num = (v, d) => (v === undefined || v === '' ? d : Number(v));

module.exports = {
  // ── 号段情报 ──────────────────────────────────────────────
  // MVNO 虚拟运营商转售号段：允许注册但账号标记受限（isRestricted=1）
  VIRTUAL_PREFIXES: ['170', '171', '162', '165', '166', '167'],
  // 物联网卡号段：几乎全部为黑产渠道，发码阶段直接拒绝
  IOT_PREFIXES: ['140', '141', '142', '143', '144', '146', '148', '149'],

  // ── 行为 / 速度检测 ───────────────────────────────────────
  BOT_MIN_SECONDS: num(process.env.RISK_BOT_MIN_SECONDS, 3),   // 发码→注册最小可信间隔（秒）
  IP_MAX_ACCOUNTS_24H: num(process.env.RISK_IP_MAX_ACCOUNTS, 5), // 同 IP 24h 成功注册账号数上限
  GLOBAL_HOURLY_MAX: num(process.env.RISK_GLOBAL_HOURLY_MAX, 50), // 全站 1h 注册量熔断阈值
  IP_BAN_TTL_MS: 24 * 3600 * 1000,                              // IP 拉黑时长

  // ── 登录防爆破 ────────────────────────────────────────────
  LOGIN_FAIL_WINDOW_MS: num(process.env.RISK_LOGIN_FAIL_WINDOW_MIN, 15) * 60 * 1000, // 单账号失败统计窗口
  LOGIN_FAIL_MAX: num(process.env.RISK_LOGIN_FAIL_MAX, 5),    // 窗口内失败次数上限（达到即锁定）
  LOGIN_FAIL_IP_WINDOW_MS: num(process.env.RISK_LOGIN_FAIL_IP_WINDOW_MIN, 60) * 60 * 1000, // 单 IP 失败统计窗口
  LOGIN_FAIL_IP_MAX: num(process.env.RISK_LOGIN_FAIL_IP_MAX, 30), // 窗口内 IP 失败次数上限

  // ── 蜜罐与客户端特征 ──────────────────────────────────────
  // 真实 App 请求体从不包含这些字段；脚本常把整表单一股脑 POST 过来
  HONEYPOT_FIELDS: ['website', 'url', 'ref', 'fax'],
  // App 端 OkHttp 默认 UA 形如 okhttp/4.12.0；缺失只记风险分，不单独拒绝
  EXPECTED_UA_KEYWORD: process.env.RISK_UA_KEYWORD || 'okhttp',

  // ── Phase 2：设备指纹 ─────────────────────────────────────
  // 同一设备 7 天内允许注册的账号数（超出判定批量注册，设备永久拉黑）
  DEVICE_MAX_ACCOUNTS_7D: num(process.env.RISK_DEVICE_MAX_ACCOUNTS, 1),
  // 设备拉黑时长；null = 永久（设备维度语义与 IP 的 24h TTL 不同）
  DEVICE_BAN_TTL_MS: null,

  // ── Phase 2：图形人机验证码 ───────────────────────────────
  // 强制策略三态（详见 SECURITY.md）：
  //   'off'  —— 紧急回滚开关，完全不校验图形码
  //   'caps' —— 灰度期：仅对声明 captcha 能力的客户端强制（旧 App 自动降级）
  //   'all'  —— 终态：无条件强制。灰度结束后必须切到此值，否则脚本省略 header 即可绕过
  CAPTCHA_ENFORCE: process.env.RISK_CAPTCHA_ENFORCE || 'caps',
  CAPTCHA_LENGTH: num(process.env.RISK_CAPTCHA_LENGTH, 4),
  CAPTCHA_TTL_MS: 5 * 60 * 1000,
  CAPTCHA_MAX_ATTEMPTS: 5,
  CAPTCHA_MAX_PER_IP_HOUR: num(process.env.RISK_CAPTCHA_MAX_PER_IP_HOUR, 60),
};
