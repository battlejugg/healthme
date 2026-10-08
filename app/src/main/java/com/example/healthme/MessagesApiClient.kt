package com.example.healthme

import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * 站内消息 API 客户端（/api/v1/messages/ 系列接口，Bearer token 鉴权）
 * 复用 ApiClient 的 ApiResult 语义：Success / Rejected / Unreachable
 */
object MessagesApiClient {
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client = okhttp3.OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun url(path: String): String =
        ServerConfig.getPrimaryServerUrl().trimEnd('/') + "/api/v1/messages/" + path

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

    private suspend fun execute(request: Request, tag: String, path: String): ApiResult<JsonObject> =
        withContext(Dispatchers.IO) {
            try {
                client.newCall(request).execute().use { parseResponse(it) }
            } catch (e: Exception) {
                android.util.Log.w("MessagesApiClient", "请求不可达: $path", e)
                ApiResult.Unreachable
            }
        }

    private suspend fun authGet(path: String): ApiResult<JsonObject> =
        execute(
            Request.Builder()
                .url(url(path))
                .header("Authorization", "Bearer " + com.example.healthme.auth.TokenStore.getToken())
                .get()
                .build(),
            "GET", path
        )

    private suspend fun authPut(path: String): ApiResult<JsonObject> =
        execute(
            Request.Builder()
                .url(url(path))
                .header("Authorization", "Bearer " + com.example.healthme.auth.TokenStore.getToken())
                .put("".toRequestBody(jsonMediaType))
                .build(),
            "PUT", path
        )

    private suspend fun authDelete(path: String): ApiResult<JsonObject> =
        execute(
            Request.Builder()
                .url(url(path))
                .header("Authorization", "Bearer " + com.example.healthme.auth.TokenStore.getToken())
                .delete()
                .build(),
            "DELETE", path
        )

    /** 消息列表（data 对象：list/total/unread/page/pageSize） */
    suspend fun fetchList(page: Int = 1, pageSize: Int = 50): ApiResult<JsonObject> =
        authGet("?page=$page&pageSize=$pageSize")

    /** 未读数（角标） */
    suspend fun fetchUnreadCount(): ApiResult<Int> =
        when (val r = authGet("unread-count")) {
            is ApiResult.Success ->
                ApiResult.Success(
                    runCatching { r.data.getAsJsonObject("data").get("unread").asInt }.getOrDefault(0)
                )
            is ApiResult.Rejected -> ApiResult.Rejected(r.message)
            ApiResult.Unreachable -> ApiResult.Unreachable
        }

    /** 单条标记已读 */
    suspend fun markRead(id: Int): ApiResult<JsonObject> = authPut("$id/read")

    /** 全部标记已读 */
    suspend fun markAllRead(): ApiResult<JsonObject> = authPut("read-all")

    /** 删除消息 */
    suspend fun delete(id: Int): ApiResult<JsonObject> = authDelete("$id")
}
