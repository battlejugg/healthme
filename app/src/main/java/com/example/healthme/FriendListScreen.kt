package com.example.healthme

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

data class FriendItem(
    val id: Int,
    val friendId: Int,
    val username: String,
    val avatarUrl: String = "",
    val matchedTags: List<String>,
    val lastMessage: String,
    val time: String,
    val color: Color
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendListScreen(userId: Int, onNavigateToMatch: () -> Unit) {
    val scope = rememberCoroutineScope()
    val db = AppDatabase.instance
    
    var friends by remember { mutableStateOf<List<FriendItem>>(emptyList()) }
    
    LaunchedEffect(userId) {
        val friendList = db.friendDao().getFriends(userId)
        val friendItems = mutableListOf<FriendItem>()
        
        val colors = listOf(
            Color(0xFF4CAF50), Color(0xFF2196F3), Color(0xFFFF5722),
            Color(0xFFFF9800), Color(0xFF9C27B0), Color(0xFFE91E63)
        )
        
        // 批量查询所有好友的用户信息，避免 N+1 查询
        val friendUserIds = friendList.map { friend ->
            if (friend.userId == userId) friend.friendId else friend.userId
        }.distinct()
        val usersMap = db.userDao().getUsersByIds(friendUserIds).associateBy { it.id }
        
        for ((index, friend) in friendList.withIndex()) {
            val friendUserId = if (friend.userId == userId) friend.friendId else friend.userId
            val user = usersMap[friendUserId]
            val matchedTags = friend.matchedTags.split(",").filter { it.isNotEmpty() }
            
            friendItems.add(
                FriendItem(
                    id = friend.id,
                    friendId = friendUserId,
                    username = user?.username ?: "用户$friendUserId",
                    avatarUrl = user?.avatarUrl ?: "",
                    matchedTags = matchedTags,
                    lastMessage = "匹配标签: ${matchedTags.joinToString(", ")}",
                    time = "刚刚",
                    color = colors[index % colors.size]
                )
            )
        }
        
        friends = friendItems
    }
    
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("我的好友") },
                actions = {
                    IconButton(onClick = onNavigateToMatch) {
                        Icon(Icons.Default.PersonAdd, contentDescription = "添加好友")
                    }
                }
            )
        }
    ) { padding ->
        if (friends.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.PersonOutline,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        "暂无好友",
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "点击右上方按钮匹配好友",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                items(friends) { friend ->
                    FriendListItem(friend = friend)
                }
            }
        }
    }
}

@Composable
fun FriendListItem(friend: FriendItem) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Avatar
            if (friend.avatarUrl.isNotEmpty()) {
                AsyncImage(
                    model = friend.avatarUrl,
                    contentDescription = "${friend.username}的头像",
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(friend.color),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = friend.username.firstOrNull()?.toString() ?: "F",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
            
            Spacer(modifier = Modifier.width(12.dp))
            
            // Content
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = friend.username,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = friend.time,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = friend.lastMessage,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                
                // Tags
                if (friend.matchedTags.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        friend.matchedTags.take(3).forEach { tag ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = tag,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        if (friend.matchedTags.size > 3) {
                            Text(
                                text = "+${friend.matchedTags.size - 3}",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
