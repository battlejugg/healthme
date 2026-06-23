package com.example.healthme.auth

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.healthme.AppDatabase
import com.example.healthme.VerificationCodeService
import kotlinx.coroutines.launch

/**
 * 管理员忘记密码页面
 * 通过超级管理员短信验证码重置密码
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminForgotPasswordScreen(
    onBack: () -> Unit,
    onPasswordReset: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = AppDatabase.instance

    var step by remember { mutableStateOf(ForgotPasswordStep.EnterAccount) }
    var username by remember { mutableStateOf("") }
    var verificationCode by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var successMessage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }
    var superAdminPhone by remember { mutableStateOf("") }
    var generatedCode by remember { mutableStateOf("") }

    // 倒计时逻辑
    LaunchedEffect(countdown) {
        if (countdown > 0) {
            kotlinx.coroutines.delay(1000)
            countdown--
        }
    }

    // 获取超级管理员手机号
    LaunchedEffect(Unit) {
        val superAdmin = db.superAdminDao().getFirstSuperAdmin()
        superAdminPhone = superAdmin?.phone ?: ""
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("忘记密码") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.Top
        ) {
            // 步骤指示器
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                StepIndicator(1, "输入账号", step == ForgotPasswordStep.EnterAccount, step > ForgotPasswordStep.EnterAccount)
                Spacer(Modifier.width(8.dp))
                StepIndicator(2, "验证身份", step == ForgotPasswordStep.VerifyCode, step > ForgotPasswordStep.VerifyCode)
                Spacer(Modifier.width(8.dp))
                StepIndicator(3, "重置密码", step == ForgotPasswordStep.ResetPassword, false)
            }

            Spacer(Modifier.height(32.dp))

            when (step) {
                // 第一步：输入管理员账号
                ForgotPasswordStep.EnterAccount -> {
                    Text("输入管理员账号", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "请输入需要重置密码的管理员账号",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(24.dp))

                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it; errorMessage = null },
                        label = { Text("管理员账号") },
                        placeholder = { Text("请输入管理员账号") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !isLoading
                    )

                    errorMessage?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(text = it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }

                    Spacer(Modifier.height(24.dp))

                    Button(
                        onClick = {
                            isLoading = true
                            errorMessage = null

                            // 验证管理员账号是否存在
                            val result = AdminAuthMiddleware.checkAdminExists(context, username)
                            when (result) {
                                is AdminAuthResult.Success -> {
                                    step = ForgotPasswordStep.VerifyCode
                                    isLoading = false
                                }
                                is AdminAuthResult.Failure -> {
                                    errorMessage = result.message
                                    isLoading = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = username.isNotBlank() && !isLoading
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Text("下一步")
                        }
                    }
                }

                // 第二步：发送验证码并验证
                ForgotPasswordStep.VerifyCode -> {
                    Text("超级管理员验证", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "系统将向超级管理员手机 $superAdminPhone 发送验证码\n请联系超级管理员获取验证码",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(24.dp))

                    // 发送验证码按钮
                    OutlinedButton(
                        onClick = {
                            isLoading = true
                            errorMessage = null
                            scope.launch {
                                try {
                                    generatedCode = VerificationCodeService.sendVerificationCode(
                                        phone = superAdminPhone,
                                        purpose = "forgot_password"
                                    )
                                    // 显示验证码（模拟短信，实际中用户会收到短信）
                                    successMessage = "验证码已发送到 $superAdminPhone（测试验证码: $generatedCode）"
                                    countdown = 60
                                    isLoading = false
                                } catch (e: Exception) {
                                    errorMessage = "发送验证码失败: ${e.message}"
                                    isLoading = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isLoading && countdown == 0
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else if (countdown > 0) {
                            Text("重新发送 (${countdown}s)")
                        } else {
                            Text("发送验证码到 $superAdminPhone")
                        }
                    }

                    successMessage?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(text = it, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                    }

                    Spacer(Modifier.height(16.dp))

                    OutlinedTextField(
                        value = verificationCode,
                        onValueChange = { verificationCode = it; errorMessage = null },
                        label = { Text("验证码") },
                        placeholder = { Text("请输入6位验证码") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        enabled = !isLoading
                    )

                    errorMessage?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(text = it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }

                    Spacer(Modifier.height(24.dp))

                    Button(
                        onClick = {
                            isLoading = true
                            errorMessage = null

                            val isValid = VerificationCodeService.verifyCode(
                                phone = superAdminPhone,
                                purpose = "forgot_password",
                                code = verificationCode
                            )

                            if (isValid) {
                                step = ForgotPasswordStep.ResetPassword
                                isLoading = false
                            } else {
                                errorMessage = "验证码错误或已过期"
                                isLoading = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = verificationCode.length == 6 && !isLoading
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Text("验证")
                        }
                    }
                }

                // 第三步：重置密码
                ForgotPasswordStep.ResetPassword -> {
                    Text("设置新密码", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "为管理员 $username 设置新密码",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(24.dp))

                    OutlinedTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it; errorMessage = null },
                        label = { Text("新密码") },
                        placeholder = { Text("请输入新密码（至少6位）") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        enabled = !isLoading
                    )

                    Spacer(Modifier.height(16.dp))

                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it; errorMessage = null },
                        label = { Text("确认密码") },
                        placeholder = { Text("请再次输入新密码") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        enabled = !isLoading
                    )

                    errorMessage?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(text = it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }

                    Spacer(Modifier.height(24.dp))

                    Button(
                        onClick = {
                            isLoading = true
                            errorMessage = null

                            if (newPassword.length < 6) {
                                errorMessage = "密码长度至少为6位"
                                isLoading = false
                                return@Button
                            }

                            if (newPassword != confirmPassword) {
                                errorMessage = "两次输入的密码不一致"
                                isLoading = false
                                return@Button
                            }

                            val result = AdminAuthMiddleware.resetPassword(
                                context = context,
                                username = username,
                                newPassword = newPassword
                            )

                            when (result) {
                                is AdminAuthResult.Success -> {
                                    successMessage = "密码重置成功！"
                                    isLoading = false
                                    onPasswordReset()
                                }
                                is AdminAuthResult.Failure -> {
                                    errorMessage = result.message
                                    isLoading = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = newPassword.isNotBlank() && confirmPassword.isNotBlank() && !isLoading
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Text("重置密码")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepIndicator(
    stepNumber: Int,
    label: String,
    isActive: Boolean,
    isCompleted: Boolean
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(32.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isCompleted) {
                Text(text = "✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            } else {
                Text(
                    text = stepNumber.toString(),
                    color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 14.sp,
            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal
        )
    }
}

private enum class ForgotPasswordStep {
    EnterAccount,
    VerifyCode,
    ResetPassword
}
