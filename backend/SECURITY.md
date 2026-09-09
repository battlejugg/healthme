# 注册 / 登录风控规则说明（运维手册）

后端实现，Phase 1 规则 App 端零改动；Phase 2（规则 9/10）需要新版 App 上报设备指纹并展示图形验证码（通过 `X-Client-Caps` 能力协商向后兼容旧版）。核心文件：
- `src/config/riskConfig.js` —— 全部阈值（支持环境变量覆盖）
- `src/services/securityService.js` —— 号段情报、IP/设备拉黑、注册风险评估、审计、登录防爆破
- `src/services/captchaService.js` + `captchaImage.js` —— 图形人机验证码（纯 JS PNG 渲染，零依赖）
- `src/services/verificationCodeService.js` —— 发码闸门 + 验证码一次性消费（meta 携带发码时刻/设备供时序与设备检测）
- `src/routes/auth.js` —— `/captcha`、`/send-code`、`/register`、`/login` 接入风控

## 防护规则

| # | 规则 | 判定 | 处置 |
|---|------|------|------|
| 1 | 物联网卡号段 | 手机号前缀 ∈ 140-144/146/148/149 | 发码直接拒绝 |
| 2 | MVNO 虚拟号段 | 前缀 ∈ 170/171/162/165/166/167 | 允许注册，`users.isRestricted=1`（登录 403） |
| 3 | 脚本时序 | 发码→注册间隔 < `RISK_BOT_MIN_SECONDS`（默认 3s） | 403 + IP 拉黑 24h + 设备永久拉黑 |
| 4 | 蜜罐字段 | 注册请求体出现 `website`/`url`/`ref`/`fax` | 403 + IP 拉黑 24h + 设备永久拉黑 |
| 5 | 非 App 客户端 | UA 不含 `okhttp` | 仅记录 `bad_ua` 风险分（与 3/4 组合才拉黑） |
| 6 | IP 批量注册 | 同 IP 24h 成功注册 ≥ `RISK_IP_MAX_ACCOUNTS`（默认 5） | 403 + IP 拉黑 24h |
| 7 | 全站熔断 | 1h 注册量 ≥ `RISK_GLOBAL_HOURLY_MAX`（默认 50） | 拒绝新注册 + server.log 告警 |
| 8 | 登录防爆破 | 单账号 15min 内 5 次密码错误 / 单 IP 1h 内 30 次失败（滑动窗口） | 429 锁定（DB 计数 `login_fails`，跨进程共享、重启不清零） |
| 9 | 设备批量注册 | 同 `X-Device-Id` 7 天成功注册 ≥ `RISK_DEVICE_MAX_ACCOUNTS`（默认 1）；或设备已在 `device_bans` | 403 + **设备永久拉黑**（换 IP 无效） |
| 10 | 图形人机验证码 | 声明 `captcha` 能力的客户端发码前必须先通过 `/captcha` 图形码（一次性、绑定 ip+deviceId） | 400 图形码错误/过期 |

既有规则保留：验证码服务端生成/一次性消费、60s 重发间隔、单号 5/h 与 10/d、单 IP 30/h。

## Phase 2 客户端约定

新版 App（versionCode ≥ 2）在所有认证请求携带：

| Header | 值 | 说明 |
|---|---|---|
| `X-Device-Id` | 32 位 hex（sha256(ANDROID_ID+机型) 前 32 位，首启固化） | 设备维度追踪；格式非法按未上报处理 |
| `X-Client-Caps` | `captcha,device` | 能力声明，决定规则 10 是否强制 |
| `X-App-Version` | `1.1` | 灰度可观测性 |

### `RISK_CAPTCHA_ENFORCE` 三态（灰度运维关键）

| 值 | 行为 | 使用时机 |
|---|---|---|
| `caps`（默认） | 仅对带 `captcha` 能力声明的客户端强制图形码，旧 App 自动降级为 Phase 1 行为 | **灰度期**：新旧 App 共存 |
| `all` | 无条件强制（省略 header 也会被 400 拒绝） | **终态**：全量升级后必须切换，否则脚本省略 header 即可绕过规则 10 |
| `off` | 完全不校验图形码 | 紧急回滚（图形码服务故障时） |

修改方式：`backend/.env` 设 `RISK_CAPTCHA_ENFORCE=all` → `Get-Process node | Stop-Process -Force`（守护脚本 5 秒拉起）。

**灰度收尾清单**：确认线上 `X-App-Version < 1.1` 的请求占比归零（看 server.log / registration_log ua 分布）→ 切 `all` → 观察一周。

设备拉黑误伤申诉：`unban-device <deviceId>`（deviceId 从 `reg` 审计输出的 `dev=` 列获取）。

## 数据表

- `security_bans`：IP 拉黑（reason/hits/expiresAt，TTL 24h）
- `device_bans`：设备拉黑（Phase 2；`expiresAt = NULL` 表示永久，与 IP 语义不同故独立建表）
- `captchas`：图形验证码（Phase 2；答案只存服务端，5min 过期、5 次尝试、一次性消费、绑定 ip+deviceId）
- `verification_codes`：手机验证码（Phase 2 起含 `deviceId` 列）
- `registration_log`：注册审计（phone/ip/ua/flags/outcome/deviceId），`outcome ∈ ok|restricted|blocked|rejected_code`

## 误伤申诉处理

```bash
cd backend
node scripts/security-admin.js bans              # 查看有效 IP 拉黑
node scripts/security-admin.js unban <ip>        # 解除某 IP
node scripts/security-admin.js unban --all       # 清空 IP 拉黑
node scripts/security-admin.js device-bans       # 查看设备拉黑（Phase 2）
node scripts/security-admin.js unban-device <deviceId>  # 解除某设备
node scripts/security-admin.js unban-device --all       # 清空设备拉黑
node scripts/security-admin.js restricted        # 查看受限账号
node scripts/security-admin.js allow <phone>     # 解除账号受限
node scripts/security-admin.js reg 50            # 最近 50 条注册审计（含 dev= 列）
```

⚠️ 服务运行时改库需先停 node，跑完 `schtasks /run /tn HealthMe-Backend` 重启。

## 已知局限与 Phase 3

- **ANDROID_ID 可被改机框架/Xposed 伪造**；设备指纹定位是"提高批量成本"，非绝对身份。Phase 3 可上 Play Integrity API（需 Google Play 分发，华为渠道不适用）。
- **点阵 PNG 抗 OCR 有限**，打码平台可解。Phase 3 若需更强：接商业滑块/无感验证，或图形码与设备风险分联动做一次性挑战。
- **`caps` 协商可被省略 header 绕过** → 灰度结束后必须切 `CAPTCHA_ENFORCE=all`（见上方收尾清单）。
- 未做：ProGuard 混淆（deviceId 算法可被反编译提取）、证书绑定、请求签名（防重放）。
- 接真实短信网关后可加运营商三要素核验，是最可靠的虚拟号识别手段。
