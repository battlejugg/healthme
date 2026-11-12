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

/**
 * 注册草稿：登录页→注册页的一次性内存传参，
 * 避免密码进入导航路由（路由会留在返回栈/日志中）。
 */
object RegistrationDraft {
    var phone = ""
    var password = ""

    fun clear() {
        phone = ""
        password = ""
    }
}

@Composable
fun RegisterScreen(navController: NavController, phone: String) {
    // 密码只从内存草稿读取，且必须与路由手机号匹配（防止直接构造路由绕过登录页注册）
    val draftValid = remember { RegistrationDraft.phone == phone && RegistrationDraft.password.isNotEmpty() }
    val loginPassword = remember { if (draftValid) RegistrationDraft.password else "" }
    var username by remember { mutableStateOf("") }
    var userPassword by remember { mutableStateOf("") }
    var codeInput by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf(if (draftValid) "" else "请从登录页发起注册") }
    var countdown by remember { mutableStateOf(0) }
    var codeSent by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val db = AppDatabase.instance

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
        Text("设置用户名和密码", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))
        Text("绑定手机号: $phone", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
        TextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("用户名") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        TextField(
            value = userPassword,
            onValueChange = { userPassword = it },
            label = { Text("用户名密码") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(16.dp))

        // 图形人机验证码（防脚本直连发码接口）
        CaptchaField(state = captcha, onValueChange = { captcha.input = it })
        Spacer(Modifier.height(16.dp))

        // 手机验证码（服务端生成并与手机号一一对应，防止批量注册）
        OutlinedButton(
            onClick = {
                scope.launch {
                    loading = true
                    msg = ""
                    when (val r = ApiClient.sendCode(phone, "register", captcha.captchaId, captcha.input)) {
                        is ApiResult.Success -> {
                            codeSent = true
                            countdown = 60
                            msg = "验证码已发送（开发模式：请到服务端日志查看）"
                        }
                        is ApiResult.Rejected -> {
                            msg = r.message
                            // 图形码一次性消费，失败后必须换一张
                            captcha.refresh()
                        }
                        ApiResult.Unreachable -> msg = "无法连接服务器，注册需要联网验证手机号"
                    }
                    loading = false
                }
            },
            enabled = draftValid && countdown == 0 && !loading && !captcha.loading && captcha.captchaId.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (countdown == 0) "发送手机验证码" else "重新发送(${countdown}s)") }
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
                scope.launch {
                    if (username.isBlank() || userPassword.isBlank()) {
                        msg = "请填写完整信息"
                        return@launch
                    }
                    if (codeInput.isBlank()) {
                        msg = "请输入手机验证码"
                        return@launch
                    }
                    val existing = db.userDao().findByUsername(username)
                    if (existing != null) {
                        msg = "该用户名已被使用"
                        return@launch
                    }
                    loading = true
                    msg = ""
                    // 注册必须经过后端：服务端校验验证码（一次性消费）后才允许建号
                    when (val r = ApiClient.register(phone, loginPassword, username, codeInput)) {
                        is ApiResult.Success -> {
                            // 保存后端会话（token 供积分等鉴权 API 使用）
                            r.data.getAsJsonObject("data")?.let { ApiClient.saveSession(it) }
                            db.userDao().register(
                                User(
                                    phone = phone,
                                    username = username,
                                    loginPassword = loginPassword,
                                    userPassword = userPassword
                                )
                            )
                            msg = "注册成功"
                            RegistrationDraft.clear()
                            kotlinx.coroutines.delay(800)
                            navController.popBackStack()
                        }
                        is ApiResult.Rejected -> msg = r.message
                        ApiResult.Unreachable -> msg = "无法连接服务器，请稍后重试"
                    }
                    loading = false
                }
            },
            enabled = draftValid && !loading && codeSent,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (loading) "注册中..." else "完成注册") }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = {
                RegistrationDraft.clear()
                navController.popBackStack()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("返回登录") }
        if (msg.isNotEmpty()) Text(msg, color = MaterialTheme.colorScheme.error)
    }
}
