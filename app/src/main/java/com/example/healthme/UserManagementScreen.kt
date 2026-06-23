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
import kotlinx.coroutines.launch

data class UserManagementItem(
    val id: Int,
    val phone: String,
    val username: String,
    val email: String,
    val isRestricted: Boolean,
    val isPaidUser: Boolean,
    val height: Float?,
    val weight: Float?,
    val predictedLifespan: Int?,
    val factorCount: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserManagementScreen(onBack: () -> Unit) {
    val db = AppDatabase.instance
    val scope = rememberCoroutineScope()
    var users by remember { mutableStateOf<List<UserManagementItem>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedUser by remember { mutableStateOf<UserManagementItem?>(null) }
    var showEditDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        loadUsers(db) { users = it }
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
                scope.launch {
                    // 更新用户信息
                    val userDao = db.userDao()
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
                    val userInfoDao = db.userInfoDao()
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
                    loadUsers(db) { users = it }
                    showEditDialog = false
                }
            }
        )
    }
}

@Composable
fun UserManagementCard(
    user: UserManagementItem,
    onEdit: () -> Unit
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
            // 头部：头像 + 基本信息
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 头像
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
                
                // 编辑按钮
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = "编辑",
                        tint = MaterialTheme.colorScheme.primary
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
