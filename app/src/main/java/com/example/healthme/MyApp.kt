package com.example.healthme

import android.app.Application
import android.content.Context
import android.content.ComponentCallbacks2
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.example.healthme.auth.AdminAuthMiddleware
import com.google.android.play.core.splitcompat.SplitCompatApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MyApp : SplitCompatApplication(), ImageLoaderFactory {

    // 全局唯一的 Coil ImageLoader，便于 onTrimMemory 时统一清理内存缓存
    private val appImageLoader: ImageLoader by lazy {
        ImageLoader.Builder(this).build()
    }

    override fun newImageLoader(): ImageLoader = appImageLoader

    companion object {
        lateinit var context: Context
        private var testUsersInitialized = false
    }

    override fun onCreate() {
        super.onCreate()
        context = applicationContext
        android.util.Log.d("MyApp", "=== App 启动 ===")
        android.util.Log.d("MyApp", "onCreate: 应用初始化完成，开始调度测试数据加载")
        
        // 初始化服务器配置（默认地址由构建类型决定：debug=局域网，release=正式域名）
        ServerConfig.initialize(context)
        
        // 初始化管理员鉴权中间件
        AdminAuthMiddleware.initialize(context)
        // 初始化后端 token 存储
        com.example.healthme.auth.TokenStore.initialize(context)
        
        scheduleTestUserInsertion()
    }

    /**
     * 内存紧张时主动释放可重建资源，降低 RSS——
     * LMKD 在同优先级层内按内存占用排序，占用大的先被杀。
     * 注意：联机对局进行中（KeepAlive 有活跃连接）时不清图片缓存，
     * 避免对局界面闪烁；TRIM_MEMORY_COMPLETE 属于极端情况，照常收缩。
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
                appImageLoader.memoryCache?.clear()
                android.util.Log.d("MyApp", "onTrimMemory COMPLETE：已清空图片内存缓存")
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                appImageLoader.memoryCache?.clear()
                android.util.Log.d("MyApp", "onTrimMemory RUNNING_CRITICAL：已清理图片内存缓存")
            }
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                if (KeepAliveController.hasActiveConnections().not()) {
                    appImageLoader.memoryCache?.clear()
                    android.util.Log.d("MyApp", "界面隐藏且无对局：已清理图片内存缓存")
                }
            }
        }
    }

    private fun scheduleTestUserInsertion() {
        val scheduleTime = System.currentTimeMillis()
        android.util.Log.d("MyApp", "scheduleTestUserInsertion: 调度时间=$scheduleTime, 延迟=2000ms")
        // 延迟 2 秒后在后台线程初始化测试数据，不阻塞应用启动
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (!testUsersInitialized) {
                testUsersInitialized = true
                val startTime = System.currentTimeMillis()
                android.util.Log.d("MyApp", "insertTestUsers: 开始执行，实际延迟=${startTime - scheduleTime}ms")
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        insertTestUsers()
                        val endTime = System.currentTimeMillis()
                        android.util.Log.d("MyApp", "insertTestUsers: 执行完成，耗时=${endTime - startTime}ms")
                    } catch (e: Exception) {
                        android.util.Log.e("MyApp", "insertTestUsers: 执行失败", e)
                    }
                }
            } else {
                android.util.Log.d("MyApp", "insertTestUsers: 跳过，测试数据已初始化")
            }
        }, 2000)
    }

    private suspend fun insertTestUsers() {
        try {
            val db = AppDatabase.instance
            val userDao = db.userDao()
            val tagDao = db.userTagDao()
            
            // Check if test users already exist and need security info update
            val existing = userDao.findByPhone("13800138000")
            if (existing == null) {
                // Insert test users with security questions for password recovery testing
                userDao.register(User(
                    phone = "13800138000", 
                    username = "TestUser1", 
                    loginPassword = "123456", 
                    userPassword = "user123",
                    securityQuestion = "你的出生地是哪里？",
                    securityAnswer = "北京",
                    email = "test1@example.com"
                ))
                userDao.register(User(
                    phone = "13900139000", 
                    username = "TestUser2", 
                    loginPassword = "123456", 
                    userPassword = "user456",
                    securityQuestion = "你最喜欢的颜色是什么？",
                    securityAnswer = "蓝色",
                    email = "test2@example.com"
                ))
                userDao.register(User(
                    phone = "13700137000", 
                    username = "TestUser3", 
                    loginPassword = "123456", 
                    userPassword = "user789",
                    securityQuestion = "你的小学名字是什么？",
                    securityAnswer = "光明小学",
                    email = "test3@example.com"
                ))
                userDao.register(User(
                    phone = "13600136000", 
                    username = "XiaoMing", 
                    loginPassword = "123456", 
                    userPassword = "xiaoming",
                    securityQuestion = "你最好的朋友的名字是什么？",
                    securityAnswer = "小红",
                    email = "xiaoming@example.com"
                ))
                userDao.register(User(
                    phone = "13500135000", 
                    username = "XiaoHong", 
                    loginPassword = "123456", 
                    userPassword = "xiaohong",
                    securityQuestion = "你最喜欢的电影是什么？",
                    securityAnswer = "阿甘正传",
                    email = "xiaohong@example.com"
                ))
                android.util.Log.d("MyApp", "Test users inserted successfully")
            } else if (existing.securityQuestion.isEmpty()) {
                // Update existing users with security questions
                userDao.updateSecurityInfo("13800138000", "你的出生地是哪里？", "北京", "test1@example.com")
                userDao.updateSecurityInfo("13900139000", "你最喜欢的颜色是什么？", "蓝色", "test2@example.com")
                userDao.updateSecurityInfo("13700137000", "你的小学名字是什么？", "光明小学", "test3@example.com")
                userDao.updateSecurityInfo("13600136000", "你最好的朋友的名字是什么？", "小红", "xiaoming@example.com")
                userDao.updateSecurityInfo("13500135000", "你最喜欢的电影是什么？", "阿甘正传", "xiaohong@example.com")
                android.util.Log.d("MyApp", "Test users security info updated")
            } else {
                android.util.Log.d("MyApp", "Test users already exist with security info")
            }
            
            // Always insert test tags for matching (use INSERT OR IGNORE via try-catch)
            val testTags = listOf(
                // TestUser1 (id=1): 跑步, 游泳, 瑜伽, 骑行, 篮球
                Pair(1, "跑步"), Pair(1, "游泳"), Pair(1, "瑜伽"), Pair(1, "骑行"), Pair(1, "篮球"),
                // TestUser2 (id=2): 跑步, 游泳, 健身, 登山, 足球 (匹配2个: 跑步, 游泳)
                Pair(2, "跑步"), Pair(2, "游泳"), Pair(2, "健身"), Pair(2, "登山"), Pair(2, "足球"),
                // TestUser3 (id=3): 跑步, 瑜伽, 骑行, 健身, 减脂 (匹配3个: 跑步, 瑜伽, 骑行)
                Pair(3, "跑步"), Pair(3, "瑜伽"), Pair(3, "骑行"), Pair(3, "健身"), Pair(3, "减脂"),
                // XiaoMing (id=4): 掼蛋, 棋牌, 桌游, 电竞, 手游 (无匹配)
                Pair(4, "掼蛋"), Pair(4, "棋牌"), Pair(4, "桌游"), Pair(4, "电竞"), Pair(4, "手游"),
                // XiaoHong (id=5): 游泳, 瑜伽, 素食, 轻食, 养生 (匹配2个: 游泳, 瑜伽)
                Pair(5, "游泳"), Pair(5, "瑜伽"), Pair(5, "素食"), Pair(5, "轻食"), Pair(5, "养生")
            )
            
            var insertedCount = 0
            for ((userId, tag) in testTags) {
                try {
                    tagDao.insertTag(UserTag(userId = userId, tag = tag))
                    insertedCount++
                } catch (e: Exception) {
                    // Ignore duplicate errors
                }
            }
            android.util.Log.d("MyApp", "Test tags inserted: $insertedCount")
            
            // Insert test friend relations for N+1 query testing
            val friendDao = db.friendDao()
            val testFriends = listOf(
                // TestUser1 (id=1) 的好友
                Friend(userId = 1, friendId = 2, matchedTags = "跑步,游泳"),
                Friend(userId = 1, friendId = 3, matchedTags = "跑步,瑜伽,骑行"),
                Friend(userId = 1, friendId = 5, matchedTags = "游泳,瑜伽"),
                // TestUser2 (id=2) 的好友
                Friend(userId = 2, friendId = 1, matchedTags = "跑步,游泳"),
                Friend(userId = 2, friendId = 3, matchedTags = "跑步,健身"),
                // TestUser3 (id=3) 的好友
                Friend(userId = 3, friendId = 1, matchedTags = "跑步,瑜伽,骑行"),
                Friend(userId = 3, friendId = 2, matchedTags = "跑步,健身"),
                // XiaoMing (id=4) 的好友
                Friend(userId = 4, friendId = 1, matchedTags = ""),
                // XiaoHong (id=5) 的好友
                Friend(userId = 5, friendId = 1, matchedTags = "游泳,瑜伽"),
                Friend(userId = 5, friendId = 3, matchedTags = "瑜伽")
            )
            var friendInserted = 0
            for (friend in testFriends) {
                try {
                    friendDao.insertFriend(friend)
                    friendInserted++
                } catch (e: Exception) {
                    // Ignore duplicate errors
                }
            }
            android.util.Log.d("MyApp", "Test friends inserted: $friendInserted")
            
            // Insert test lifespan data
            val lifespanDao = db.lifespanDao()
            val testLifespanData = listOf(
                // TestUser1 (id=1): 父亲85岁, 母亲90岁 -> 先天87岁, 生活习惯较好
                LifespanFactors(
                    userId = 1,
                    fatherLifespan = 85,
                    motherLifespan = 90,
                    smoking = 0,        // 不吸烟
                    drinking = -3,      // 少量喝酒
                    sugar = -1,         // 少量糖
                    hotFood = 0,        // 不吃烫食
                    preservedFried = -1,// 少量腌制油炸
                    exercise = 2,       // 适量运动
                    dayNightExercise = 2, // 白天运动
                    economicCondition = 2, // 经济条件好
                    psychologicalStress = -1, // 小压力
                    sedentary = -1,     // 偶尔久坐
                    lateNightSnack = 0, // 不吃夜宵
                    sleep = 2,          // 睡眠充足
                    tea = 2,            // 经常喝茶
                    newClothesCarHouse = -1, // 有一些
                    regularMeals = 2,   // 很准时吃饭
                    talking = 0,        // 说话少
                    anger = 0,          // 平静
                    sunExposure = 2     // 经常晒太阳
                ),
                // TestUser2 (id=2): 父亲80岁, 母亲85岁 -> 先天82岁, 生活习惯一般
                LifespanFactors(
                    userId = 2,
                    fatherLifespan = 80,
                    motherLifespan = 85,
                    smoking = -5,       // 中等吸烟
                    drinking = -5,      // 中等喝酒
                    sugar = -2,         // 中等糖
                    hotFood = -1,       // 偶尔烫食
                    preservedFried = -2,// 中等腌制油炸
                    exercise = -1,      // 不运动
                    dayNightExercise = 0, // 不运动
                    economicCondition = 1, // 经济条件一般
                    psychologicalStress = -2, // 中等压力
                    sedentary = -2,     // 经常久坐
                    lateNightSnack = -2,// 经常夜宵
                    sleep = -1,         // 睡眠不足
                    tea = 1,            // 偶尔喝茶
                    newClothesCarHouse = -2, // 多
                    regularMeals = 0,   // 不准时
                    talking = -1,       // 说话中等
                    anger = -1,         // 容易激动
                    sunExposure = 1     // 偶尔晒太阳
                ),
                // TestUser3 (id=3): 父亲75岁, 母亲80岁 -> 先天77岁, 生活习惯较差
                LifespanFactors(
                    userId = 3,
                    fatherLifespan = 75,
                    motherLifespan = 80,
                    smoking = -7,       // 大量吸烟
                    drinking = -7,      // 大量喝酒
                    sugar = -3,         // 大量糖
                    hotFood = -2,       // 经常烫食
                    preservedFried = -3,// 大量腌制油炸
                    exercise = -1,      // 不运动
                    dayNightExercise = -1, // 晚上运动
                    economicCondition = 0, // 经济条件差
                    psychologicalStress = -3, // 大压力
                    sedentary = -3,     // 严重久坐
                    lateNightSnack = -3,// 每天夜宵
                    sleep = -3,         // 严重睡眠不足
                    tea = 0,            // 不喝茶
                    newClothesCarHouse = -3, // 很多
                    regularMeals = 0,   // 不准时
                    talking = -2,       // 说话多
                    anger = -2,         // 经常生气
                    sunExposure = 0     // 不晒太阳
                ),
                // XiaoMing (id=4): 父亲90岁, 母亲95岁 -> 先天92岁, 生活习惯很好
                LifespanFactors(
                    userId = 4,
                    fatherLifespan = 90,
                    motherLifespan = 95,
                    smoking = 0,        // 不吸烟
                    drinking = 0,       // 不喝酒
                    sugar = 0,          // 不吃糖
                    hotFood = 0,        // 不吃烫食
                    preservedFried = 0, // 不吃腌制油炸
                    exercise = 2,       // 适量运动
                    dayNightExercise = 2, // 白天运动
                    economicCondition = 3, // 经济条件很好
                    psychologicalStress = 0, // 无压力
                    sedentary = 0,      // 不久坐
                    lateNightSnack = 0, // 不吃夜宵
                    sleep = 2,          // 睡眠充足
                    tea = 3,            // 每天喝茶
                    newClothesCarHouse = 0, // 无
                    regularMeals = 2,   // 很准时
                    talking = 0,        // 说话少
                    anger = 0,          // 平静
                    sunExposure = 2     // 经常晒太阳
                ),
                // XiaoHong (id=5): 父亲88岁, 母亲92岁 -> 先天90岁, 生活习惯良好
                LifespanFactors(
                    userId = 5,
                    fatherLifespan = 88,
                    motherLifespan = 92,
                    smoking = 0,        // 不吸烟
                    drinking = -3,      // 少量喝酒
                    sugar = 0,          // 不吃糖
                    hotFood = 0,        // 不吃烫食
                    preservedFried = -1,// 少量腌制油炸
                    exercise = 2,       // 适量运动
                    dayNightExercise = 2, // 白天运动
                    economicCondition = 2, // 经济条件好
                    psychologicalStress = -1, // 小压力
                    sedentary = -1,     // 偶尔久坐
                    lateNightSnack = -1,// 偶尔夜宵
                    sleep = 0,          // 睡眠一般
                    tea = 2,            // 经常喝茶
                    newClothesCarHouse = -1, // 有一些
                    regularMeals = 1,   // 准时吃饭
                    talking = 0,        // 说话少
                    anger = 0,          // 平静
                    sunExposure = 1     // 偶尔晒太阳
                )
            )
            
            for (data in testLifespanData) {
                try {
                    val calculated = LifespanCalculator.calculate(data)
                    lifespanDao.insertFactors(calculated)
                } catch (e: Exception) {
                    android.util.Log.e("MyApp", "Failed to insert lifespan data for user ${data.userId}: ${e.message}")
                }
            }
            android.util.Log.d("MyApp", "Test lifespan data inserted successfully")
        } catch (e: Exception) {
            android.util.Log.e("MyApp", "Failed to insert test data: ${e.message}")
        }
    }
}
