package com.example.healthme.auth

import com.example.healthme.ApiResult
import com.example.healthme.BuildConfig
import com.example.healthme.DeviceIdProvider
import com.example.healthme.ServerConfig
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * 账号安全中心 API 客户端（修改密码 / 设备列表 / 踢出 / 退出登录 / 注销）。
 *
 * 与 ApiClient 分开：登录前接口不带 Bearer，安全中心接口全部需要
 * Authorization + 设备指纹头；base 同样指向权威实例的 auth 前缀。
 */
object AccountSecurityApiClient {
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client = okhttp3.OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private suspend fun request(
        method: String,
        path: String,
        bodyJson: String?
    ): ApiResult<JsonObject> = withContext(Dispatchers.IO) {
        try {
            val url = ServerConfig.getPrimaryServerUrl().trimEnd('/') + "/api/v1/auth/" + path
            val builder = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer " + TokenStore.getToken())
                .header("X-Device-Id", runCatching { DeviceIdProvider.get() }.getOrDefault(""))
                .header("X-Client-Caps", "captcha,device")
                .header("X-App-Version", BuildConfig.VERSION_NAME)
            when (method) {
                "GET" -> builder.get()
                "PUT" -> builder.put((bodyJson ?: "").toRequestBody(jsonMediaType))
                "DELETE" -> builder.delete(bodyJson?.toRequestBody(jsonMediaType))
                else -> builder.post((bodyJson ?: "").toRequestBody(jsonMediaType))
            }
            client.newCall(builder.build()).execute().use { response ->
                val text = response.body?.string() ?: ""
                val json = try {
                    gson.fromJson(text, JsonObject::class.java)
                } catch (e: Exception) {
                    null
                }
                val success = json?.get("success")?.let { !it.isJsonNull && it.asBoolean } ?: false
                if (response.isSuccessful && success) {
                    ApiResult.Success(json ?: JsonObject())
                } else {
                    ApiResult.Rejected(
                        json?.get("message")?.let { if (it.isJsonNull) null else it.asString }
                            ?: "服务器错误，请稍后重试"
                    )
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("AccountSecurityApiClient", "安全中心请求失败: $path", e)
            ApiResult.Unreachable
        }
    }

    /** 修改密码（成功后后端撤销全部会话，调用方需 clear token 回登录页） */
    suspend fun changePassword(currentPassword: String, newPassword: String): ApiResult<JsonObject> =
        request("PUT", "password", gson.toJson(mapOf("currentPassword" to currentPassword, "newPassword" to newPassword)))

    /** 退出登录（撤销当前会话，幂等） */
    suspend fun logout(): ApiResult<JsonObject> = request("POST", "logout", "{}")

    /** 登录设备列表 */
    suspend fun fetchDevices(): ApiResult<List<JsonObject>> {
        val r = request("GET", "devices", null)
        return when (r) {
            is ApiResult.Success -> {
                val arr = r.data.getAsJsonObject("data")?.getAsJsonArray("list")
                val list: List<JsonObject> = if (arr != null) {
                    gson.fromJson(arr, object : TypeToken<List<JsonObject>>() {}.type) ?: emptyList()
                } else emptyList()
                ApiResult.Success(list)
            }
            is ApiResult.Rejected -> ApiResult.Rejected(r.message)
            ApiResult.Unreachable -> ApiResult.Unreachable
        }
    }

    /** 踢出指定设备（不能下线当前设备） */
    suspend fun revokeDevice(deviceId: String): ApiResult<JsonObject> =
        request("POST", "devices/revoke", gson.toJson(mapOf("deviceId" to deviceId)))

    /** 注销账号（软删除，成功后全部会话失效） */
    suspend fun deleteAccount(password: String): ApiResult<JsonObject> =
        request("DELETE", "account", gson.toJson(mapOf("password" to password)))
}
