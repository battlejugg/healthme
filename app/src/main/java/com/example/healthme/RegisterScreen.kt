package com.example.healthme

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.launch

val securityQuestions = listOf(
    "你的出生地是哪里？",
    "你最喜欢的颜色是什么？",
    "你的小学名字是什么？",
    "你最好的朋友的名字是什么？",
    "你最喜欢的电影是什么？"
)

@Composable
fun RegisterScreen(navController: NavController, phone: String, loginPassword: String) {
    var username by remember { mutableStateOf("") }
    var userPassword by remember { mutableStateOf("") }
    var selectedQuestion by remember { mutableStateOf(securityQuestions[0]) }
    var securityAnswer by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val db = AppDatabase.instance

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("设置用户名和密码", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))
        Text("手机号: $phone", style = MaterialTheme.typography.bodyMedium)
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
        Spacer(Modifier.height(12.dp))
        Text("设置安全问题（用于找回密码）", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        var expanded by remember { mutableStateOf(false) }
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = !expanded },
            modifier = Modifier.fillMaxWidth()
        ) {
            TextField(
                value = selectedQuestion,
                onValueChange = {},
                readOnly = true,
                label = { Text("安全问题") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth()
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                securityQuestions.forEach { question ->
                    DropdownMenuItem(
                        text = { Text(question) },
                        onClick = {
                            selectedQuestion = question
                            expanded = false
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        TextField(
            value = securityAnswer,
            onValueChange = { securityAnswer = it },
            label = { Text("安全问题答案") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        TextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("邮箱（可选，用于接收找回通知）") },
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
                    if (selectedQuestion.isBlank() || securityAnswer.isBlank()) {
                        msg = "请设置安全问题"
                        return@launch
                    }
                    val existing = db.userDao().findByUsername(username)
                    if (existing != null) {
                        msg = "该用户名已被使用"
                    } else {
                        db.userDao().register(
                            User(
                                phone = phone,
                                username = username,
                                loginPassword = loginPassword,
                                userPassword = userPassword,
                                securityQuestion = selectedQuestion,
                                securityAnswer = securityAnswer,
                                email = email
                            )
                        )
                        msg = "注册成功"
                        navController.popBackStack()
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("完成注册") }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = { navController.popBackStack() },
            modifier = Modifier.fillMaxWidth()
        ) { Text("返回登录") }
        if (msg.isNotEmpty()) Text(msg, color = MaterialTheme.colorScheme.error)
    }
}
