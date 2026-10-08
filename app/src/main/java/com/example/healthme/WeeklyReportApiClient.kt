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
 * 健康周报 API 客户端：周报在 App 本地 Room 聚合生成，
 * 本客户端只负责向消息中心投递一条"周报已生成"提醒（同一周后端幂等）。
 */
object WeeklyReportApiClient {
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client = okhttp3.OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /** 通知后端生成本周周报提醒消息；失败静默（不影响本地查看周报） */
    suspend fun reportGenerated(weekStart: String, avgScore: Int, days: Int): ApiResult<JsonObject> =
        withContext(Dispatchers.IO) {
            try {
                val url = ServerConfig.getPrimaryServerUrl().trimEnd('/') +
                    "/api/v1/messages/report-generated"
                val body = gson.toJson(
                    mapOf("weekStart" to weekStart, "avgScore" to avgScore, "days" to days)
                ).toRequestBody(jsonMediaType)
                val request = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer " + com.example.healthme.auth.TokenStore.getToken())
                    .post(body)
                    .build()
                client.newCall(request).execute().use { response ->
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
                android.util.Log.w("WeeklyReportApiClient", "周报提醒请求失败", e)
                ApiResult.Unreachable
            }
        }
}
