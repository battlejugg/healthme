package com.example.healthme

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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

data class MatchUser(
    val id: Int,
    val username: String,
    val tags: List<String>,
    val matchedTags: List<String>,
    val matchCount: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendMatchScreen(userId: Int, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val db = AppDatabase.instance
    
    var matchUsers by remember { mutableStateOf<List<MatchUser>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var hasMatched by remember { mutableStateOf(false) }
    var showMessage by remember { mutableStateOf(false) }
    var messageText by remember { mutableStateOf("") }
    
    LaunchedEffect(userId) {
        isLoading = true
        val myTags = db.userTagDao().getTagNames(userId)
        
        if (myTags.isEmpty()) {
            isLoading = false
            showMessage = true
            messageText = "请先选择兴趣标签"
            return@LaunchedEffect
        }
        
        // 查找所有其他用户
        val allUsers = db.userDao().getAllUsers()?.filter { it.id != userId } ?: emptyList()
        
        // 匹配逻辑
        val matched = findMatchedUsers(db, userId, myTags)
        matchUsers = matched
        isLoading = false
    }
    
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("好友匹配") },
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
        ) {
            if (showMessage) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Text(
                        text = messageText,
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
            
            if (isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp)
                ) {
                    item {
                        Text(
                            "根据兴趣标签匹配的好友",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    }
                    
                    if (matchUsers.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "暂无匹配的好友",
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    
                    items(matchUsers) { user ->
                        MatchUserCard(
                            user = user,
                            onAddFriend = {
                                scope.launch {
                                    val existing = db.friendDao().getFriendRelation(userId, user.id)
                                    if (existing == null) {
                                        db.friendDao().insertFriend(
                                            Friend(
                                                userId = userId,
                                                friendId = user.id,
                                                matchedTags = user.matchedTags.joinToString(",")
                                            )
                                        )
                                        hasMatched = true
                                        showMessage = true
                                        messageText = "好友添加成功！"
                                    } else {
                                        showMessage = true
                                        messageText = "已经是好友了"
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MatchUserCard(user: MatchUser, onAddFriend: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF4CAF50)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = user.username.firstOrNull()?.toString() ?: "U",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                
                Spacer(modifier = Modifier.width(12.dp))
                
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = user.username,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "匹配标签: ${user.matchCount}个",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                
                Button(
                    onClick = onAddFriend,
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = "添加好友", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("添加")
                }
            }
            
            Spacer(modifier = Modifier.height(12.dp))
            
            // Matched tags - using simple Row with horizontal scroll
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                user.matchedTags.forEach { tag ->
                    Surface(
                        modifier = Modifier,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = tag,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
    }
}

suspend fun findMatchedUsers(db: AppDatabase, currentUserId: Int, myTags: List<String>): List<MatchUser> {
    // 获取所有用户
    val allUsers = db.userDao().getAllUsers()?.filter { it.id != currentUserId } ?: emptyList()

    // 批量查询所有用户的标签
    val userIds = allUsers.map { it.id }
    val allUserTags = db.userTagDao().getUserTagsByUserIds(userIds)

    // 按 userId 分组
    val tagsByUserId = allUserTags.groupBy { it.userId }

    val matchedUsers = mutableListOf<MatchUser>()

    for (user in allUsers) {
        val userTags = tagsByUserId[user.id]?.map { it.tag } ?: emptyList()
        val matched = myTags.intersect(userTags.toSet()).toList()

        if (matched.isNotEmpty()) {
            matchedUsers.add(
                MatchUser(
                    id = user.id,
                    username = user.username,
                    tags = userTags,
                    matchedTags = matched,
                    matchCount = matched.size
                )
            )
        }
    }

    // 按匹配数量排序
    return matchedUsers.sortedByDescending { it.matchCount }
}
