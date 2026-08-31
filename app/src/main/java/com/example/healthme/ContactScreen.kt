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

data class ContactItem(
    val id: Int,
    val name: String,
    val avatar: String,
    val lastMessage: String,
    val time: String,
    val unread: Int,
    val color: Color
)

@Composable
fun ContactScreen(userId: Int, onNavigateToTagSelection: () -> Unit, onNavigateToFriendMatch: () -> Unit) {
    var selectedTab by remember { mutableStateOf(0) }
    var friendReloadTrigger by remember { mutableStateOf(0) }
    val tabs = listOf("消息", "好友")

    Column {
        // Top bar with tabs
        Surface(
            color = MaterialTheme.colorScheme.primary,
            tonalElevation = 4.dp
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "联系",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    IconButton(onClick = {
                        if (selectedTab == 0) {
                            // 消息tab的操作
                        } else {
                            onNavigateToFriendMatch()
                        }
                    }) {
                        AnimatedIcon(
                            icon = if (selectedTab == 0) Icons.Default.Add else Icons.Default.PersonAdd,
                            color = Color.White,
                            animationType = if (selectedTab == 0) IconAnimationType.Pulsing else IconAnimationType.Breathing,
                            size = 24.dp,
                            enableBackground = false
                        )
                    }
                }

                // Tabs
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    tabs.forEachIndexed { index, tab ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { selectedTab = index }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = tab,
                                    fontSize = 16.sp,
                                    fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selectedTab == index) Color.White else Color.White.copy(alpha = 0.6f)
                                )
                                if (selectedTab == index) {
                                    Box(
                                        modifier = Modifier
                                            .width(40.dp)
                                            .height(3.dp)
                                            .background(Color.White, RoundedCornerShape(2.dp))
                                    )
                                }
                            }
                        }
                    }
                }

                // Search bar (only for messages tab)
                if (selectedTab == 0) {
                    var searchQuery by remember { mutableStateOf("") }
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("搜索消息", color = Color.White.copy(alpha = 0.7f)) },
                        leadingIcon = {
                            AnimatedIcon(
                                icon = Icons.Default.Search,
                                color = Color.White.copy(alpha = 0.7f),
                                animationType = IconAnimationType.Floating,
                                size = 20.dp,
                                enableBackground = false
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.5f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        shape = RoundedCornerShape(24.dp)
                    )
                }
            }
        }

        // Content
        when (selectedTab) {
            0 -> MessageTabContent()
            1 -> {
                // Trigger reload when switching to friend tab
                LaunchedEffect(selectedTab) {
                    friendReloadTrigger++
                }
                FriendTabContent(userId, friendReloadTrigger, onNavigateToTagSelection)
            }
        }
    }
}

@Composable
fun MessageTabContent() {
    val contacts = remember {
        listOf(
            ContactItem(1, "健康助手", "健", "今日步数达标，继续保持！", "10:30", 2, Color(0xFF4CAF50)),
            ContactItem(2, "睡眠管家", "睡", "昨晚睡眠质量良好", "09:15", 0, Color(0xFF2196F3)),
            ContactItem(3, "掼蛋达人", "掼", "今天来一局？", "昨天", 1, Color(0xFFFF5722)),
            ContactItem(4, "营养师", "营", "今日饮食建议已发送", "昨天", 0, Color(0xFFFF9800)),
            ContactItem(5, "游戏高手", "游", "24分游戏攻略分享", "周一", 0, Color(0xFF9C27B0)),
            ContactItem(6, "运动教练", "运", "推荐今日运动计划", "周日", 3, Color(0xFFE91E63)),
            ContactItem(7, "光照管家", "光", "今日光照时长不足", "周六", 0, Color(0xFFFFEB3B)),
            ContactItem(8, "系统通知", "系", "应用更新提示", "周五", 0, Color(0xFF607D8B))
        )
    }

    LazyColumn {
        items(contacts) { contact ->
            ContactListItem(contact = contact)
        }
    }
}

@Composable
fun FriendTabContent(userId: Int, reloadTrigger: Int, onNavigateToTagSelection: () -> Unit) {
    val db = AppDatabase.instance
    var friends by remember { mutableStateOf<List<FriendItem>>(emptyList()) }
    var hasTags by remember { mutableStateOf<Boolean?>(null) }

    // Reload when userId changes or reloadTrigger changes
    LaunchedEffect(userId, reloadTrigger) {
        val myTags = db.userTagDao().getTagNames(userId)
        if (myTags.isEmpty()) {
            hasTags = false
        } else {
            hasTags = true

            // 使用 Flow 查询好友列表，好友关系变化时自动更新
            db.friendDao().getFriendsFlow(userId).collect { friendList ->
                val friendUserIds = friendList.map { friend ->
                    if (friend.userId == userId) friend.friendId else friend.userId
                }.distinct()

                // 获取用户数据（Flow 响应式）
                db.userDao().getUsersByIdsFlow(friendUserIds).collect { users ->
                    val usersMap = users.associateBy { it.id }
                    val friendItems = mutableListOf<FriendItem>()
                    val colors = listOf(
                        Color(0xFF4CAF50), Color(0xFF2196F3), Color(0xFFFF5722),
                        Color(0xFFFF9800), Color(0xFF9C27B0), Color(0xFFE91E63)
                    )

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
            }
        }
    }

    // If we haven't checked tags yet, show loading
    if (hasTags == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
    } else if (!hasTags!!) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                AnimatedIcon(
                    icon = Icons.Default.Tag,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    animationType = IconAnimationType.Breathing,
                    size = 64.dp,
                    enableBackground = false
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    "请先选择兴趣标签",
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(onClick = onNavigateToTagSelection) {
                    Text("选择标签")
                }
            }
        }
    } else if (friends.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                AnimatedIcon(
                    icon = Icons.Default.PersonOutline,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    animationType = IconAnimationType.Floating,
                    size = 64.dp,
                    enableBackground = false
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    "暂无好友",
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "点击右上角按钮匹配好友",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    } else {
        LazyColumn {
            items(friends) { friend ->
                FriendListItem(friend = friend)
            }
        }
    }
}

@Composable
fun ContactListItem(contact: ContactItem) {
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
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(contact.color),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = contact.avatar,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Content
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = contact.name,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = contact.time,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = contact.lastMessage,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            // Unread badge
            if (contact.unread > 0) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF1744)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${contact.unread}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
    }
}
