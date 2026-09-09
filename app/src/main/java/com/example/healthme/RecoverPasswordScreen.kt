package com.example.healthme

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
    var codeInput by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var countdown by remember { mutableStateOf(0) }
    var codeSent by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var isSuccess by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val db = AppDatabase.instance
    val msgColor = if (isSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error

    // 图形人机验证码（Phase 2）：发码前必须通过
    val captcha = remember { CaptchaState() }
    LaunchedEffect(Unit) { captcha.refresh() }

    // 60 秒重发倒计时
    LaunchedEffect(countdown) {
        while (countdown > 0) {
            kotlinx.coroutines.delay(1000)
            countdown--
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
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
                // 图形人机验证码（防脚本直连发码接口）
                CaptchaField(state = captcha, onValueChange = { captcha.input = it })
                Spacer(Modifier.height(16.dp))
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            if (phone.isBlank()) {
                                msg = "请输入手机号"
                                isSuccess = false
                                return@launch
                            }
                            loading = true
                            msg = ""
                            // 验证码由服务端生成并与手机号一一对应（开发模式下从服务端日志获取）
                            when (val r = ApiClient.sendCode(phone, "forgot_password", captcha.captchaId, captcha.input)) {
                                is ApiResult.Success -> {
                                    codeSent = true
                                    isSuccess = true
                                    countdown = 60
                                    msg = "验证码已发送（开发模式：请到服务端日志查看）"
                                }
                                is ApiResult.Rejected -> {
                                    msg = r.message
                                    isSuccess = false
                                    // 图形码一次性消费，失败后必须换一张
                                    captcha.refresh()
                                }
                                ApiResult.Unreachable -> {
                                    msg = "无法连接服务器，找回密码需要联网验证手机号"
                                    isSuccess = false
                                }
                            }
                            loading = false
                        }
                    },
                    enabled = countdown == 0 && !loading && !captcha.loading && captcha.captchaId.isNotEmpty(),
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
                        if (!codeSent) {
                            msg = "请先发送验证码"
                            isSuccess = false
                        } else if (codeInput.isBlank()) {
                            msg = "请输入验证码"
                            isSuccess = false
                        } else {
                            // 进入重置步骤；验证码在后端提交新密码时一并校验并消费
                            step = 2
                            msg = ""
                            isSuccess = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("下一步") }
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
                        scope.launch {
                            if (newPassword.length < 6) {
                                msg = "新密码至少 6 位"
                                isSuccess = false
                                return@launch
                            } else if (newPassword != confirmPassword) {
                                msg = "两次密码不一致"
                                isSuccess = false
                                return@launch
                            }
                            loading = true
                            msg = ""
                            // 后端校验验证码（一次性消费）并重置密码，成功后同步本地
                            when (val r = ApiClient.resetPassword(phone, codeInput, newPassword)) {
                                is ApiResult.Success -> {
                                    db.userDao().updatePassword(phone, newPassword)
                                    isSuccess = true
                                    msg = "密码重置成功！"
                                    kotlinx.coroutines.delay(1500)
                                    navController.navigate("login") {
                                        popUpTo("recover") { inclusive = true }
                                    }
                                }
                                is ApiResult.Rejected -> {
                                    msg = r.message
                                    isSuccess = false
                                    loading = false
                                }
                                ApiResult.Unreachable -> {
                                    msg = "无法连接服务器，请稍后重试"
                                    isSuccess = false
                                    loading = false
                                }
                            }
                        }
                    },
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (loading) "提交中..." else "重置密码") }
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
