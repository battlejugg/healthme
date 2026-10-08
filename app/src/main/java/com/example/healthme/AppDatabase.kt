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

val MIGRATION_19_20 = object : Migration(19, 20) {
    override fun migrate(database: SupportSQLiteDatabase) {
        // 添加头像 URL 字段
        database.execSQL("ALTER TABLE users ADD COLUMN avatarUrl TEXT NOT NULL DEFAULT ''")
    }
}

val MIGRATION_20_21 = object : Migration(20, 21) {
    override fun migrate(database: SupportSQLiteDatabase) {
        // 创建服务器游戏记录表
        database.execSQL("""
            CREATE TABLE IF NOT EXISTS server_game_records (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                serverRecordId INTEGER NOT NULL,
                userId INTEGER NOT NULL,
                gameType TEXT NOT NULL,
                gameMode TEXT NOT NULL,
                result TEXT NOT NULL,
                score INTEGER NOT NULL,
                roomId TEXT NOT NULL DEFAULT '',
                players TEXT NOT NULL DEFAULT '',
                timestamp INTEGER NOT NULL
            )
        """.trimIndent())
        database.execSQL("CREATE INDEX IF NOT EXISTS index_server_game_records_userId ON server_game_records(userId)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_server_game_records_gameType ON server_game_records(gameType)")

        // 创建聊天消息表
        database.execSQL("""
            CREATE TABLE IF NOT EXISTS chat_messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                serverMessageId INTEGER NOT NULL,
                userId INTEGER NOT NULL,
                nickname TEXT NOT NULL,
                message TEXT NOT NULL,
                roomId TEXT NOT NULL DEFAULT '',
                timestamp INTEGER NOT NULL
            )
        """.trimIndent())
        database.execSQL("CREATE INDEX IF NOT EXISTS index_chat_messages_userId ON chat_messages(userId)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_chat_messages_roomId ON chat_messages(roomId)")

        // 创建用户统计表
        database.execSQL("""
            CREATE TABLE IF NOT EXISTS user_stats (
                userId INTEGER PRIMARY KEY NOT NULL,
                totalGames INTEGER NOT NULL DEFAULT 0,
                guandanWins INTEGER NOT NULL DEFAULT 0,
                guandanTotal INTEGER NOT NULL DEFAULT 0,
                game24Wins INTEGER NOT NULL DEFAULT 0,
                game24Total INTEGER NOT NULL DEFAULT 0,
                totalScore INTEGER NOT NULL DEFAULT 0,
                createdAt INTEGER NOT NULL,
                lastActiveAt INTEGER NOT NULL
            )
        """.trimIndent())
    }
}

val MIGRATION_21_22 = object : Migration(21, 22) {
    override fun migrate(database: SupportSQLiteDatabase) {
        // 为 step_data 表添加索引
        database.execSQL("CREATE INDEX IF NOT EXISTS index_step_data_userId ON step_data(userId)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_step_data_date ON step_data(date)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_step_data_userId_date ON step_data(userId, date)")
        
        // 为 sleep_record 表添加索引
        database.execSQL("CREATE INDEX IF NOT EXISTS index_sleep_record_userId ON sleep_record(userId)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_sleep_record_date ON sleep_record(date)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_sleep_record_userId_date ON sleep_record(userId, date)")
        
        // 为 light_record 表添加索引
        database.execSQL("CREATE INDEX IF NOT EXISTS index_light_record_userId ON light_record(userId)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_light_record_date ON light_record(date)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_light_record_userId_date ON light_record(userId, date)")
        
        // 为 taste_record 表添加索引
        database.execSQL("CREATE INDEX IF NOT EXISTS index_taste_record_userId ON taste_record(userId)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_taste_record_date ON taste_record(date)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_taste_record_tasteType ON taste_record(tasteType)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_taste_record_userId_date ON taste_record(userId, date)")
        
        // 为 game_record 表添加索引
        database.execSQL("CREATE INDEX IF NOT EXISTS index_game_record_userId ON game_record(userId)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_game_record_timestamp ON game_record(timestamp)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_game_record_userId_timestamp ON game_record(userId, timestamp)")
        
        // 为 server_game_records 表添加索引
        database.execSQL("CREATE INDEX IF NOT EXISTS index_server_game_records_userId ON server_game_records(userId)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_server_game_records_timestamp ON server_game_records(timestamp)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_server_game_records_userId_timestamp ON server_game_records(userId, timestamp)")
        
        // 为 chat_messages 表添加时间戳索引
        database.execSQL("CREATE INDEX IF NOT EXISTS index_chat_messages_timestamp ON chat_messages(timestamp)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_chat_messages_userId_roomId_timestamp ON chat_messages(userId, roomId, timestamp)")
        
        // 为 user_stats 表添加排序索引
        database.execSQL("CREATE INDEX IF NOT EXISTS index_user_stats_totalGames ON user_stats(totalGames)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_user_stats_guandanWins ON user_stats(guandanWins)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_user_stats_game24Wins ON user_stats(game24Wins)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_user_stats_totalScore ON user_stats(totalScore)")
    }
}

