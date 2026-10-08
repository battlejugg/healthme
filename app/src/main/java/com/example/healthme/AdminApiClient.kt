package com.example.healthme

import com.example.healthme.auth.TokenStore
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * 管理后台 API 客户端（/api/v1/admin/ 系列接口，Bearer token + requireAdmin）
 * 复用 PointsApiClient 的 ApiResult 语义：Success / Rejected / Unreachable
 */
object AdminApiClient {
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client = okhttp3.OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun url(path: String): String =
        ServerConfig.getPrimaryServerUrl().trimEnd('/') + "/api/v1/admin/" + path

    private fun parseResponse(response: okhttp3.Response): ApiResult<JsonObject> {
        val text = response.body?.string() ?: ""
        val json = try {
            gson.fromJson(text, JsonObject::class.java)
        } catch (e: Exception) {
            null
        }
        val success = json?.get("success")?.let { !it.isJsonNull && it.asBoolean } ?: false
        var message = json?.get("message")?.let { if (it.isJsonNull) null else it.asString }
            ?: "服务器错误，请稍后重试"
        if (response.code == 401) message = "登录已过期，请重新登录"
        return if (response.isSuccessful && success) {
            ApiResult.Success(json ?: JsonObject())
        } else {
            ApiResult.Rejected(message)
        }
    }

    private fun authorized(path: String) = Request.Builder()
        .url(url(path))
        .header("Authorization", "Bearer " + TokenStore.getToken())
        .header("X-Device-Id", runCatching { DeviceIdProvider.get() }.getOrDefault(""))

    private suspend fun authGet(path: String): ApiResult<JsonObject> =
        withContext(Dispatchers.IO) {
            try {
                client.newCall(authorized(path).get().build()).execute().use { parseResponse(it) }
            } catch (e: Exception) {
                android.util.Log.w("AdminApiClient", "请求不可达: $path", e)
                ApiResult.Unreachable
            }
        }

    private suspend fun authJson(method: String, path: String, body: Map<String, Any>): ApiResult<JsonObject> =
        withContext(Dispatchers.IO) {
            try {
                val rb = gson.toJson(body).toRequestBody(jsonMediaType)
                val request = when (method) {
                    "POST" -> authorized(path).post(rb).build()
                    "PATCH" -> authorized(path).patch(rb).build()
                    else -> authorized(path).method(method, null).build()
                }
                client.newCall(request).execute().use { parseResponse(it) }
            } catch (e: Exception) {
                android.util.Log.w("AdminApiClient", "请求不可达: $path", e)
                ApiResult.Unreachable
            }
        }

    // ── 用户管理 ──────────────────────────────────────────────

    /** 分页用户列表（data: {list,total,page,pageSize}） */
    suspend fun fetchUsers(page: Int, pageSize: Int = 20, keyword: String = ""): ApiResult<JsonObject> {
        var path = "users?page=$page&pageSize=$pageSize"
        if (keyword.isNotEmpty()) path += "&keyword=" + java.net.URLEncoder.encode(keyword, "UTF-8")
        return authGet(path)
    }

    /** 更新用户状态字段（isRestricted/isPaidUser/isAdmin，取值 0/1） */
    suspend fun patchUser(userId: Int, field: String, value: Int): ApiResult<JsonObject> =
        authJson("PATCH", "users/$userId", mapOf(field to value))

    // ── 交费记录总览 ──────────────────────────────────────────

    suspend fun fetchPayments(page: Int, pageSize: Int = 20, userId: Int? = null): ApiResult<JsonObject> {
        var path = "payments?page=$page&pageSize=$pageSize"
        if (userId != null) path += "&userId=$userId"
        return authGet(path)
    }

    // ── 封禁管理 ──────────────────────────────────────────────

    suspend fun fetchIpBans(): ApiResult<JsonObject> = authGet("bans/ip")

    suspend fun addIpBan(ip: String, reason: String, ttlHours: Int): ApiResult<JsonObject> {
        val body = mutableMapOf<String, Any>("ip" to ip, "ttlHours" to ttlHours)
        if (reason.isNotEmpty()) body["reason"] = reason
        return authJson("POST", "bans/ip", body)
    }

    suspend fun removeIpBan(ip: String): ApiResult<JsonObject> =
        authJson("DELETE", "bans/ip/" + java.net.URLEncoder.encode(ip, "UTF-8"), emptyMap())

    suspend fun fetchDeviceBans(): ApiResult<JsonObject> = authGet("bans/device")

    suspend fun addDeviceBan(deviceId: String, reason: String, permanent: Boolean): ApiResult<JsonObject> {
        val body = mutableMapOf<String, Any>("deviceId" to deviceId, "permanent" to permanent)
        if (reason.isNotEmpty()) body["reason"] = reason
        return authJson("POST", "bans/device", body)
    }

    suspend fun removeDeviceBan(deviceId: String): ApiResult<JsonObject> =
        authJson("DELETE", "bans/device/" + deviceId, emptyMap())

    // ── 积分调整 ──────────────────────────────────────────────

    suspend fun adjustPoints(userId: Int, delta: Int, reason: String): ApiResult<JsonObject> {
        val body = mutableMapOf<String, Any>("userId" to userId, "delta" to delta)
        if (reason.isNotEmpty()) body["reason"] = reason
        return authJson("POST", "points/adjust", body)
    }

    suspend fun fetchAdjustments(page: Int, pageSize: Int = 20): ApiResult<JsonObject> =
        authGet("points/adjustments?page=$page&pageSize=$pageSize")

    // ── 系统公告 ──────────────────────────────────────────────

    suspend fun publishAnnouncement(title: String, body: String): ApiResult<JsonObject> =
        authJson("POST", "announcements", mapOf("title" to title, "body" to body))

    suspend fun fetchAnnouncements(page: Int, pageSize: Int = 20): ApiResult<JsonObject> =
        authGet("announcements?page=$page&pageSize=$pageSize")
}
