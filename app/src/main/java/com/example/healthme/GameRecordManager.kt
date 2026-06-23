package com.example.healthme

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 游戏记录管理器 - 统一处理游戏记录保存和成就解锁
 */
object GameRecordManager {

    /**
     * 保存游戏记录并检查成就
     */
    suspend fun saveGameRecord(
        context: Context,
        userId: Int,
        gameType: String,
        gameMode: String,
        result: String,
        score: Int = 0
    ) = withContext(Dispatchers.IO) {
        val db = AppDatabase.instance

        // 保存游戏记录
        val record = GameRecord(
            userId = userId,
            gameType = gameType,
            gameMode = gameMode,
            result = result,
            score = score
        )
        db.gameRecordDao().insertRecord(record)

        // 检查并解锁成就
        checkAndUnlockAchievements(context, userId, gameType, gameMode, result)
    }

    /**
     * 检查并解锁成就
     */
    private suspend fun checkAndUnlockAchievements(
        context: Context,
        userId: Int,
        gameType: String,
        gameMode: String,
        result: String
    ) {
        val db = AppDatabase.instance
        val achievementDao = db.achievementDao()
        val gameRecordDao = db.gameRecordDao()

        val guandanWins = gameRecordDao.getWinCount(userId, "guandan")
        val guandanTotal = gameRecordDao.getTotalGames(userId, "guandan")
        val game24Wins = gameRecordDao.getWinCount(userId, "game24")
        val game24Total = gameRecordDao.getTotalGames(userId, "game24")
        val totalGames = guandanTotal + game24Total

        // 初次游戏
        tryUnlock(achievementDao, userId, AchievementType.FIRST_GAME)

        // 掼蛋成就
        if (guandanWins >= 1) tryUnlock(achievementDao, userId, AchievementType.GUANDAN_NOVICE)
        if (guandanWins >= 5) tryUnlock(achievementDao, userId, AchievementType.GUANDAN_EXPERT)
        if (guandanWins >= 10) tryUnlock(achievementDao, userId, AchievementType.GUANDAN_MASTER)

        // 24分成就
        if (game24Wins >= 1) tryUnlock(achievementDao, userId, AchievementType.GAME24_NOVICE)
        if (game24Wins >= 5) tryUnlock(achievementDao, userId, AchievementType.GAME24_EXPERT)
        if (game24Wins >= 10) tryUnlock(achievementDao, userId, AchievementType.GAME24_MASTER)

        // 游戏达人
        if (totalGames >= 20) tryUnlock(achievementDao, userId, AchievementType.GAME_ENTHUSIAST)

        // 联机首胜
        if (gameMode == "multiplayer" && result == "win") {
            tryUnlock(achievementDao, userId, AchievementType.MULTIPLAYER_WIN)
        }

        // 十场纪念
        if (totalGames >= 10) tryUnlock(achievementDao, userId, AchievementType.TEN_GAMES)
    }

    /**
     * 尝试解锁成就（如果尚未解锁）
     */
    private suspend fun tryUnlock(
        achievementDao: AchievementDao,
        userId: Int,
        type: AchievementType
    ) {
        if (!achievementDao.isUnlocked(userId, type.id)) {
            achievementDao.unlockAchievement(
                UserAchievement(
                    id = "${userId}_${type.id}",
                    userId = userId,
                    achievementType = type.id
                )
            )
        }
    }

    /**
     * 获取用户所有成就状态
     */
    suspend fun getUserAchievements(context: Context, userId: Int): Map<AchievementType, Boolean> {
        return withContext(Dispatchers.IO) {
            val db = AppDatabase.instance
            val achievementDao = db.achievementDao()
            val unlockedIds = achievementDao.getUserAchievements(userId).map { it.achievementType }.toSet()
            AchievementType.entries.associateWith { it.id in unlockedIds }
        }
    }

    /**
     * 获取已解锁成就数量
     */
    suspend fun getUnlockedCount(context: Context, userId: Int): Int {
        return withContext(Dispatchers.IO) {
            AppDatabase.instance.achievementDao().getUnlockedCount(userId)
        }
    }
}
