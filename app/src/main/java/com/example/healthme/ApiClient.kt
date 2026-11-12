package com.example.healthme

import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * API 调用结果：
 * - Success：后端处理成功
 * - Rejected：后端明确拒绝（验证码错误、限流、账号问题等业务错误）
 * - Unreachable：网络不可达/超时（调用方可决定是否本地兜底）
 */
sealed class ApiResult<out T> {
    data class Success<T>(val data: T) : ApiResult<T>()
    data class Rejected(val message: String) : ApiResult<Nothing>()
    object Unreachable : ApiResult<Nothing>()
}

/**
 * 后端认证接口客户端
 * 验证码由服务端生成并与手机号一一对应，注册/找回密码必须经过后端校验
 */
object ApiClient {
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    // 认证类请求固定打到权威实例，避免轮询到未启动的实例导致验证码/注册状态不一致
    private fun authUrl(path: String): String =
        ServerConfig.getPrimaryServerUrl().trimEnd('/') + "/api/v1/auth/" + path

    /**
     * Phase 2 安全头（所有认证请求统一注入）：
     * - X-Device-Id：设备指纹，后端设备维度风控/拉黑
     * - X-Client-Caps：能力声明，后端据此决定是否强制图形验证码（灰度兼容旧版）
     * - X-App-Version：灰度可观测性
     */
    private fun Request.Builder.withSecurityHeaders(): Request.Builder =
        header("X-Device-Id", runCatching { DeviceIdProvider.get() }.getOrDefault(""))
            .header("X-Client-Caps", "captcha,device")
            .header("X-App-Version", BuildConfig.VERSION_NAME)

    /** 统一解析响应：success 且 HTTP 成功 → Success；业务拒绝 → Rejected；异常 → Unreachable */
    private fun okhttp3.Response.toApiResult(): ApiResult<JsonObject> {
        val text = body?.string() ?: ""
        val json = try {
            gson.fromJson(text, JsonObject::class.java)
        } catch (e: Exception) {
            null
        }
        val success = json?.get("success")?.let { !it.isJsonNull && it.asBoolean } ?: false
        val message = json?.get("message")?.let { if (it.isJsonNull) null else it.asString } ?: "服务器错误，请稍后重试"
        return if (isSuccessful && success) {
            ApiResult.Success(json ?: JsonObject())
        } else {
            ApiResult.Rejected(message)
        }
    }

    private suspend fun post(path: String, body: Map<String, String>): ApiResult<JsonObject> =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(authUrl(path))
                    .withSecurityHeaders()
                    .post(gson.toJson(body).toRequestBody(jsonMediaType))
                    .build()
                client.newCall(request).execute().use { it.toApiResult() }
            } catch (e: Exception) {
                android.util.Log.w("ApiClient", "请求不可达: $path", e)
                ApiResult.Unreachable
            }
        }

    private suspend fun get(path: String): ApiResult<JsonObject> =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(authUrl(path))
                    .withSecurityHeaders()
                    .get()
                    .build()
                client.newCall(request).execute().use { it.toApiResult() }
            } catch (e: Exception) {
                android.util.Log.w("ApiClient", "请求不可达: $path", e)
                ApiResult.Unreachable
            }
        }

    /**
     * 登录/注册成功后保存后端会话（token + 后端用户 id + isAdmin）。
     * 积分等鉴权 API 依赖 TokenStore；响应缺字段时静默跳过（旧版后端兼容）。
     */
    fun saveSession(data: JsonObject) {
        try {
            val token = data.get("token")?.takeIf { !it.isJsonNull }?.asString ?: return
            val user = data.getAsJsonObject("user") ?: return
            val userId = user.get("id")?.asInt ?: 0
            val isAdmin = user.get("isAdmin")?.let { !it.isJsonNull && it.asBoolean } ?: false
            com.example.healthme.auth.TokenStore.save(token, userId, isAdmin)
        } catch (e: Exception) {
            android.util.Log.w("ApiClient", "保存会话失败", e)
        }
    }

    /**
     * 获取图形人机验证码（Phase 2）
     * @return data.captchaId 与 data.pngBase64（data:image/png;base64,...）
     */
    suspend fun fetchCaptcha(): ApiResult<JsonObject> = get("captcha")

    /**
     * 发送手机验证码（服务端生成，开发模式只写入服务端日志）
     * captchaId/captchaCode 仅在非空时携带（后端 off/caps 降级模式下请求体保持干净）
     */
    suspend fun sendCode(
        phone: String,
        purpose: String,
        captchaId: String = "",
        captchaCode: String = ""
    ): ApiResult<JsonObject> {
        val body = mutableMapOf("phone" to phone, "purpose" to purpose)
        if (captchaId.isNotEmpty() && captchaCode.isNotEmpty()) {
            body["captchaId"] = captchaId
            body["captchaCode"] = captchaCode
        }
        return post("send-code", body)
    }

    /** 注册（服务端强制校验手机验证码） */
    suspend fun register(phone: String, password: String, nickname: String, code: String): ApiResult<JsonObject> =
        post("register", mapOf("phone" to phone, "password" to password, "nickname" to nickname, "code" to code))

    /** 登录（deviceName 供后端账号安全中心展示登录设备） */
    suspend fun login(phone: String, password: String): ApiResult<JsonObject> =
        post(
            "login",
            mapOf(
                "phone" to phone,
                "password" to password,
                "deviceName" to "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".take(60)
            )
        )

    /** 找回密码（服务端校验验证码并重置） */
    suspend fun resetPassword(phone: String, code: String, newPassword: String): ApiResult<JsonObject> =
        post("reset-password", mapOf("phone" to phone, "code" to code, "newPassword" to newPassword))

    /**
     * 获取一次性 WS ticket（30s 有效、单次消费），用于 Socket.IO / WebSocket 建连携带凭证，
     * 避免长效 JWT 进入 URL/服务端日志。未登录直接 Rejected，作为各实时连接点的统一登录闸门。
     */
    suspend fun fetchWsTicket(): ApiResult<String> {
        val token = com.example.healthme.auth.TokenStore.getToken()
        if (token.isEmpty()) return ApiResult.Rejected("请先登录")
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(authUrl("ws-ticket"))
                    .withSecurityHeaders()
                    .header("Authorization", "Bearer $token")
                    .post("{}".toRequestBody(jsonMediaType))
                    .build()
                when (val r = client.newCall(request).execute().use { it.toApiResult() }) {
                    is ApiResult.Success -> {
                        val tk = r.data.getAsJsonObject("data")?.get("ticket")
                            ?.takeIf { !it.isJsonNull }?.asString
                        if (tk.isNullOrEmpty()) ApiResult.Rejected("未返回有效的连接凭证")
                        else ApiResult.Success(tk)
                    }
                    is ApiResult.Rejected -> r
                    ApiResult.Unreachable -> ApiResult.Unreachable
                }
            } catch (e: Exception) {
                android.util.Log.w("ApiClient", "ws-ticket 获取不可达", e)
                ApiResult.Unreachable
            }
        }
    }
}
