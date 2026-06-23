package com.example.healthme.auth

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.healthme.VerificationCodeService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 超级管理员验证码发送流程测试
 * 测试手机号：13459018366
 */
@RunWith(AndroidJUnit4::class)
class SuperAdminSMSSendTest {

    private lateinit var context: Context
    private val superAdminPhone = "13459018366"

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        Log.i("SuperAdminSMSTest", "========== 测试开始 ==========")
        Log.i("SuperAdminSMSTest", "超级管理员手机号: $superAdminPhone")
    }

    /**
     * 测试场景：完整的验证码发送和验证流程
     */
    @Test
    fun testCompleteSMSFlow() = runBlocking<Unit> {
        Log.i("SuperAdminSMSTest", "\n========== 场景1：忘记密码 - 发送验证码 ==========")
        
        // 步骤1：发送忘记密码验证码
        Log.i("SuperAdminSMSTest", "步骤1：调用 sendVerificationCode()")
        Log.d("SuperAdminSMSTest", "参数 - phone: $superAdminPhone, purpose: forgot_password")
        
        val forgotCode = VerificationCodeService.sendVerificationCode(
            phone = superAdminPhone,
            purpose = "forgot_password"
        )
        
        Log.i("SuperAdminSMSTest", "步骤1完成：返回验证码 = $forgotCode")
        assertNotNull("验证码不应为空", forgotCode)
        assertEquals("验证码应为6位", 6, forgotCode.length)
        
        // 步骤2：验证验证码
        Log.i("SuperAdminSMSTest", "\n步骤2：调用 verifyCode()")
        Log.d("SuperAdminSMSTest", "参数 - phone: $superAdminPhone, purpose: forgot_password, code: $forgotCode")
        
        val verifyResult = VerificationCodeService.verifyCode(
            phone = superAdminPhone,
            purpose = "forgot_password",
            code = forgotCode
        )
        
        Log.i("SuperAdminSMSTest", "步骤2完成：验证结果 = $verifyResult")
        assertTrue("验证码应该验证成功", verifyResult)
        
        // 步骤3：验证一次性使用
        Log.i("SuperAdminSMSTest", "\n步骤3：验证一次性使用")
        val secondVerify = VerificationCodeService.verifyCode(
            phone = superAdminPhone,
            purpose = "forgot_password",
            code = forgotCode
        )
        
        Log.i("SuperAdminSMSTest", "步骤3完成：第二次验证结果 = $secondVerify (应为false)")
        assertFalse("验证码应该只能使用一次", secondVerify)
        
        Log.i("SuperAdminSMSTest", "\n========== 场景2：注册管理员 - 发送验证码 ==========")
        
        // 步骤4：发送注册管理员验证码
        Log.i("SuperAdminSMSTest", "步骤4：调用 sendVerificationCode()")
        Log.d("SuperAdminSMSTest", "参数 - phone: $superAdminPhone, purpose: register_admin")
        
        val registerCode = VerificationCodeService.sendVerificationCode(
            phone = superAdminPhone,
            purpose = "register_admin"
        )
        
        Log.i("SuperAdminSMSTest", "步骤4完成：返回验证码 = $registerCode")
        assertNotNull("验证码不应为空", registerCode)
        assertEquals("验证码应为6位", 6, registerCode.length)
        
        // 步骤5：验证注册验证码
        Log.i("SuperAdminSMSTest", "\n步骤5：调用 verifyCode()")
        Log.d("SuperAdminSMSTest", "参数 - phone: $superAdminPhone, purpose: register_admin, code: $registerCode")
        
        val registerVerify = VerificationCodeService.verifyCode(
            phone = superAdminPhone,
            purpose = "register_admin",
            code = registerCode
        )
        
        Log.i("SuperAdminSMSTest", "步骤5完成：验证结果 = $registerVerify")
        assertTrue("注册验证码应该验证成功", registerVerify)
        
        Log.i("SuperAdminSMSTest", "\n========== 场景3：错误验证码测试 ==========")
        
        // 步骤6：发送新验证码
        Log.i("SuperAdminSMSTest", "步骤6：发送新验证码")
        val newCode = VerificationCodeService.sendVerificationCode(
            phone = superAdminPhone,
            purpose = "forgot_password"
        )
        Log.i("SuperAdminSMSTest", "新验证码 = $newCode")
        
        // 步骤7：使用错误验证码
        Log.i("SuperAdminSMSTest", "\n步骤7：使用错误验证码")
        val wrongCode = "000000"
        Log.d("SuperAdminSMSTest", "错误验证码 = $wrongCode")
        
        val wrongVerify = VerificationCodeService.verifyCode(
            phone = superAdminPhone,
            purpose = "forgot_password",
            code = wrongCode
        )
        
        Log.i("SuperAdminSMSTest", "步骤7完成：错误验证码验证结果 = $wrongVerify (应为false)")
        assertFalse("错误验证码应该验证失败", wrongVerify)
        
        // 步骤8：使用正确验证码
        Log.i("SuperAdminSMSTest", "\n步骤8：使用正确验证码")
        val correctVerify = VerificationCodeService.verifyCode(
            phone = superAdminPhone,
            purpose = "forgot_password",
            code = newCode
        )
        
        Log.i("SuperAdminSMSTest", "步骤8完成：正确验证码验证结果 = $correctVerify (应为true)")
        assertTrue("正确验证码应该验证成功", correctVerify)
        
        Log.i("SuperAdminSMSTest", "\n========== 所有测试场景完成 ==========")
    }

    /**
     * 测试场景：验证码覆盖测试
     */
    @Test
    fun testCodeOverride() = runBlocking<Unit> {
        Log.i("SuperAdminSMSTest", "\n========== 场景：验证码覆盖测试 ==========")
        
        // 发送第一个验证码
        Log.i("SuperAdminSMSTest", "发送第一个验证码")
        val code1 = VerificationCodeService.sendVerificationCode(
            phone = superAdminPhone,
            purpose = "forgot_password"
        )
        Log.i("SuperAdminSMSTest", "第一个验证码 = $code1")
        
        // 发送第二个验证码（应该覆盖第一个）
        Log.i("SuperAdminSMSTest", "\n发送第二个验证码（应覆盖第一个）")
        val code2 = VerificationCodeService.sendVerificationCode(
            phone = superAdminPhone,
            purpose = "forgot_password"
        )
        Log.i("SuperAdminSMSTest", "第二个验证码 = $code2")
        
        // 验证第一个验证码应该失效
        Log.i("SuperAdminSMSTest", "\n验证第一个验证码（应失效）")
        val verify1 = VerificationCodeService.verifyCode(
            phone = superAdminPhone,
            purpose = "forgot_password",
            code = code1
        )
        Log.i("SuperAdminSMSTest", "第一个验证码验证结果 = $verify1 (应为false)")
        assertFalse("旧验证码应该失效", verify1)
        
        // 验证第二个验证码应该有效
        Log.i("SuperAdminSMSTest", "\n验证第二个验证码（应有效）")
        val verify2 = VerificationCodeService.verifyCode(
            phone = superAdminPhone,
            purpose = "forgot_password",
            code = code2
        )
        Log.i("SuperAdminSMSTest", "第二个验证码验证结果 = $verify2 (应为true)")
        assertTrue("新验证码应该有效", verify2)
        
        Log.i("SuperAdminSMSTest", "\n========== 验证码覆盖测试完成 ==========")
    }
}
