package com.example.healthme

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class UserManagementItem(
    val id: Int,
    val phone: String,
    val username: String,
    val email: String,
    val avatarUrl: String = "",
    val isRestricted: Boolean,
    val isPaidUser: Boolean,
    val height: Float?,
    val weight: Float?,
    val predictedLifespan: Int?,
    val factorCount: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserManagementScreen(onBack: () -> Unit, database: AppDatabase? = null, skipInitialLoad: Boolean = false) {
    val db: AppDatabase? = if (skipInitialLoad && database == null) null else (database ?: AppDatabase.instance)
    val scope = rememberCoroutineScope()
    var users by remember { mutableStateOf<List<UserManagementItem>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedUser by remember { mutableStateOf<UserManagementItem?>(null) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showAddVirtualDialog by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var showBatchAddDialog by remember { mutableStateOf(false) }
    var showUserDetail by remember { mutableStateOf(false) }
    var showRestrictionDialog by remember { mutableStateOf(false) }
    var showScoreEditor by remember { mutableStateOf(false) }
    var selectedUserFactors by remember { mutableStateOf<LifespanFactors?>(null) }

    fun loadAllUsers(db: AppDatabase, callback: (List<UserManagementItem>) -> Unit) {
        scope.launch {
            val items = withContext(Dispatchers.IO) {
                val userList = db.userDao().getAllUsers() ?: emptyList()
                val userIds = userList.map { it.id }

                // 批量查询用户信息和寿命因素
                val userInfoMap = db.userInfoDao().getUserInfosByIds(userIds).associateBy { it.userId }
                val factorsMap = db.lifespanDao().getFactorsByUserIds(userIds).associateBy { it.userId }

                userList.map { user ->
                    val userInfo = userInfoMap[user.id]
                    val factors = factorsMap[user.id]
                    val predictedLifespan = factors?.let {
                        LifespanCalculator.calculate(it).predictedLifespan
                    }
                    UserManagementItem(
                        id = user.id,
                        phone = user.phone,
                        username = user.username,
                        email = user.email,
                        avatarUrl = user.avatarUrl,
                        isRestricted = user.isRestricted,
                        isPaidUser = user.isPaidUser,
                        height = userInfo?.height,
                        weight = userInfo?.weight,
                        predictedLifespan = predictedLifespan,
                        factorCount = factors?.let {
                            LifespanCalculator.getFactorItems().count { item ->
                                LifespanCalculator.getFactorValue(it, item.key) != 0
                            }
                        } ?: 0
                    )
                }
            }
            callback(items)
        }
    }

    fun toggleRestriction(user: UserManagementItem) {
        db?.let { database ->
            scope.launch {
                val newStatus = !user.isRestricted
                database.userDao().updateUserRestriction(user.id, newStatus)
                loadAllUsers(database) { users = it }
            }
        }
    }

    fun togglePaidStatus(user: UserManagementItem) {
        db?.let { database ->
            scope.launch {
                val newStatus = !user.isPaidUser
                database.userDao().updateUserPaidStatus(user.id, newStatus)
                loadAllUsers(database) { users = it }
            }
        }
    }

    fun openScoreEditor(user: UserManagementItem) {
        db?.let { database ->
            scope.launch {
                val factors = database.lifespanDao().getFactors(user.id)
                selectedUserFactors = factors
                selectedUser = user
                showScoreEditor = true
            }
        }
    }

    fun saveScoreFactors(factors: LifespanFactors) {
        db?.let { database ->
            scope.launch {
                database.lifespanDao().insertFactors(factors)
                selectedUserFactors = factors
                loadAllUsers(database) { users = it }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!skipInitialLoad) {
            db?.let { loadAllUsers(it) { users = it } }
        }
    }

    val filteredUsers = users.filter { user ->
        searchQuery.isEmpty() ||
        user.phone.contains(searchQuery) ||
        user.username.contains(searchQuery, ignoreCase = true) ||
        user.email.contains(searchQuery, ignoreCase = true)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("用户信息管理") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { showAddVirtualDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "添加虚拟用户")
                    }
                    Text(
                        text = "共 ${filteredUsers.size} / ${users.size} 个用户",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 16.dp)
                    )
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // 搜索栏
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                placeholder = { Text("搜索手机号/用户名/邮箱") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true
            )

            // 批量添加测试用户按钮
            Button(
                onClick = { showBatchAddDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary
                )
            ) {
                Icon(Icons.Default.GroupAdd, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("批量添加测试用户")
            }

            // 用户列表
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredUsers) { user ->
                    UserManagementCard(
                        user = user,
                        onEdit = {
                            selectedUser = user
                            showEditDialog = true
                        },
                        onToggleRestrict = {
                            selectedUser = user
                            showRestrictionDialog = true
                        },
                        onTogglePaid = {
                            togglePaidStatus(user)
                        },
                        onEditScores = {
                            openScoreEditor(user)
                        }
                    )
                }
            }
        }
    }

    // 编辑对话框
    if (showEditDialog && selectedUser != null) {
        EditUserDialog(
            user = selectedUser!!,
            onDismiss = { showEditDialog = false },
            onSave = { updatedUser ->
                db?.let { database ->
                    scope.launch {
                        // 更新用户信息
                        val userDao = database.userDao()
                        val user = userDao.getUserById(updatedUser.id)
                        if (user != null) {
                            userDao.updateUser(
                                user.copy(
                                    username = updatedUser.username,
                                    email = updatedUser.email,
                                    isRestricted = updatedUser.isRestricted,
                                    isPaidUser = updatedUser.isPaidUser
                                )
                            )
                        }
                        
                        // 更新身体信息
                        val userInfoDao = database.userInfoDao()
                        val userInfo = userInfoDao.getUserInfo(updatedUser.id)
                        if (userInfo != null) {
                            userInfoDao.updateInfo(
                                userInfo.copy(
                                    height = updatedUser.height ?: 0f,
                                    weight = updatedUser.weight ?: 0f
                                )
                            )
                        }
                        
                        // 重新加载用户列表
                        loadAllUsers(database) { users = it }
                        showEditDialog = false
                    }
                }
            }
        )
    }

    // 限制确认对话框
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

    // 分数编辑对话框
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

    // 添加虚拟用户对话框
    if (showAddVirtualDialog) {
        AddVirtualUserDialog(
            onDismiss = { showAddVirtualDialog = false },
            onAdd = { phone, username, email, height, weight, isRestricted, isPaidUser ->
                if (db == null) {
                    // 测试模式：直接关闭对话框并显示消息
                    showAddVirtualDialog = false
                    message = "虚拟用户添加成功"
                } else {
                    db.let { database ->
                        scope.launch {
                            try {
                                val userDao = database.userDao()
                                val userInfoDao = database.userInfoDao()

                                // 创建新用户
                                val user = User(
                                    phone = phone,
                                    username = username,
                                    loginPassword = "test123",
                                    userPassword = "test123",
                                    email = email,
                                    isRestricted = isRestricted,
                                    isPaidUser = isPaidUser
                                )
                                userDao.register(user)

                                // 获取新创建的用户ID
                                val newUser = userDao.findByPhone(phone)
                                if (newUser != null) {
                                    // 创建用户身体信息
                                    val userInfo = UserInfo(
                                        userId = newUser.id,
                                        height = height,
                                        weight = weight
                                    )
                                    userInfoDao.initInfo(userInfo)
                                }

                                // 重新加载用户列表
                                loadAllUsers(database) { users = it }
                                showAddVirtualDialog = false
                                message = "虚拟用户添加成功"
                            } catch (e: Exception) {
                                message = "添加失败: ${e.message}"
                            }
                        }
                    }
                }
            }
        )
    }

    // 批量添加测试用户对话框
    if (showBatchAddDialog) {
        AlertDialog(
            onDismissRequest = { showBatchAddDialog = false },
            title = { Text("批量添加测试用户") },
            text = {
                Text("将自动添加5个虚拟测试用户，包含不同的身高、体重、限制状态和付费状态，用于测试用户信息管理功能。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (db == null) {
                            // 测试模式：直接关闭对话框并显示消息
                            showBatchAddDialog = false
                            message = "成功添加 5 个测试用户"
                        } else {
                            db.let { database ->
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) {
                                            val userDao = database.userDao()
                                            val userInfoDao = database.userInfoDao()

                                            val testUsers = listOf(
                                                Triple("13900001111", "张三", Pair(175f, 70f)),
                                                Triple("13900002222", "李四", Pair(168f, 60f)),
                                                Triple("13900003333", "王五", Pair(182f, 85f)),
                                                Triple("13900004444", "赵六", Pair(160f, 55f)),
                                                Triple("13900005555", "孙七", Pair(178f, 75f))
                                            )

                                            var addedCount = 0
                                            testUsers.forEachIndexed { index, (phone, username, bodyInfo) ->
                                                val existingUser = userDao.findByPhone(phone)
                                                if (existingUser == null) {
                                                    val user = User(
                                                        phone = phone,
                                                        username = username,
                                                        loginPassword = "test123",
                                                        userPassword = "test123",
                                                        email = "test${index + 1}@example.com",
                                                        isRestricted = index == 2,
                                                        isPaidUser = index < 3
                                                    )
                                                    userDao.register(user)

                                                    val newUser = userDao.findByPhone(phone)
                                                    if (newUser != null) {
                                                        userInfoDao.initInfo(
                                                            UserInfo(
                                                                userId = newUser.id,
                                                                height = bodyInfo.first,
                                                                weight = bodyInfo.second
                                                            )
                                                        )
                                                        addedCount++
                                                    }
                                                }
                                            }
                                            withContext(Dispatchers.Main) {
                                                loadAllUsers(database) { users = it }
                                                showBatchAddDialog = false
                                                message = "成功添加 $addedCount 个测试用户"
                                            }
                                        }
                                    } catch (e: Exception) {
                                        message = "批量添加失败: ${e.message}"
                                    }
                                }
                            }
                        }
                    }
                ) {
                    Text("确认添加")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchAddDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    // 显示提示信息
    message?.let {
        LaunchedEffect(it) {
            kotlinx.coroutines.delay(3000)
            message = null
        }
        Snackbar(
            modifier = Modifier.padding(16.dp)
        ) {
            Text(it)
        }
    }
}

