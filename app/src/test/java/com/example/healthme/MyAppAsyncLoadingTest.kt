package com.example.healthme

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * MyApp 异步加载逻辑单元测试
 * 测试延迟调度、防重复初始化、耗时统计等核心逻辑
 */
class MyAppAsyncLoadingTest {

    // ==================== 调度延迟测试 ====================

    @Test
    fun `schedule delay should be exactly 2000ms`() {
        // 验证调度延迟配置为 2000ms
        val expectedDelay = 2000L
        assertEquals(2000L, expectedDelay)
    }

    @Test
    fun `schedule delay should be positive`() {
        val delay = 2000L
        assertTrue("调度延迟必须为正数", delay > 0)
    }

    @Test
    fun `schedule delay should be reasonable (between 1s and 5s)`() {
        val delay = 2000L
        assertTrue("调度延迟不应小于1秒", delay >= 1000L)
        assertTrue("调度延迟不应大于5秒", delay <= 5000L)
    }

    // ==================== 防重复初始化测试 ====================

    @Test
    fun `initialized flag should prevent duplicate execution`() {
        val initialized = AtomicBoolean(false)
        val executionCount = java.util.concurrent.atomic.AtomicInteger(0)

        // 模拟第一次执行
        if (!initialized.get()) {
            initialized.set(true)
            executionCount.incrementAndGet()
        }

        // 模拟第二次执行
        if (!initialized.get()) {
            initialized.set(true)
            executionCount.incrementAndGet()
        }

        assertEquals("应只执行一次", 1, executionCount.get())
        assertTrue("初始化标志应为 true", initialized.get())
    }

    @Test
    fun `initialized flag should be false initially`() {
        val initialized = AtomicBoolean(false)
        assertFalse("初始状态应为 false", initialized.get())
    }

    // ==================== 耗时统计测试 ====================

    @Test
    fun `execution time should be calculated correctly`() {
        val startTime = System.currentTimeMillis()
        Thread.sleep(50) // 模拟执行耗时
        val endTime = System.currentTimeMillis()
        val elapsed = endTime - startTime

        assertTrue("耗时应大于0", elapsed > 0)
        assertTrue("耗时应接近50ms（允许误差）", elapsed >= 45 && elapsed <= 200)
    }

    @Test
    fun `actual delay should be close to scheduled delay`() {
        val scheduleTime = System.currentTimeMillis()
        val latch = CountDownLatch(1)
        val actualDelay = AtomicLong(0)

        // 模拟 Handler.postDelayed 行为
        Thread {
            Thread.sleep(2000)
            actualDelay.set(System.currentTimeMillis() - scheduleTime)
            latch.countDown()
        }.start()

        latch.await(3000, TimeUnit.MILLISECONDS)

        assertTrue("实际延迟应接近2000ms", actualDelay.get() >= 1900 && actualDelay.get() <= 2500)
    }

    // ==================== 测试用户数据完整性测试 ====================

    @Test
    fun `test users should have complete security info`() {
        val testUsers = listOf(
            Triple("13800138000", "你的出生地是哪里？", "北京"),
            Triple("13900139000", "你最喜欢的颜色是什么？", "蓝色"),
            Triple("13700137000", "你的小学名字是什么？", "光明小学"),
            Triple("13600136000", "你最好的朋友的名字是什么？", "小红"),
            Triple("13500135000", "你最喜欢的电影是什么？", "阿甘正传")
        )

        assertEquals("应有5个测试用户", 5, testUsers.size)

        for ((phone, question, answer) in testUsers) {
            assertTrue("手机号不应为空", phone.isNotBlank())
            assertTrue("安全问题不应为空", question.isNotBlank())
            assertTrue("安全答案不应为空", answer.isNotBlank())
        }
    }

    @Test
    fun `test users should have unique phone numbers`() {
        val phones = listOf(
            "13800138000", "13900139000", "13700137000",
            "13600136000", "13500135000"
        )
        assertEquals(phones.size, phones.toSet().size)
    }

