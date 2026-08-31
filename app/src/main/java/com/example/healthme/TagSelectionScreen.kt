package com.example.healthme

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

data class TagCategory(
    val name: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val tags: List<String>
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TagSelectionScreen(userId: Int, onComplete: () -> Unit) {
    val scope = rememberCoroutineScope()
    val db = AppDatabase.instance
    
    val tagCategories = remember {
        listOf(
            TagCategory("运动健身", Icons.Default.FitnessCenter, listOf("跑步", "游泳", "瑜伽", "骑行", "篮球", "足球", "健身", "登山")),
            TagCategory("饮食健康", Icons.Default.Restaurant, listOf("素食", "健身餐", "低糖", "低脂", "高蛋白", "有机", "轻食", "养生")),
            TagCategory("游戏娱乐", Icons.Default.SportsEsports, listOf("掼蛋", "24分", "棋牌", "桌游", "电竞", "单机", "手游", "休闲")),
            TagCategory("生活习惯", Icons.Default.Bedtime, listOf("早起", "夜猫子", "午睡", "运动打卡", "喝水打卡", "冥想", "阅读", "音乐")),
            TagCategory("健康目标", Icons.Default.MonitorHeart, listOf("减脂", "增肌", "塑形", "改善睡眠", "调理饮食", "减压", "提高体能", "保持健康"))
        )
    }
    
    var selectedTags by remember { mutableStateOf(setOf<String>()) }
    var currentCategory by remember { mutableStateOf(0) }
    
    // Function to save tags and complete
    fun saveAndComplete() {
        android.util.Log.d("TagSelection", "saveAndComplete called, userId: $userId, selectedTags: ${selectedTags.joinToString(", ")}")
        if (selectedTags.isNotEmpty()) {
            scope.launch {
                try {
                    // Check if user exists
                    val user = db.userDao().getUserById(userId)
                    android.util.Log.d("TagSelection", "User exists: ${user != null}, userId: $userId")
                    
                    android.util.Log.d("TagSelection", "Deleting all tags for userId: $userId")
                    db.userTagDao().deleteAllTags(userId)
                    val tagsToInsert = selectedTags.map { tag -> UserTag(userId = userId, tag = tag) }
                    val startTime = System.currentTimeMillis()
                    db.userTagDao().insertTags(tagsToInsert)
                    val elapsed = System.currentTimeMillis() - startTime
                    android.util.Log.d("BatchWritePerf", "insertTags: ${tagsToInsert.size} tags in ${elapsed}ms (batch)")
                    android.util.Log.d("TagSelection", "Saved ${selectedTags.size} tags for user $userId: ${selectedTags.joinToString(", ")}")
                    // Verify tags were saved
                    val savedTags = db.userTagDao().getTagNames(userId)
                    android.util.Log.d("TagSelection", "Verification - saved tags for userId $userId: ${savedTags.joinToString(", ")}")
                } catch (e: Exception) {
                    android.util.Log.e("TagSelection", "Failed to save tags: ${e.message}", e)
                }
                // Switch to main thread for navigation
                withContext(kotlinx.coroutines.Dispatchers.Main) {
                    android.util.Log.d("TagSelection", "Navigating back")
                    onComplete()
                }
            }
        } else {
            android.util.Log.d("TagSelection", "No tags selected, navigating back")
            onComplete()
        }
    }
    
    // Intercept system back button to save tags
    BackHandler {
        saveAndComplete()
    }
    
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("选择兴趣标签") },
                navigationIcon = {
                    IconButton(onClick = { saveAndComplete() }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    Text(
                        "${selectedTags.size}/5",
                        modifier = Modifier.padding(end = 16.dp),
                        fontSize = 14.sp,
                        color = if (selectedTags.size > 5) Color.Red else MaterialTheme.colorScheme.onSurface
                    )
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { saveAndComplete() },
                modifier = Modifier
                    .padding(bottom = 120.dp)
                    .testTag("complete_selection_button"),
                containerColor = if (selectedTags.isNotEmpty() && selectedTags.size <= 5) 
                    MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (selectedTags.isNotEmpty() && selectedTags.size <= 5)
                    MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            ) {
                Text("完成 (${selectedTags.size}/5)")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Category tabs
            ScrollableTabRow(
                selectedTabIndex = currentCategory,
                modifier = Modifier.fillMaxWidth()
            ) {
                tagCategories.forEachIndexed { index, category ->
                    Tab(
                        selected = currentCategory == index,
                        onClick = { currentCategory = index },
                        text = { Text(category.name) },
                        icon = { Icon(category.icon, contentDescription = null) }
                    )
                }
            }
            
            // Tags grid
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(16.dp)
            ) {
                item {
                    Text(
                        "选择你感兴趣的标签（最多5个）",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                }
                
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // 将标签分成多行，每行最多4个
                        tagCategories[currentCategory].tags.chunked(4).forEach { rowTags ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowTags.forEach { tag ->
                                    val isSelected = selectedTags.contains(tag)
                                    TagChip(
                                        tag = tag,
                                        isSelected = isSelected,
                                        onClick = {
                                            selectedTags = if (isSelected) {
                                                selectedTags - tag
                                            } else {
                                                if (selectedTags.size < 5) {
                                                    selectedTags + tag
                                                } else {
                                                    selectedTags
                                                }
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TagChip(tag: String, isSelected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .clickable(onClick = onClick)
            .border(
                width = 1.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(16.dp)
            )
            .background(
                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent
    ) {
        Text(
            text = tag,
            fontSize = 14.sp,
            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
        )
    }
}
