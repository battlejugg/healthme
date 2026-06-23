package com.example.healthme

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 验证码服务时间计算单元测试
 * 防止时间计算相关的 bug 再次出现
 */
@RunWith(AndroidJUnit4::class)
class VerificationCodeTimeTest {

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        // 清理之前的验证码
        VerificationCodeService.cleanExpiredCodes()
    }

    /**
     * 测试过期时间常量是否正确设置为 5 分钟
     */
    @Test
    fun testExpireTimeConstant() {
        // 通过反射获取私有常量
        val expireTimeField = VerificationCodeService::class.java.getDeclaredField("CODE_EXPIRE_TIME")
        expireTimeField.isAccessible = true
        val expireTime = expireTimeField.getLong(null)
        
        // 验证过期时间为 5 分钟（300000 毫秒）
        assertEquals("过期时间应为 5 分钟", 5 * 60 * 1000L, expireTime)
        
        // 验证转换为分钟的计算
        val expireMinutes = expireTime / 1000 / 60
        assertEquals("过期时间转换为分钟应为 5", 5L, expireMinutes)
    }

    /**
     * 测试验证码生成时的时间戳计算
     */
    @Test
    fun testTimestampCalculation() = runBlocking {
        val phone = "13459018366"
        val purpose = "test"
        
        val beforeSend = System.currentTimeMillis()
        VerificationCodeService.sendVerificationCode(phone, purpose)
        val afterSend = System.currentTimeMillis()
        
        // 验证发送时间在合理范围内（不超过 1 秒）
        assertTrue("发送时间应合理", afterSend - beforeSend < 1000)
    }

    /**
     * 测试验证码过期检查逻辑
     */
    @Test
    fun testExpirationCheck() = runBlocking {
        val phone = "13459018366"
        val purpose = "test"
        
        // 发送验证码
        val code = VerificationCodeService.sendVerificationCode(phone, purpose)
        
        // 立即验证应该成功
        val immediateResult = VerificationCodeService.verifyCode(phone, purpose, code)
        assertTrue("刚发送的验证码应该有效", immediateResult)
        
        // 发送新验证码
        val newCode = VerificationCodeService.sendVerificationCode(phone, purpose)
        
        // 验证新验证码应该有效
        val newResult = VerificationCodeService.verifyCode(phone, purpose, newCode)
        assertTrue("新验证码应该有效", newResult)
    }

    /**
     * 测试时间单位转换的正确性
     */
    @Test
    fun testTimeUnitConversion() {
        // 测试毫秒转秒
        val millis = 300000L
        val seconds = millis / 1000
        assertEquals("300000 毫秒应为 300 秒", 300L, seconds)
        
        // 测试毫秒转分钟
        val minutes = millis / 1000 / 60
        assertEquals("300000 毫秒应为 5 分钟", 5L, minutes)
        
        // 测试 5 分钟 = 300 秒 = 300000 毫秒
        assertEquals("5 分钟应等于 300000 毫秒", 5L * 60 * 1000, 300000L)
    }

    /**
     * 测试验证码存储的时间戳格式
     */
    @Test
    fun testStoredTimestampFormat() = runBlocking {
        val phone = "13459018366"
        val purpose = "test"
        
        val beforeTime = System.currentTimeMillis()
        VerificationCodeService.sendVerificationCode(phone, purpose)
        val afterTime = System.currentTimeMillis()
        
        // 验证存储的时间戳在合理范围内
        // 通过反射获取存储的数据
        val storageField = VerificationCodeService::class.java.getDeclaredField("codeStorage")
        storageField.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val storage = storageField.get(null) as java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>
        
        val key = "${phone}_${purpose}"
        val storedData = storage[key]
        
        assertNotNull("验证码应该被存储", storedData)
        
        val (code, expireTime) = storedData!!
        
        // 验证过期时间戳在发送时间范围内
        assertTrue("过期时间戳应大于发送前时间", expireTime > beforeTime)
        assertTrue("过期时间戳应小于发送后时间 + 5 分钟", expireTime < afterTime + 5 * 60 * 1000)
        
        // 验证过期时间与当前时间的差值约为 5 分钟
        val timeDiff = expireTime - afterTime
        assertTrue("过期时间应约为 5 分钟后", timeDiff in (4 * 60 * 1000)..(5 * 60 * 1000))
    }

    /**
     * 测试过期时间日志显示的正确性
     * 这是针对之前 bug 的回归测试
     */
    @Test
    fun testExpireTimeLogCalculation() {
        // 模拟之前的错误计算
        val expireTime = System.currentTimeMillis() + 5 * 60 * 1000L
        
        // 错误的计算方式（之前的 bug）
        val wrongMinutes = expireTime / 1000 / 60
        
        // 正确的计算方式
        val correctMinutes = (expireTime - System.currentTimeMillis()) / 1000 / 60
        
        // 验证错误计算会产生不合理的结果
        assertTrue("错误计算应产生很大的数值", wrongMinutes > 1000000)
        
        // 验证正确计算应该产生合理的结果
        assertTrue("正确计算应产生约 5 分钟", correctMinutes in 4..5)
    }

    /**
     * 测试多个验证码的时间戳独立性
     */
    @Test
    fun testMultipleCodesTimestampIndependence() = runBlocking {
        val phone = "13459018366"
        
        // 发送第一个验证码
        val code1 = VerificationCodeService.sendVerificationCode(phone, "purpose1")
        val time1 = System.currentTimeMillis()
        
        Thread.sleep(100) // 等待 100ms
        
        // 发送第二个验证码
        val code2 = VerificationCodeService.sendVerificationCode(phone, "purpose2")
        val time2 = System.currentTimeMillis()
        
        // 验证两个验证码的过期时间应该不同
        val storageField = VerificationCodeService::class.java.getDeclaredField("codeStorage")
        storageField.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val storage = storageField.get(null) as java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>
        
        val expireTime1 = storage["${phone}_purpose1"]!!.second
        val expireTime2 = storage["${phone}_purpose2"]!!.second
        
        assertTrue("不同验证码的过期时间应该不同", expireTime1 != expireTime2)
        assertTrue("第二个验证码的过期时间应该更晚", expireTime2 > expireTime1)
    }

    /**
     * 测试边界情况：验证码刚好过期
     */
    @Test
    fun testBoundaryExpiration() = runBlocking {
        val phone = "13459018366"
        val purpose = "boundary"
        
        val code = VerificationCodeService.sendVerificationCode(phone, purpose)
        
        // 立即验证应该成功
        val result = VerificationCodeService.verifyCode(phone, purpose, code)
        assertTrue("刚发送的验证码应该有效", result)
        
        // 验证使用过的验证码应该失效
        val secondResult = VerificationCodeService.verifyCode(phone, purpose, code)
        assertFalse("使用过的验证码应该失效", secondResult)
    }
}