val MIGRATION_22_23 = object : Migration(22, 23) {
    override fun migrate(database: SupportSQLiteDatabase) {
        // 创建每日健康生活方式记录表
        database.execSQL("""
            CREATE TABLE IF NOT EXISTS daily_health_records (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                userId INTEGER NOT NULL,
                date TEXT NOT NULL,
                waterGlasses INTEGER NOT NULL DEFAULT 0,
                vegetableServings INTEGER NOT NULL DEFAULT 0,
                fruitServings INTEGER NOT NULL DEFAULT 0,
                exerciseMinutes INTEGER NOT NULL DEFAULT 0,
                sleepBeforeMidnight INTEGER NOT NULL DEFAULT 0,
                sleepHours REAL NOT NULL DEFAULT 0.0,
                breakfastEaten INTEGER NOT NULL DEFAULT 0,
                sunExposureMinutes INTEGER NOT NULL DEFAULT 0,
                readingMinutes INTEGER NOT NULL DEFAULT 0,
                cigarettesSmoked INTEGER NOT NULL DEFAULT 0,
                alcoholDrinks INTEGER NOT NULL DEFAULT 0,
                sugarIntake INTEGER NOT NULL DEFAULT 0,
                friedFoodServings INTEGER NOT NULL DEFAULT 0,
                screenTimeHours REAL NOT NULL DEFAULT 0.0,
                lateNightSnack INTEGER NOT NULL DEFAULT 0,
                sedentaryHours INTEGER NOT NULL DEFAULT 0,
                totalScore INTEGER NOT NULL DEFAULT 0,
                bonusScore INTEGER NOT NULL DEFAULT 0,
                penaltyScore INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent())
        database.execSQL("CREATE INDEX IF NOT EXISTS index_daily_health_userId ON daily_health_records(userId)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_daily_health_date ON daily_health_records(date)")
        database.execSQL("CREATE INDEX IF NOT EXISTS index_daily_health_userId_date ON daily_health_records(userId, date)")
    }
}

val MIGRATION_23_24 = object : Migration(23, 24) {
    override fun migrate(database: SupportSQLiteDatabase) {
        // 每日健康记录新增刷牙次数与洗牙标记
        database.execSQL("ALTER TABLE daily_health_records ADD COLUMN teethBrushings INTEGER NOT NULL DEFAULT 0")
        database.execSQL("ALTER TABLE daily_health_records ADD COLUMN dentalCleaning INTEGER NOT NULL DEFAULT 0")
    }
}

@Database(
    entities = [User::class, StepData::class, UserInfo::class, SleepRecord::class, LightRecord::class, TasteRecord::class, UserTag::class, Friend::class, GameRecord::class, UserAchievement::class, LifespanFactors::class, LifespanFactorModel::class, SuperAdmin::class, ServerGameRecord::class, ChatMessage::class, UserStats::class, DailyHealthRecord::class],
    version = 24,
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
    abstract fun serverGameRecordDao(): ServerGameRecordDao
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun userStatsDao(): UserStatsDao
    abstract fun dailyHealthDao(): DailyHealthDao

    companion object {
        val instance: AppDatabase by lazy {
            Room.databaseBuilder(MyApp.context, AppDatabase::class.java, "healthme_db")
                .addMigrations(MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24)
                .fallbackToDestructiveMigration()
                .build()
        }
    }
}
