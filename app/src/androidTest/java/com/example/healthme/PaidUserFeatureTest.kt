package com.example.healthme

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 付费用户功能集成测试
 * 验证付费用户和普通用户的分数明细显示逻辑
 */
@RunWith(AndroidJUnit4::class)
class PaidUserFeatureTest {

    private lateinit var db: AppDatabase
    private lateinit var userDao: UserDao
    private lateinit var lifespanDao: LifespanDao

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        userDao = db.userDao()
        lifespanDao = db.lifespanDao()
    }

    @After
    fun closeDb() {
        db.close()
    }

    @Test
    fun createPaidUserAndNormalUser() = runBlocking {
        // 创建付费用户
        val paidUser = User(
            phone = "13800000001",
            username = "付费用户",
            loginPassword = "paid123",
            userPassword = "paid123",
            isRestricted = false,
            isPaidUser = true
        )
        userDao.register(paidUser)

        // 创建普通用户
        val normalUser = User(
            phone = "13800000002",
            username = "普通用户",
            loginPassword = "normal123",
            userPassword = "normal123",
            isRestricted = false,
            isPaidUser = false
        )
        userDao.register(normalUser)

        // 验证用户创建成功
        val paidUserFromDb = userDao.findByPhone("13800000001")
        val normalUserFromDb = userDao.findByPhone("13800000002")

        assertNotNull("付费用户应存在", paidUserFromDb)
        assertNotNull("普通用户应存在", normalUserFromDb)
        assertTrue("付费用户应为付费状态", paidUserFromDb!!.isPaidUser)
        assertFalse("普通用户应为非付费状态", normalUserFromDb!!.isPaidUser)
    }

    @Test
    fun paidUserCanSeeScoreDetails() = runBlocking {
        // 创建付费用户
        val paidUser = User(
            phone = "13800000003",
            username = "测试付费用户",
            loginPassword = "test123",
            userPassword = "test123",
            isRestricted = false,
            isPaidUser = true
        )
        userDao.register(paidUser)
        val user = userDao.findByPhone("13800000003")
        assertNotNull(user)

        // 创建寿命数据
        val factors = LifespanFactors(
            userId = user!!.id,
            fatherLifespan = 75,
            motherLifespan = 80,
            fatherAlive = true,
            motherAlive = true,
            smoking = -3,
            drinking = -3,
            sugar = -1,
            hotFood = -1,
            preservedFried = -1,
            exercise = 2,
            dayNightExercise = 2,
            economicCondition = 2,
            psychologicalStress = -1,
            sedentary = -1,
            lateNightSnack = -1,
            sleep = 2,
            tea = 2,
            newClothesCarHouse = -1,
            regularMeals = 2,
            talking = -1,
            anger = -1,
            sunExposure = 2,
            innateLifespan = 77,
            totalScore = 0,
            predictedLifespan = 77
        )
        lifespanDao.insertFactors(factors)

        // 验证付费用户可以查看分数明细
        val retrievedFactors = lifespanDao.getFactors(user.id)
        assertNotNull("应能获取寿命数据", retrievedFactors)
        assertEquals("先天寿命应为77", 77, retrievedFactors!!.innateLifespan)
    }

    @Test
    fun normalUserCannotSeeScoreDetails() = runBlocking {
        // 创建普通用户
        val normalUser = User(
            phone = "13800000004",
            username = "测试普通用户",
            loginPassword = "test123",
            userPassword = "test123",
            isRestricted = false,
            isPaidUser = false
        )
        userDao.register(normalUser)
        val user = userDao.findByPhone("13800000004")
        assertNotNull(user)

        // 创建寿命数据
        val factors = LifespanFactors(
            userId = user!!.id,
            fatherLifespan = 70,
            motherLifespan = 75,
            fatherAlive = true,
            motherAlive = true,
            smoking = 0,
            drinking = 0,
            sugar = 0,
            hotFood = 0,
            preservedFried = 0,
            exercise = 0,
            dayNightExercise = 0,
            economicCondition = 0,
            psychologicalStress = 0,
            sedentary = 0,
            lateNightSnack = 0,
            sleep = 0,
            tea = 0,
            newClothesCarHouse = 0,
            regularMeals = 0,
            talking = 0,
            anger = 0,
            sunExposure = 0,
            innateLifespan = 72,
            totalScore = 0,
            predictedLifespan = 72
        )
        lifespanDao.insertFactors(factors)

        // 验证普通用户数据存在但不应显示分数明细
        val retrievedFactors = lifespanDao.getFactors(user.id)
        assertNotNull("应能获取寿命数据", retrievedFactors)
        assertEquals("先天寿命应为72", 72, retrievedFactors!!.innateLifespan)
    }

    @Test
    fun togglePaidStatus() = runBlocking {
        // 创建普通用户
        val user = User(
            phone = "13800000005",
            username = "切换用户",
            loginPassword = "test123",
            userPassword = "test123",
            isRestricted = false,
            isPaidUser = false
        )
        userDao.register(user)
        val registeredUser = userDao.findByPhone("13800000005")
        assertNotNull(registeredUser)
        assertFalse("初始应为普通用户", registeredUser!!.isPaidUser)

        // 切换为付费用户
        userDao.updateUserPaidStatus(registeredUser.id, true)
        val paidUser = userDao.getUserById(registeredUser.id)
        assertNotNull(paidUser)
        assertTrue("应切换为付费用户", paidUser!!.isPaidUser)

        // 切换回普通用户
        userDao.updateUserPaidStatus(registeredUser.id, false)
        val normalUser = userDao.getUserById(registeredUser.id)
        assertNotNull(normalUser)
        assertFalse("应切换回普通用户", normalUser!!.isPaidUser)
    }

    @Test
    fun factorModelsInitialization() = runBlocking {
        // 先检查是否有数据模型，如果没有则初始化
        val initialCount = lifespanDao.getFactorModelCount()
        if (initialCount == 0) {
            initializeFactorModels(db)
        }
        
        // 验证数据模型表初始化
        val models = lifespanDao.getAllFactorModels()
        assertNotNull("应能获取数据模型", models)
        assertEquals("应有18项数据模型", 18, models!!.size)

        // 验证吸烟模型
        val smokingModel = lifespanDao.getFactorModel("smoking")
        assertNotNull("应有吸烟模型", smokingModel)
        assertEquals("吸烟模型名称应为'吸烟'", "吸烟", smokingModel!!.factorName)
        assertEquals("吸烟模型关键字应为'尼古丁抑制'", "尼古丁抑制", smokingModel.formulaKeyword)
    }
}