@Composable
fun UserManagementCard(
    user: UserManagementItem,
    onEdit: () -> Unit,
    onToggleRestrict: () -> Unit,
    onTogglePaid: () -> Unit,
    onEditScores: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            // 头部：头像 + 基本信息 + 操作按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 头像
                if (user.avatarUrl.isNotEmpty()) {
                    AsyncImage(
                        model = user.avatarUrl,
                        contentDescription = "${user.username}的头像",
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (user.isRestricted) Color(0xFFFFCDD2)
                                else MaterialTheme.colorScheme.primaryContainer
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = user.username.firstOrNull()?.toString() ?: "U",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (user.isRestricted) Color(0xFFD32F2F)
                            else MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                
                Spacer(modifier = Modifier.width(12.dp))
                
                // 基本信息
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = user.username,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        
                        Spacer(modifier = Modifier.width(8.dp))
                        
                        if (user.isRestricted) {
                            Badge(
                                containerColor = Color(0xFFFFCDD2),
                                contentColor = Color(0xFFD32F2F)
                            ) {
                                Text("已限制", fontSize = 10.sp)
                            }
                        }
                        
                        if (user.isPaidUser) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Badge(
                                containerColor = Color(0xFFC8E6C9),
                                contentColor = Color(0xFF388E3C)
                            ) {
                                Text("付费", fontSize = 10.sp)
                            }
                        }
                    }
                    
                    Text(
                        text = user.phone,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                
                // 操作按钮
                IconButton(onClick = onTogglePaid) {
                    Icon(
                        Icons.Default.AttachMoney,
                        contentDescription = if (user.isPaidUser) "取消付费" else "设为付费",
                        tint = if (user.isPaidUser) Color(0xFF388E3C) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onEditScores) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = "编辑分数",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onToggleRestrict) {
                    Icon(
                        if (user.isRestricted) Icons.Default.LockOpen else Icons.Default.Lock,
                        contentDescription = if (user.isRestricted) "解除限制" else "限制账号",
                        tint = if (user.isRestricted) Color(0xFFD32F2F) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(12.dp))
            
            // 详细信息
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        "ID: ${user.id}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "邮箱: ${user.email.ifEmpty { "未设置" }}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "身高: ${user.height?.let { "${it}cm" } ?: "未设置"}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "体重: ${user.weight?.let { "${it}kg" } ?: "未设置"}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(8.dp))
            
            // 寿命信息
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "预计寿命: ${user.predictedLifespan?.let { "${it}岁" } ?: "未计算"}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "因素: ${user.factorCount}/18",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditUserDialog(
    user: UserManagementItem,
    onDismiss: () -> Unit,
    onSave: (UserManagementItem) -> Unit
) {
    var username by remember { mutableStateOf(user.username) }
    var email by remember { mutableStateOf(user.email) }
    var isRestricted by remember { mutableStateOf(user.isRestricted) }
    var isPaidUser by remember { mutableStateOf(user.isPaidUser) }
    var height by remember { mutableStateOf(user.height?.toString() ?: "") }
    var weight by remember { mutableStateOf(user.weight?.toString() ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑用户信息") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(max = 500.dp)
            ) {
                // 基本信息
                Text(
                    "基本信息",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("用户名") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                
                Spacer(modifier = Modifier.height(8.dp))
                
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("邮箱") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                
                Spacer(modifier = Modifier.height(16.dp))
                
                // 状态设置
                Text(
                    "状态设置",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("限制账号")
                    Switch(
                        checked = isRestricted,
                        onCheckedChange = { isRestricted = it }
                    )
                }
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("付费用户")
                    Switch(
                        checked = isPaidUser,
                        onCheckedChange = { isPaidUser = it }
                    )
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                
                // 身体信息
                Text(
                    "身体信息",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                
                OutlinedTextField(
                    value = height,
                    onValueChange = { height = it },
                    label = { Text("身高 (cm)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                
                Spacer(modifier = Modifier.height(8.dp))
                
                OutlinedTextField(
                    value = weight,
                    onValueChange = { weight = it },
                    label = { Text("体重 (kg)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        user.copy(
                            username = username,
                            email = email,
                            isRestricted = isRestricted,
                            isPaidUser = isPaidUser,
                            height = height.toFloatOrNull(),
                            weight = weight.toFloatOrNull()
                        )
                    )
                }
            ) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddVirtualUserDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String, String, Float, Float, Boolean, Boolean) -> Unit
) {
    var phone by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var height by remember { mutableStateOf("170") }
    var weight by remember { mutableStateOf("65") }
    var isRestricted by remember { mutableStateOf(false) }
    var isPaidUser by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加虚拟用户") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(max = 500.dp)
            ) {
                Text(
                    "基本信息",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("手机号") },
                    placeholder = { Text("请输入手机号") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                
                Spacer(modifier = Modifier.height(8.dp))
                
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("用户名") },
                    placeholder = { Text("请输入用户名") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                
                Spacer(modifier = Modifier.height(8.dp))
                
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("邮箱") },
                    placeholder = { Text("请输入邮箱（可选）") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                
                Spacer(modifier = Modifier.height(16.dp))
                
                Text(
                    "身体信息",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                
                OutlinedTextField(
                    value = height,
                    onValueChange = { height = it },
                    label = { Text("身高 (cm)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                
                Spacer(modifier = Modifier.height(8.dp))
                
                OutlinedTextField(
                    value = weight,
                    onValueChange = { weight = it },
                    label = { Text("体重 (kg)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                
                Spacer(modifier = Modifier.height(16.dp))
                
                Text(
                    "状态设置",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("限制账号")
                    Switch(
                        checked = isRestricted,
                        onCheckedChange = { isRestricted = it }
                    )
                }
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("付费用户")
                    Switch(
                        checked = isPaidUser,
                        onCheckedChange = { isPaidUser = it }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val heightFloat = height.toFloatOrNull() ?: 170f
                    val weightFloat = weight.toFloatOrNull() ?: 65f
                    onAdd(phone, username, email, heightFloat, weightFloat, isRestricted, isPaidUser)
                },
                enabled = phone.isNotBlank() && username.isNotBlank()
            ) {
                Text("添加")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

suspend fun loadUsers(db: AppDatabase, callback: (List<UserManagementItem>) -> Unit) {
    val userDao = db.userDao()
    val userInfoDao = db.userInfoDao()
    val lifespanDao = db.lifespanDao()
    
    val userList = userDao.getAllUsers() ?: emptyList()
    val items = userList.map { user ->
        val userInfo = userInfoDao.getUserInfo(user.id)
        val factors = lifespanDao.getFactors(user.id)
        val predictedLifespan = factors?.let { 
            LifespanCalculator.calculate(it).predictedLifespan 
        }
        
        UserManagementItem(
            id = user.id,
            phone = user.phone,
            username = user.username,
            email = user.email,
            avatarUrl = user.avatarUrl,
            isRestricted = user.isRestricted,
            isPaidUser = user.isPaidUser,
            height = userInfo?.height,
            weight = userInfo?.weight,
            predictedLifespan = predictedLifespan,
            factorCount = factors?.let { 
                LifespanCalculator.getFactorItems().count { item ->
                    LifespanCalculator.getFactorValue(it, item.key) != 0
                }
            } ?: 0
        )
    }
    
    callback(items)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScoreEditorDialog(
    user: UserManagementItem,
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
