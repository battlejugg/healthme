package com.example.healthme

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

data class AdminUserItem(
    val id: Int,
    val phone: String,
    val username: String,
    val email: String,
    val isRestricted: Boolean,
    val isPaidUser: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminPanelScreen(onBack: () -> Unit) {
    val db = AppDatabase.instance
    val scope = rememberCoroutineScope()
    var users by remember { mutableStateOf<List<AdminUserItem>>(emptyList()) }
    var selectedUser by remember { mutableStateOf<AdminUserItem?>(null) }
    var showUserDetail by remember { mutableStateOf(false) }
    var showRestrictionDialog by remember { mutableStateOf(false) }
    var showScoreEditor by remember { mutableStateOf(false) }
    var selectedUserFactors by remember { mutableStateOf<LifespanFactors?>(null) }
    var showDataModel by remember { mutableStateOf(false) }
    var showUserManagement by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    fun loadUsers(db: AppDatabase, callback: (List<AdminUserItem>) -> Unit) {
        scope.launch {
            val userList = db.userDao().getAllUsers() ?: emptyList()
            callback(userList.map { user ->
                AdminUserItem(
                    id = user.id,
                    phone = user.phone,
                    username = user.username,
                    email = user.email,
                    isRestricted = user.isRestricted,
                    isPaidUser = user.isPaidUser
                )
            })
        }
    }

    fun toggleRestriction(user: AdminUserItem) {
        scope.launch {
            val newStatus = !user.isRestricted
            db.userDao().updateUserRestriction(user.id, newStatus)
            // Reload users from database
            loadUsers(db) { loadedUsers ->
                users = loadedUsers
            }
        }
    }

    fun openScoreEditor(user: AdminUserItem) {
        scope.launch {
            val factors = db.lifespanDao().getFactors(user.id)
            selectedUserFactors = factors
            selectedUser = user
            showScoreEditor = true
        }
    }

    fun togglePaidStatus(user: AdminUserItem) {
        scope.launch {
            val newStatus = !user.isPaidUser
            db.userDao().updateUserPaidStatus(user.id, newStatus)
            loadUsers(db) { loadedUsers ->
                users = loadedUsers
            }
        }
    }

    fun saveScoreFactors(factors: LifespanFactors) {
        scope.launch {
            db.lifespanDao().insertFactors(factors)
            selectedUserFactors = factors
        }
    }

    LaunchedEffect(Unit) {
        loadUsers(db) { loadedUsers ->
            users = loadedUsers
        }
    }

    val filteredUsers = users.filter { user ->
        searchQuery.isEmpty() ||
        user.phone.contains(searchQuery) ||
        user.username.contains(searchQuery, ignoreCase = true)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("管理员面板") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    Text(
                        text = "共 ${filteredUsers.size} / ${users.size} 个账号",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Search bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    placeholder = { Text("搜索手机号/用户名") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true
                )
            }

            // User list
            items(filteredUsers) { user ->
                AdminUserRow(
                    user = user,
                    onClick = {
                        selectedUser = user
                        showUserDetail = true
                    },
                    onRestrict = {
                        selectedUser = user
                        showRestrictionDialog = true
                    },
                    onEditScores = {
                        openScoreEditor(user)
                    },
                    onTogglePaid = {
                        togglePaidStatus(user)
                    }
                )
                Divider(modifier = Modifier.padding(horizontal = 16.dp))
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
            }

            item {
                Button(
                    onClick = { showDataModel = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Icon(Icons.Default.Storage, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("数据模型管理")
                }
            }

            item {
                Spacer(modifier = Modifier.height(8.dp))
            }

            item {
                Button(
                    onClick = { showUserManagement = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Icon(Icons.Default.People, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("用户信息管理")
                }
            }

            item {
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }

    if (showDataModel) {
        DataModelScreen(onBack = { showDataModel = false })
    }

    // User detail dialog
    if (showUserDetail && selectedUser != null) {
        AlertDialog(
            onDismissRequest = { showUserDetail = false },
            title = { Text("用户详情") },
            text = {
                Column {
                    InfoRow("ID", selectedUser!!.id.toString())
                    InfoRow("手机号", selectedUser!!.phone)
                    InfoRow("用户名", selectedUser!!.username)
                    InfoRow("邮箱", selectedUser!!.email.ifEmpty { "未设置" })
                    InfoRow("状态", if (selectedUser!!.isRestricted) "已限制" else "正常")
                }
            },
            confirmButton = {
                TextButton(onClick = { showUserDetail = false }) {
                    Text("关闭")
                }
            }
        )
    }

    // Restriction confirmation dialog
    if (showRestrictionDialog && selectedUser != null) {
        AlertDialog(
            onDismissRequest = { showRestrictionDialog = false },
            title = { Text(if (selectedUser!!.isRestricted) "解除限制" else "限制账号") },
            text = {
                Text(
                    if (selectedUser!!.isRestricted)
                        "确定要解除对「${selectedUser!!.username}」的限制吗？"
                    else
                        "确定要限制「${selectedUser!!.username}」吗？限制后该账号将无法登录。"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        toggleRestriction(selectedUser!!)
                        showRestrictionDialog = false
                    }
                ) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestrictionDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    // Score editor dialog
    if (showScoreEditor && selectedUserFactors != null && selectedUser != null) {
        ScoreEditorDialog(
            user = selectedUser!!,
            factors = selectedUserFactors!!,
            onDismiss = { showScoreEditor = false },
            onSave = { updatedFactors ->
                saveScoreFactors(updatedFactors)
                showScoreEditor = false
            }
        )
    }
}

@Composable
fun AdminUserRow(
    user: AdminUserItem,
    onClick: () -> Unit,
    onRestrict: () -> Unit,
    onEditScores: () -> Unit,
    onTogglePaid: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(
                    color = if (user.isRestricted) Color(0xFFFFCDD2) else MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(20.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = user.username.firstOrNull()?.toString() ?: "U",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = if (user.isRestricted) Color(0xFFD32F2F) else MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = user.username,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = user.phone,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (user.isRestricted) {
            Badge(
                containerColor = Color(0xFFFFCDD2),
                contentColor = Color(0xFFD32F2F)
            ) {
                Text("已限制", fontSize = 10.sp)
            }
            Spacer(modifier = Modifier.width(4.dp))
        }
        if (user.isPaidUser) {
            Badge(
                containerColor = Color(0xFFC8E6C9),
                contentColor = Color(0xFF388E3C)
            ) {
                Text("付费", fontSize = 10.sp)
            }
            Spacer(modifier = Modifier.width(4.dp))
        }
        // Toggle paid status button
        IconButton(onClick = onTogglePaid) {
            Icon(
                imageVector = Icons.Default.AttachMoney,
                contentDescription = if (user.isPaidUser) "取消付费" else "设为付费",
                tint = if (user.isPaidUser) Color(0xFF388E3C) else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // Edit scores button
        IconButton(onClick = onEditScores) {
            Icon(
                imageVector = Icons.Default.Edit,
                contentDescription = "编辑分数",
                tint = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        IconButton(onClick = onRestrict) {
            Icon(
                imageVector = if (user.isRestricted) Icons.Default.LockOpen else Icons.Default.Lock,
                contentDescription = if (user.isRestricted) "解除限制" else "限制账号",
                tint = if (user.isRestricted) Color(0xFFD32F2F) else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.Normal
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScoreEditorDialog(
    user: AdminUserItem,
    factors: LifespanFactors,
    onDismiss: () -> Unit,
    onSave: (LifespanFactors) -> Unit
) {
    var editableFactors by remember { mutableStateOf(factors) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑分数明细 - ${user.username}") },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(max = 500.dp)) {
                // 先天因素
                Text("先天因素", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = editableFactors.fatherLifespan?.toString() ?: "",
                    onValueChange = { editableFactors = editableFactors.copy(fatherLifespan = it.toIntOrNull()) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("父亲寿命") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = editableFactors.motherLifespan?.toString() ?: "",
                    onValueChange = { editableFactors = editableFactors.copy(motherLifespan = it.toIntOrNull()) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("母亲寿命") },
                    singleLine = true
                )
                Spacer(Modifier.height(12.dp))

                // 后天因素
                Text("后天因素", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))

                val factorItems = LifespanCalculator.getFactorItems()
                factorItems.forEach { factorItem ->
                    val currentScore = LifespanCalculator.getFactorValue(editableFactors, factorItem.key)
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(factorItem.name, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            factorItem.options.forEach { option ->
                                FilterChip(
                                    selected = currentScore == option.score,
                                    onClick = {
                                        editableFactors = LifespanCalculator.updateFactorValue(editableFactors, factorItem.key, option.score)
                                    },
                                    label = { Text(option.label, fontSize = 10.sp) }
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // 重新计算结果
                val recalculated = LifespanCalculator.calculate(editableFactors)
                Text(
                    "先天寿命: ${recalculated.innateLifespan}岁 | 后天总分: ${recalculated.totalScore} | 预计寿命: ${recalculated.predictedLifespan}岁",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val recalculated = LifespanCalculator.calculate(editableFactors)
                onSave(recalculated)
            }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
