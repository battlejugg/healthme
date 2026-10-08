package com.example.healthme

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
 * 积分 API 客户端（/api/v1/points/ 系列接口，Bearer token 鉴权）
 * 复用 ApiClient 的 ApiResult 语义：Success / Rejected / Unreachable
 */
object PointsApiClient {
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client = okhttp3.OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun url(path: String): String =
        ServerConfig.getPrimaryServerUrl().trimEnd('/') + "/api/v1/points/" + path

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

    private suspend fun authGet(path: String): ApiResult<JsonObject> =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(url(path))
                    .header("Authorization", "Bearer " + com.example.healthme.auth.TokenStore.getToken())
                    .header("X-Device-Id", runCatching { DeviceIdProvider.get() }.getOrDefault(""))
                    .get()
                    .build()
                client.newCall(request).execute().use { parseResponse(it) }
            } catch (e: Exception) {
                android.util.Log.w("PointsApiClient", "请求不可达: $path", e)
                ApiResult.Unreachable
            }
        }

    private suspend fun authPost(path: String, body: Map<String, Any>): ApiResult<JsonObject> =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(url(path))
                    .header("Authorization", "Bearer " + com.example.healthme.auth.TokenStore.getToken())
                    .header("X-Device-Id", runCatching { DeviceIdProvider.get() }.getOrDefault(""))
                    .post(gson.toJson(body).toRequestBody(jsonMediaType))
                    .build()
                client.newCall(request).execute().use { parseResponse(it) }
            } catch (e: Exception) {
                android.util.Log.w("PointsApiClient", "请求不可达: $path", e)
                ApiResult.Unreachable
            }
        }

    private suspend fun authPut(path: String): ApiResult<JsonObject> =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(url(path))
                    .header("Authorization", "Bearer " + com.example.healthme.auth.TokenStore.getToken())
                    .header("X-Device-Id", runCatching { DeviceIdProvider.get() }.getOrDefault(""))
                    .put("".toRequestBody(jsonMediaType))
                    .build()
                client.newCall(request).execute().use { parseResponse(it) }
            } catch (e: Exception) {
                android.util.Log.w("PointsApiClient", "请求不可达: $path", e)
                ApiResult.Unreachable
            }
        }

    /** 我的积分总览（data 对象：balance/cap/earned/breakdown/registeredDays/giftable…） */
    suspend fun fetchOverview(): ApiResult<JsonObject> = authGet("me")

    /** 赠送流水列表 */
    suspend fun fetchLedger(): ApiResult<List<JsonObject>> =
        listResult(authGet("ledger?pageSize=50"))

    /** 赠送候选好友 */
    suspend fun fetchFriends(): ApiResult<List<JsonObject>> =
        listResult(authGet("friends"))

    /** 按昵称/手机号搜索用户 */
    suspend fun searchUsers(keyword: String): ApiResult<List<JsonObject>> =
        listResult(authGet("search?keyword=" + java.net.URLEncoder.encode(keyword, "UTF-8")))

    /** 赠送积分 */
    suspend fun gift(toUserId: Int, amount: Int, message: String): ApiResult<JsonObject> {
        val body = mutableMapOf<String, Any>("toUserId" to toUserId, "amount" to amount)
        if (message.isNotEmpty()) body["message"] = message
        return authPost("gift", body)
    }

    /** 管理员：代录交费记录 */
    suspend fun recordPayment(userId: Int, amount: Double, paidAt: String, note: String): ApiResult<JsonObject> {
        val body = mutableMapOf<String, Any>("userId" to userId, "amount" to amount, "paidAt" to paidAt)
        if (note.isNotEmpty()) body["note"] = note
        return authPost("payments", body)
    }

    /** 管理员：查看某用户交费记录 */
    suspend fun fetchPayments(userId: Int): ApiResult<List<JsonObject>> =
        listResult(authGet("payments/$userId"))

    /** 管理员：作废交费记录 */
    suspend fun voidPayment(paymentId: Int): ApiResult<JsonObject> =
        authPut("payments/$paymentId/void")

    private fun listResult(r: ApiResult<JsonObject>): ApiResult<List<JsonObject>> = when (r) {
        is ApiResult.Success -> {
            try {
                val arr = r.data.getAsJsonArray("data")
                val list: List<JsonObject> = gson.fromJson(
                    arr, object : TypeToken<List<JsonObject>>() {}.type
                ) ?: emptyList()
                ApiResult.Success(list)
            } catch (e: Exception) {
                ApiResult.Rejected("响应解析失败")
            }
        }
        is ApiResult.Rejected -> ApiResult.Rejected(r.message)
        ApiResult.Unreachable -> ApiResult.Unreachable
    }
}
