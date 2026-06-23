package com.example.healthme.auth

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.healthme.VerificationCodeService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 超级管理员验证码测试
 * 验证验证码发送和验证流程
 */
@RunWith(AndroidJUnit4::class)
class SuperAdminVerificationTest {

    private lateinit var context: Context
    private val testPhone = "13459018366"

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        // 清理之前的验证码
        VerificationCodeService.cleanExpiredCodes()
    }

    /**
     * 测试场景1：发送忘记密码验证码
     * 预期：成功生成并发送验证码
     */
    @Test
    fun testSendForgotPasswordCode() = runBlocking {
        println("\n=== 测试场景1：发送忘记密码验证码 ===")
        println("超级管理员手机号: $testPhone")
        
        val code = VerificationCodeService.sendVerificationCode(
            phone = testPhone,
            purpose = "forgot_password"
        )
        
        println("生成的验证码: $code")
        assertEquals("验证码应该是6位数字", 6, code.length)
        assertTrue("验证码应该只包含数字", code.all { it.isDigit() })
        println("✓ 验证码生成成功")
        
        // 验证验证码可以正确验证
        val isValid = VerificationCodeService.verifyCode(
            phone = testPhone,
            purpose = "forgot_password",
            code = code
        )
        
        assertTrue("验证码应该验证成功", isValid)
        println("✓ 验证码验证成功")
        
        // 验证后验证码应该被删除（一次性使用）
        val isSecondValid = VerificationCodeService.verifyCode(
            phone = testPhone,
            purpose = "forgot_password",
            code = code
        )
        
        assertFalse("验证码应该只能使用一次", isSecondValid)
        println("✓ 验证码一次性使用验证成功")
    }

    /**
     * 测试场景2：发送注册管理员验证码
     * 预期：成功生成并发送验证码
     */
    @Test
    fun testSendRegisterCode() = runBlocking {
        println("\n=== 测试场景2：发送注册管理员验证码 ===")
        println("超级管理员手机号: $testPhone")
        
        val code = VerificationCodeService.sendVerificationCode(
            phone = testPhone,
            purpose = "register_admin"
        )
        
        println("生成的验证码: $code")
        assertEquals("验证码应该是6位数字", 6, code.length)
        assertTrue("验证码应该只包含数字", code.all { it.isDigit() })
        println("✓ 验证码生成成功")
        
        // 验证验证码可以正确验证
        val isValid = VerificationCodeService.verifyCode(
            phone = testPhone,
            purpose = "register_admin",
            code = code
        )
        
        assertTrue("验证码应该验证成功", isValid)
        println("✓ 验证码验证成功")
    }

    /**
     * 测试场景3：错误验证码验证
     * 预期：验证失败
     */
    @Test
    fun testWrongCodeVerification() = runBlocking {
        println("\n=== 测试场景3：错误验证码验证 ===")
        
        // 发送一个验证码
        val code = VerificationCodeService.sendVerificationCode(
            phone = testPhone,
            purpose = "forgot_password"
        )
        
        println("正确的验证码: $code")
        
        // 尝试用错误的验证码验证
        val wrongCode = "000000"
        val isValid = VerificationCodeService.verifyCode(
            phone = testPhone,
            purpose = "forgot_password",
            code = wrongCode
        )
        
        assertFalse("错误的验证码应该验证失败", isValid)
        println("✓ 错误验证码验证失败（符合预期）")
        
        // 正确的验证码仍然有效
        val isCorrectValid = VerificationCodeService.verifyCode(
            phone = testPhone,
            purpose = "forgot_password",
            code = code
        )
        
        assertTrue("正确的验证码应该仍然有效", isCorrectValid)
        println("✓ 正确验证码仍然有效")
    }

    /**
     * 测试场景4：不同用途的验证码隔离
     * 预期：不同用途的验证码互不影响
     */
    @Test
    fun testCodeIsolation() = runBlocking {
        println("\n=== 测试场景4：不同用途的验证码隔离 ===")
        
        // 发送忘记密码验证码
        val forgotCode = VerificationCodeService.sendVerificationCode(
            phone = testPhone,
            purpose = "forgot_password"
        )
        
        // 发送注册管理员验证码
        val registerCode = VerificationCodeService.sendVerificationCode(
            phone = testPhone,
            purpose = "register_admin"
        )
        
        println("忘记密码验证码: $forgotCode")
        println("注册管理员验证码: $registerCode")
        
        // 用忘记密码验证码验证注册用途
        val crossValid1 = VerificationCodeService.verifyCode(
            phone = testPhone,
            purpose = "register_admin",
            code = forgotCode
        )
        
        assertFalse("不同用途的验证码不能交叉使用", crossValid1)
        println("✓ 忘记密码验证码不能用于注册（符合预期）")
        
        // 用注册验证码验证忘记密码用途
        val crossValid2 = VerificationCodeService.verifyCode(
            phone = testPhone,
            purpose = "forgot_password",
            code = registerCode
        )
        
        assertFalse("不同用途的验证码不能交叉使用", crossValid2)
        println("✓ 注册验证码不能用于忘记密码（符合预期）")
        
        // 各自验证自己的用途
        val forgotValid = VerificationCodeService.verifyCode(
            phone = testPhone,
            purpose = "forgot_password",
            code = forgotCode
        )
        
        val registerValid = VerificationCodeService.verifyCode(
            phone = testPhone,
            purpose = "register_admin",
            code = registerCode
        )
        
        assertTrue("忘记密码验证码应该在自己的用途中有效", forgotValid)
        assertTrue("注册验证码应该在自己的用途中有效", registerValid)
        println("✓ 各自用途验证成功")
    }

    /**
     * 测试场景5：多次发送验证码
     * 预期：新验证码会覆盖旧验证码
     */
    @Test
    fun testMultipleSend() = runBlocking {
        println("\n=== 测试场景5：多次发送验证码 ===")
        
        // 发送第一个验证码
        val code1 = VerificationCodeService.sendVerificationCode(
            phone = testPhone,
            purpose = "forgot_password"
        )
        println("第一个验证码: $code1")
        
        // 发送第二个验证码
        val code2 = VerificationCodeService.sendVerificationCode(
            phone = testPhone,
            purpose = "forgot_password"
        )
        println("第二个验证码: $code2")
        
        // 第一个验证码应该失效
        val isCode1Valid = VerificationCodeService.verifyCode(
            phone = testPhone,
            purpose = "forgot_password",
            code = code1
        )
        
        assertFalse("新验证码发送后，旧验证码应该失效", isCode1Valid)
        println("✓ 旧验证码已失效")
        
        // 第二个验证码应该有效
        val isCode2Valid = VerificationCodeService.verifyCode(
            phone = testPhone,
            purpose = "forgot_password",
            code = code2
        )
        
        assertTrue("新验证码应该有效", isCode2Valid)
        println("✓ 新验证码有效")
    }
}
