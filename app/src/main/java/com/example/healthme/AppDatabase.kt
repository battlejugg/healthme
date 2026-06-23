package com.example.healthme

import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(database: SupportSQLiteDatabase) {
        // SQLite 不支持修改 NOT NULL 约束，需要重建表
        database.execSQL("""
            CREATE TABLE lifespan_factors_new (
                userId INTEGER PRIMARY KEY NOT NULL,
                fatherLifespan INTEGER,
                motherLifespan INTEGER,
                fatherAlive INTEGER NOT NULL,
                motherAlive INTEGER NOT NULL,
                smoking INTEGER NOT NULL,
                drinking INTEGER NOT NULL,
                sugar INTEGER NOT NULL,
                hotFood INTEGER NOT NULL,
                preservedFried INTEGER NOT NULL,
                exercise INTEGER NOT NULL,
                dayNightExercise INTEGER NOT NULL,
                economicCondition INTEGER NOT NULL,
                psychologicalStress INTEGER NOT NULL,
                sedentary INTEGER NOT NULL,
                lateNightSnack INTEGER NOT NULL,
                sleep INTEGER NOT NULL,
                tea INTEGER NOT NULL,
                newClothesCarHouse INTEGER NOT NULL,
                regularMeals INTEGER NOT NULL,
                talking INTEGER NOT NULL,
                anger INTEGER NOT NULL,
                sunExposure INTEGER NOT NULL,
                innateLifespan INTEGER NOT NULL,
                totalScore INTEGER NOT NULL,
                predictedLifespan INTEGER NOT NULL
            )
        """.trimIndent())

        database.execSQL("""
            INSERT INTO lifespan_factors_new (
                userId, fatherLifespan, motherLifespan, fatherAlive, motherAlive,
                smoking, drinking, sugar, hotFood, preservedFried,
                exercise, dayNightExercise, economicCondition, psychologicalStress,
                sedentary, lateNightSnack, sleep, tea, newClothesCarHouse,
                regularMeals, talking, anger, sunExposure,
                innateLifespan, totalScore, predictedLifespan
            )
            SELECT
                userId,
                CASE WHEN fatherLifespan = 0 THEN NULL ELSE fatherLifespan END,
                CASE WHEN motherLifespan = 0 THEN NULL ELSE motherLifespan END,
                fatherAlive, motherAlive,
                smoking, drinking, sugar, hotFood, preservedFried,
                exercise, dayNightExercise, economicCondition, psychologicalStress,
                sedentary, lateNightSnack, sleep, tea, newClothesCarHouse,
                regularMeals, talking, anger, sunExposure,
                innateLifespan, totalScore, predictedLifespan
            FROM lifespan_factors
        """.trimIndent())

        database.execSQL("DROP TABLE lifespan_factors")
        database.execSQL("ALTER TABLE lifespan_factors_new RENAME TO lifespan_factors")
    }
}

val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL("ALTER TABLE users ADD COLUMN isRestricted INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(database: SupportSQLiteDatabase) {
        // 添加付费用户标识
        database.execSQL("ALTER TABLE users ADD COLUMN isPaidUser INTEGER NOT NULL DEFAULT 0")
        
        // 创建数据模型表
        database.execSQL("""
            CREATE TABLE IF NOT EXISTS lifespan_factor_models (
                factorKey TEXT PRIMARY KEY NOT NULL,
                factorName TEXT NOT NULL,
                description TEXT NOT NULL,
                formulaKeyword TEXT NOT NULL,
                weight INTEGER NOT NULL,
                sortOrder INTEGER NOT NULL,
                options TEXT NOT NULL
            )
        """.trimIndent())
    }
}

val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(database: SupportSQLiteDatabase) {
        // 创建超级管理员表
        database.execSQL("""
            CREATE TABLE IF NOT EXISTS super_admins (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                phone TEXT NOT NULL,
                isVerified INTEGER NOT NULL DEFAULT 0,
                createdAt INTEGER NOT NULL
            )
        """.trimIndent())
        
        // 插入默认超级管理员手机号
        database.execSQL("""
            INSERT INTO super_admins (phone, isVerified, createdAt) 
            VALUES ('13459018366', 1, ${System.currentTimeMillis()})
        """.trimIndent())
    }
}

@Database(
    entities = [User::class, StepData::class, UserInfo::class, SleepRecord::class, LightRecord::class, TasteRecord::class, UserTag::class, Friend::class, GameRecord::class, UserAchievement::class, LifespanFactors::class, LifespanFactorModel::class, SuperAdmin::class],
    version = 19,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun stepDao(): StepDao
    abstract fun userInfoDao(): UserInfoDao
    abstract fun sleepDao(): SleepDao
    abstract fun lightDao(): LightDao
    abstract fun tasteDao(): TasteDao
    abstract fun userTagDao(): UserTagDao
    abstract fun friendDao(): FriendDao
    abstract fun gameRecordDao(): GameRecordDao
    abstract fun achievementDao(): AchievementDao
    abstract fun lifespanDao(): LifespanDao
    abstract fun superAdminDao(): SuperAdminDao

    companion object {
        val instance: AppDatabase by lazy {
            Room.databaseBuilder(MyApp.context, AppDatabase::class.java, "healthme_db")
                .addMigrations(MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19)
                .fallbackToDestructiveMigration()
                .build()
        }
    }
}