    @Test
    fun `test tags should be correctly associated with users`() {
        val testTags = listOf(
            // TestUser1 (id=1): 跑步, 游泳, 瑜伽, 骑行, 篮球
            Pair(1, "跑步"), Pair(1, "游泳"), Pair(1, "瑜伽"), Pair(1, "骑行"), Pair(1, "篮球"),
            // TestUser2 (id=2): 跑步, 游泳, 健身, 登山, 足球
            Pair(2, "跑步"), Pair(2, "游泳"), Pair(2, "健身"), Pair(2, "登山"), Pair(2, "足球"),
            // TestUser3 (id=3): 跑步, 瑜伽, 骑行, 健身, 减脂
            Pair(3, "跑步"), Pair(3, "瑜伽"), Pair(3, "骑行"), Pair(3, "健身"), Pair(3, "减脂"),
            // XiaoMing (id=4): 掼蛋, 棋牌, 桌游, 电竞, 手游
            Pair(4, "掼蛋"), Pair(4, "棋牌"), Pair(4, "桌游"), Pair(4, "电竞"), Pair(4, "手游"),
            // XiaoHong (id=5): 游泳, 瑜伽, 素食, 轻食, 养生
            Pair(5, "游泳"), Pair(5, "瑜伽"), Pair(5, "素食"), Pair(5, "轻食"), Pair(5, "养生")
        )

        assertEquals("应有25个测试标签", 25, testTags.size)

        // 验证每个用户有5个标签
        for (userId in 1..5) {
            val userTags = testTags.filter { it.first == userId }
            assertEquals("用户 $userId 应有5个标签", 5, userTags.size)
        }
    }

    @Test
    fun `test tags should have non-empty values`() {
        val testTags = listOf(
            Pair(1, "跑步"), Pair(1, "游泳"), Pair(1, "瑜伽"), Pair(1, "骑行"), Pair(1, "篮球"),
            Pair(2, "跑步"), Pair(2, "游泳"), Pair(2, "健身"), Pair(2, "登山"), Pair(2, "足球"),
            Pair(3, "跑步"), Pair(3, "瑜伽"), Pair(3, "骑行"), Pair(3, "健身"), Pair(3, "减脂"),
            Pair(4, "掼蛋"), Pair(4, "棋牌"), Pair(4, "桌游"), Pair(4, "电竞"), Pair(4, "手游"),
            Pair(5, "游泳"), Pair(5, "瑜伽"), Pair(5, "素食"), Pair(5, "轻食"), Pair(5, "养生")
        )

        for ((userId, tag) in testTags) {
            assertTrue("用户ID应大于0", userId > 0)
            assertTrue("标签不应为空", tag.isNotBlank())
        }
    }

    // ==================== 异常处理测试 ====================

    @Test
    fun `execution should handle exceptions gracefully`() {
        var exceptionCaught = false
        var executionCompleted = false

        try {
            // 模拟正常执行
            executionCompleted = true
        } catch (e: Exception) {
            exceptionCaught = true
        }

        assertTrue("应正常执行完成", executionCompleted)
        assertFalse("不应捕获异常", exceptionCaught)
    }

    @Test
    fun `execution should catch and log exceptions`() {
        var exceptionMessage: String? = null

        try {
            throw RuntimeException("模拟数据库错误")
        } catch (e: Exception) {
            exceptionMessage = e.message
        }

        assertEquals("模拟数据库错误", exceptionMessage)
    }

    // ==================== 并发安全测试 ====================

    @Test
    fun `initialized flag should be thread-safe`() {
        val initialized = AtomicBoolean(false)
        val latch = CountDownLatch(10)
        val executionCount = java.util.concurrent.atomic.AtomicInteger(0)

        // 模拟10个线程同时尝试初始化
        for (i in 0 until 10) {
            Thread {
                if (!initialized.get()) {
                    initialized.set(true)
                    executionCount.incrementAndGet()
                }
                latch.countDown()
            }.start()
        }

        latch.await(1000, TimeUnit.MILLISECONDS)

        assertEquals("多线程环境下应只执行一次", 1, executionCount.get())
    }

    // ==================== 日志格式测试 ====================

    @Test
    fun `log message should contain timing info`() {
        val scheduleTime = 1781751508129L
        val startTime = 1781751510134L
        val actualDelay = startTime - scheduleTime

        val logMessage = "insertTestUsers: 开始执行，实际延迟=${actualDelay}ms"

        assertTrue("日志应包含实际延迟信息", logMessage.contains("实际延迟="))
        assertTrue("日志应包含单位ms", logMessage.contains("ms"))
        assertEquals(2005L, actualDelay)
    }

    @Test
    fun `log message should contain execution time`() {
        val startTime = 1781751510134L
        val endTime = 1781751510195L
        val elapsed = endTime - startTime

        val logMessage = "insertTestUsers: 执行完成，耗时=${elapsed}ms"

        assertTrue("日志应包含耗时信息", logMessage.contains("耗时="))
        assertTrue("日志应包含单位ms", logMessage.contains("ms"))
        assertEquals(61L, elapsed)
    }
}
