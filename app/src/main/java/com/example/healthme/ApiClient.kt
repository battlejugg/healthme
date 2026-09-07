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

    private suspend fun post(path: String, body: Map<String, String>): ApiResult<JsonObject> =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(authUrl(path))
                    .post(gson.toJson(body).toRequestBody(jsonMediaType))
                    .build()
                client.newCall(request).execute().use { response ->
                    val text = response.body?.string() ?: ""
                    val json = try {
                        gson.fromJson(text, JsonObject::class.java)
                    } catch (e: Exception) {
                        null
                    }
                    val success = json?.get("success")?.let { !it.isJsonNull && it.asBoolean } ?: false
                    val message = json?.get("message")?.let { if (it.isJsonNull) null else it.asString } ?: "服务器错误，请稍后重试"
                    if (response.isSuccessful && success) {
                        ApiResult.Success(json ?: JsonObject())
                    } else {
                        ApiResult.Rejected(message)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w("ApiClient", "请求不可达: $path", e)
                ApiResult.Unreachable
            }
        }

    /** 发送手机验证码（服务端生成，开发模式只写入服务端日志） */
    suspend fun sendCode(phone: String, purpose: String): ApiResult<JsonObject> =
        post("send-code", mapOf("phone" to phone, "purpose" to purpose))

    /** 注册（服务端强制校验手机验证码） */
    suspend fun register(phone: String, password: String, nickname: String, code: String): ApiResult<JsonObject> =
        post("register", mapOf("phone" to phone, "password" to password, "nickname" to nickname, "code" to code))

    /** 登录 */
    suspend fun login(phone: String, password: String): ApiResult<JsonObject> =
        post("login", mapOf("phone" to phone, "password" to password))

    /** 找回密码（服务端校验验证码并重置） */
    suspend fun resetPassword(phone: String, code: String, newPassword: String): ApiResult<JsonObject> =
        post("reset-password", mapOf("phone" to phone, "code" to code, "newPassword" to newPassword))
}
