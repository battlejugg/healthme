package com.example.healthme

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.launch

@Composable
fun RecoverPasswordScreen(navController: NavController) {
    var step by remember { mutableStateOf(1) }
    var phone by remember { mutableStateOf("") }
    var sentCode by remember { mutableStateOf("") }
    var codeInput by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var countdown by remember { mutableStateOf(0) }
    var isSuccess by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val db = AppDatabase.instance
    val msgColor = if (isSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error

    // 60 秒重发倒计时
    LaunchedEffect(countdown) {
        while (countdown > 0) {
            kotlinx.coroutines.delay(1000)
            countdown--
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("找回密码", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(24.dp))

        when (step) {
            1 -> {
                Text("步骤 1/2：验证手机号", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(16.dp))
                TextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("手机号") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            if (phone.isBlank()) {
                                msg = "请输入手机号"
                                return@launch
                            }
                            val user = db.userDao().findByPhone(phone)
                            if (user == null) {
                                msg = "该手机号未注册"
                            } else {
                                sentCode = VerificationCodeService.sendVerificationCode(phone, "forgot_password")
                                msg = "验证码已发送（测试验证码: $sentCode）"
                                isSuccess = true
                                countdown = 60
                            }
                        }
                    },
                    enabled = countdown == 0,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (countdown == 0) "发送验证码" else "重新发送(${countdown}s)") }
                Spacer(Modifier.height(12.dp))
                TextField(
                    value = codeInput,
                    onValueChange = { codeInput = it },
                    label = { Text("6位验证码") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = {
                        if (sentCode.isEmpty()) {
                            msg = "请先发送验证码"
                            isSuccess = false
                        } else if (VerificationCodeService.verifyCode(phone, "forgot_password", codeInput)) {
                            step = 2
                            msg = ""
                            isSuccess = false
                        } else {
                            msg = "验证码错误或已过期"
                            isSuccess = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("验证") }
            }
            2 -> {
                Text("步骤 2/2：重置密码", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(16.dp))
                TextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    label = { Text("新密码") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                TextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = { Text("确认新密码") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = {
                        if (newPassword.isBlank()) {
                            msg = "请输入新密码"
                        } else if (newPassword != confirmPassword) {
                            msg = "两次密码不一致"
                        } else {
                            scope.launch {
                                db.userDao().updatePassword(phone, newPassword)
                                isSuccess = true
                                msg = "密码重置成功！"
                                kotlinx.coroutines.delay(1500)
                                navController.navigate("login") {
                                    popUpTo("recover") { inclusive = true }
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("重置密码") }
            }
        }

        Spacer(Modifier.height(16.dp))
        if (msg.isNotEmpty()) Text(msg, color = msgColor)
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = { navController.popBackStack() }) {
            Text("返回登录")
        }
    }
}
