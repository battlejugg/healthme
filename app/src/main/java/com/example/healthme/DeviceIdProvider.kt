package com.example.healthme

import android.content.Context
import android.provider.Settings
import android.os.Build
import java.security.MessageDigest
import java.util.UUID

/**
 * 设备指纹（Phase 2 风控）
 *
 * 格式：sha256(ANDROID_ID + "|" + MANUFACTURER + "|" + MODEL) 前 32 位 hex。
 * 首次计算后固化写入 SharedPreferences —— ANDROID_ID 在部分 ROM 恢复出厂/云备份
 * 恢复后会变，固化保证同一安装实例内稳定，避免用户被误判为"新设备批量注册"。
 *
 * 不申请任何权限（ANDROID_ID 无需 READ_PHONE_STATE）。
 * 定位：提高批量注册成本，非绝对身份（可被改机框架伪造，见 backend/SECURITY.md）。
 */
object DeviceIdProvider {
    private const val PREFS = "healthme_device"
    private const val KEY = "device_id"

    /** 已知的 ANDROID_ID 脏值（部分 ROM/模拟器） */
    private val DIRTY_IDS = setOf("", "unknown", "0000000000000000")

    @Volatile
    private var cached: String? = null

    fun get(): String {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val id = computeAndPersist(MyApp.context)
            cached = id
            return id
        }
    }

    private fun computeAndPersist(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY, null)?.let { return it }

        val androidId = try {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: ""
        } catch (e: Exception) {
            ""
        }
        // 脏值兜底：用随机 UUID 参与哈希（同样固化，保持稳定）
        val seed = if (androidId.isBlank() || DIRTY_IDS.contains(androidId.lowercase())) {
            UUID.randomUUID().toString()
        } else {
            androidId
        }
        val raw = "$seed|${Build.MANUFACTURER}|${Build.MODEL}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        val id = digest.joinToString("") { "%02x".format(it) }.take(32)

        prefs.edit().putString(KEY, id).apply()
        return id
    }
}
