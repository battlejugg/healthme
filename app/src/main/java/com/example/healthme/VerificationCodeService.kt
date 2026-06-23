package com.example.healthme

import android.content.Context
import android.util.Log
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap

/**
 * 验证码服务
 * 负责生成、存储和验证验证码
 */
object VerificationCodeService {
    private const val TAG = "VerificationCodeService"
    private const val CODE_LENGTH = 6
    private const val CODE_EXPIRE_TIME = 5 * 60 * 1000L // 5分钟过期
    
    // 存储验证码和过期时间
    private val codeStorage = ConcurrentHashMap<String, Pair<String, Long>>()
    
    /**
     * 生成并发送验证码
     * @param phone 手机号
     * @param purpose 用途：forgot_password 或 register_admin
     * @return 生成的验证码（用于测试）
     */
    suspend fun sendVerificationCode(phone: String, purpose: String): String {
        Log.i(TAG, "========== 开始发送验证码 ==========")
        Log.d(TAG, "输入参数 - 手机号: $phone, 用途: $purpose")
        
        // 验证输入参数
        if (phone.isBlank()) {
            Log.e(TAG, "发送失败: 手机号为空")
            throw IllegalArgumentException("手机号不能为空")
        }
        
        if (purpose.isBlank()) {
            Log.e(TAG, "发送失败: 用途为空")
            throw IllegalArgumentException("用途不能为空")
        }
        
        // 生成6位随机验证码
        val code = generateRandomCode()
        Log.d(TAG, "生成验证码: $code (长度: ${code.length})")
        
        // 计算过期时间
        val now = System.currentTimeMillis()
        val expireTime = now + CODE_EXPIRE_TIME
        Log.d(TAG, "当前时间戳: $now, 过期时间戳: $expireTime, 有效期: ${CODE_EXPIRE_TIME / 1000 / 60}分钟")
        
        // 存储验证码
        val key = "${phone}_${purpose}"
        Log.d(TAG, "存储键: $key")
        
        val oldValue = codeStorage.put(key, Pair(code, expireTime))
        if (oldValue != null) {
            Log.w(TAG, "覆盖旧验证码 - 旧验证码: ${oldValue.first}, 旧过期时间: ${oldValue.second}")
        }
        Log.d(TAG, "验证码已存储到内存, 当前存储数量: ${codeStorage.size}")
        
        // 模拟发送短信（实际项目中需要集成短信服务API）
        Log.i(TAG, "开始调用短信服务发送...")
        Log.d(TAG, "目标手机号: $phone, 验证码: $code, 用途: $purpose")
        
        // 模拟网络延迟
        Log.d(TAG, "模拟网络延迟 500ms...")
        delay(500)
        
        Log.i(TAG, "✓ 验证码发送成功")
        Log.i(TAG, "发送详情 - 手机号: $phone, 验证码: $code, 用途: $purpose, 过期时间: ${CODE_EXPIRE_TIME / 1000 / 60}分钟后")
        Log.i(TAG, "========== 验证码发送完成 ==========")
        
        return code
    }
    
    /**
     * 验证验证码
     * @param phone 手机号
     * @param purpose 用途
     * @param code 用户输入的验证码
     * @return 验证结果
     */
    fun verifyCode(phone: String, purpose: String, code: String): Boolean {
        Log.i(TAG, "========== 开始验证验证码 ==========")
        Log.d(TAG, "输入参数 - 手机号: $phone, 用途: $purpose, 用户输入: $code")
        
        val key = "${phone}_${purpose}"
        Log.d(TAG, "查询存储键: $key")
        
        val stored = codeStorage[key]
        if (stored == null) {
            Log.w(TAG, "✗ 验证失败: 未找到对应的验证码记录 (键: $key)")
            Log.w(TAG, "可能原因: 1)验证码未发送 2)已被使用 3)被新验证码覆盖")
            Log.d(TAG, "当前存储数量: ${codeStorage.size}")
            Log.i(TAG, "========== 验证完成 ==========")
            return false
        }
        
        val (storedCode, expireTime) = stored
        Log.d(TAG, "找到存储记录 - 存储验证码: $storedCode, 过期时间戳: $expireTime")
        
        // 检查是否过期
        val now = System.currentTimeMillis()
        val remainingMs = expireTime - now
        val remainingSec = remainingMs / 1000
        Log.d(TAG, "当前时间戳: $now, 剩余有效期: ${remainingSec}秒 (${remainingSec / 60}分${remainingSec % 60}秒)")
        
        if (now > expireTime) {
            codeStorage.remove(key)
            Log.w(TAG, "✗ 验证失败: 验证码已过期")
            Log.w(TAG, "过期时间戳: $expireTime, 当前时间戳: $now, 已过期: ${-remainingSec}秒")
            Log.d(TAG, "已清除过期验证码记录")
            Log.i(TAG, "========== 验证完成 ==========")
            return false
        }
        
        // 验证验证码
        val isValid = storedCode == code
        if (isValid) {
            // 验证成功后删除验证码（一次性使用）
            codeStorage.remove(key)
            Log.i(TAG, "✓ 验证码验证成功")
            Log.i(TAG, "验证码已消费（一次性使用），已从存储中移除")
            Log.d(TAG, "剩余存储数量: ${codeStorage.size}")
        } else {
            Log.w(TAG, "✗ 验证失败: 验证码不匹配")
            Log.w(TAG, "用户输入: $code, 存储验证码: $storedCode")
            Log.w(TAG, "注意: 验证码区分大小写，请确认输入正确")
        }
        
        Log.i(TAG, "========== 验证完成 ==========")
        return isValid
    }
    
    /**
     * 生成随机验证码
     */
    private fun generateRandomCode(): String {
        val chars = "0123456789"
        return (1..CODE_LENGTH)
            .map { chars.random() }
            .joinToString("")
    }
    
    /**
     * 清理过期的验证码
     */
    fun cleanExpiredCodes() {
        val now = System.currentTimeMillis()
        codeStorage.entries.removeIf { (_, value) -> now > value.second }
    }
    
    /**
     * 获取存储的验证码数量（用于测试）
     */
    fun getStoredCodeCount(): Int = codeStorage.size
}
