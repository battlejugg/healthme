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
 * 注册新管理员页面
 * 需要超级管理员验证码才能注册
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminRegisterScreen(
    onBack: () -> Unit,
    onRegisterSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = AppDatabase.instance
    
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var verificationCode by remember { mutableStateOf("") }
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
                title = { Text("注册新管理员") },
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
            Text(
                "创建管理员账号",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "注册新管理员需要超级管理员验证码",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(24.dp))

            OutlinedTextField(
                value = username,
                onValueChange = {
                    username = it
                    errorMessage = null
                },
                label = { Text("管理员账号") },
                placeholder = { Text("请输入管理员账号") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !isLoading
            )

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    errorMessage = null
                },
                label = { Text("密码") },
                placeholder = { Text("请输入密码（至少6位）") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                enabled = !isLoading
            )

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = confirmPassword,
                onValueChange = {
                    confirmPassword = it
                    errorMessage = null
                },
                label = { Text("确认密码") },
                placeholder = { Text("请再次输入密码") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                enabled = !isLoading
            )

            Spacer(modifier = Modifier.height(16.dp))

            // 验证码区域
            Text(
                "超级管理员验证",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "验证码将发送到超级管理员手机: $superAdminPhone",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = verificationCode,
                    onValueChange = {
                        verificationCode = it
                        errorMessage = null
                    },
                    label = { Text("验证码") },
                    placeholder = { Text("6位验证码") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    enabled = !isLoading
                )

                Button(
                    onClick = {
                        isLoading = true
                        errorMessage = null
                        scope.launch {
                            try {
                                generatedCode = VerificationCodeService.sendVerificationCode(
                                    phone = superAdminPhone,
                                    purpose = "register_admin"
                                )
                                successMessage = "验证码已发送（测试验证码: $generatedCode）"
                                countdown = 60
                                isLoading = false
                            } catch (e: Exception) {
                                errorMessage = "发送验证码失败: ${e.message}"
                                isLoading = false
                            }
                        }
                    },
                    modifier = Modifier.width(120.dp),
                    enabled = !isLoading && countdown == 0
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else if (countdown > 0) {
                        Text("${countdown}s")
                    } else {
                        Text("发送验证码")
                    }
                }
            }

            successMessage?.let {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp
                )
            }

            errorMessage?.let { error ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 12.sp
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    isLoading = true
                    errorMessage = null

                    // 验证输入
                    if (username.isBlank()) {
                        errorMessage = "请输入管理员账号"
                        isLoading = false
                        return@Button
                    }

                    if (password.length < 6) {
                        errorMessage = "密码长度至少为6位"
                        isLoading = false
                        return@Button
                    }

                    if (password != confirmPassword) {
                        errorMessage = "两次输入的密码不一致"
                        isLoading = false
                        return@Button
                    }

                    if (verificationCode.length != 6) {
                        errorMessage = "请输入6位验证码"
                        isLoading = false
                        return@Button
                    }

                    // 验证验证码
                    val isValidCode = VerificationCodeService.verifyCode(
                        phone = superAdminPhone,
                        purpose = "register_admin",
                        code = verificationCode
                    )

                    if (!isValidCode) {
                        errorMessage = "验证码错误或已过期"
                        isLoading = false
                        return@Button
                    }

                    // 执行注册
                    val result = AdminAuthMiddleware.registerAdmin(
                        context = context,
                        username = username,
                        password = password
                    )

                    when (result) {
                        is AdminAuthResult.Success -> {
                            isLoading = false
                            onRegisterSuccess()
                        }
                        is AdminAuthResult.Failure -> {
                            errorMessage = result.message
                            isLoading = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = username.isNotBlank() && password.isNotBlank() && 
                          confirmPassword.isNotBlank() && verificationCode.length == 6 && !isLoading
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("注册管理员")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                "提示：注册新管理员需要超级管理员验证码",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}
