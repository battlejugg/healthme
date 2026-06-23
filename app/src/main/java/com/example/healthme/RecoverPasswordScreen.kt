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
    var securityQuestion by remember { mutableStateOf("") }
    var securityAnswer by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var isSuccess by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val db = AppDatabase.instance
    val msgColor = if (isSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("找回密码", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(24.dp))

        when (step) {
            1 -> {
                Text("步骤 1/3：输入手机号", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(16.dp))
                TextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("手机号") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = {
                        if (phone.isBlank()) {
                            msg = "请输入手机号"
                        } else {
                            scope.launch {
                                val question = db.userDao().getSecurityQuestionByPhone(phone)
                                if (question != null && question.isNotEmpty()) {
                                    securityQuestion = question
                                    step = 2
                                    msg = ""
                                } else {
                                    msg = "该手机号未设置安全问题"
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("下一步") }
            }
            2 -> {
                Text("步骤 2/3：验证安全问题", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(16.dp))
                Text("问题：$securityQuestion", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(16.dp))
                TextField(
                    value = securityAnswer,
                    onValueChange = { securityAnswer = it },
                    label = { Text("答案") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = {
                        android.util.Log.d("RecoverPassword", "Button clicked! answer='$securityAnswer', question='$securityQuestion', phone='$phone'")
                        if (securityAnswer.isBlank()) {
                            msg = "请输入答案"
                        } else {
                            scope.launch {
                                // Debug: check what's stored in database
                                val storedInfo = db.userDao().getUserSecurityInfo(phone)
                                android.util.Log.d("RecoverPassword", "Stored info: question='${storedInfo?.securityQuestion}', answer='${storedInfo?.securityAnswer}'")
                                android.util.Log.d("RecoverPassword", "Input: question='$securityQuestion', answer='$securityAnswer'")
                                val user = db.userDao().verifySecurityAnswer(phone, securityQuestion, securityAnswer)
                                android.util.Log.d("RecoverPassword", "Verification result: user=${user?.username}")
                                if (user != null) {
                                    step = 3
                                    msg = ""
                                } else {
                                    msg = "答案错误"
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("验证") }
            }
            3 -> {
                Text("步骤 3/3：重置密码", style = MaterialTheme.typography.titleMedium)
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