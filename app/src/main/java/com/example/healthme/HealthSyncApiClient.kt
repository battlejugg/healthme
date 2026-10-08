package com.example.healthme

import com.example.healthme.auth.TokenStore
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
 * 健康数据云同步 API 客户端（单向备份+恢复）：
 * 本地 Room 是唯一录入源，保存到本地后推送到后端 daily-records 端点；
 * 换机/重装后可从云端全量拉回。后端按 JWT 用户存储，与本地 userId 无关。
 */
object HealthSyncApiClient {
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client = okhttp3.OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private fun recordToJson(r: DailyHealthRecord): JsonObject = gson.toJsonTree(r).asJsonObject.apply {
        remove("id")
        remove("userId")
    }

    private suspend fun request(
        method: String,
        path: String,
        bodyJson: String?
    ): ApiResult<JsonObject> = withContext(Dispatchers.IO) {
        try {
            val url = ServerConfig.getPrimaryServerUrl().trimEnd('/') + "/api/v1/health" + path
            val body = bodyJson?.toRequestBody(jsonMediaType)
            val builder = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer " + TokenStore.getToken())
            when (method) {
                "GET" -> builder.get()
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
            android.util.Log.w("HealthSyncApiClient", "健康同步请求失败", e)
            ApiResult.Unreachable
        }
    }

    /** 单条上传（保存即推） */
    suspend fun pushRecord(record: DailyHealthRecord): ApiResult<JsonObject> =
        request("POST", "/daily-records", recordToJson(record).toString())

    /** 批量上传（手动全量备份） */
    suspend fun pushBatch(records: List<DailyHealthRecord>): ApiResult<JsonObject> {
        val arr = com.google.gson.JsonArray()
        records.forEach { arr.add(recordToJson(it)) }
        return request("POST", "/daily-records/batch", gson.toJson(mapOf("records" to arr)))
    }

    /** 云端全量拉取 */
    suspend fun fetchAll(): ApiResult<List<JsonObject>> {
        val r = request("GET", "/daily-records", null)
        return when (r) {
            is ApiResult.Success -> {
                val arr = r.data.getAsJsonArray("data")
                val list: List<JsonObject> = if (arr != null) {
                    gson.fromJson(arr, object : TypeToken<List<JsonObject>>() {}.type) ?: emptyList()
                } else emptyList()
                ApiResult.Success(list)
            }
            is ApiResult.Rejected -> ApiResult.Rejected(r.message)
            ApiResult.Unreachable -> ApiResult.Unreachable
        }
    }

    /** 云端备份概况：count / latestDate / lastSyncAt */
    suspend fun fetchStats(): ApiResult<JsonObject> {
        val r = request("GET", "/daily-records/stats", null)
        return when (r) {
            is ApiResult.Success -> ApiResult.Success(r.data.getAsJsonObject("data") ?: JsonObject())
            is ApiResult.Rejected -> ApiResult.Rejected(r.message)
            ApiResult.Unreachable -> ApiResult.Unreachable
        }
    }
}
