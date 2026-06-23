package com.example.healthme

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface AchievementDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun unlockAchievement(achievement: UserAchievement)

    @Query("SELECT * FROM user_achievement WHERE userId = :userId")
    suspend fun getUserAchievements(userId: Int): List<UserAchievement>

    @Query("SELECT COUNT(*) FROM user_achievement WHERE userId = :userId")
    suspend fun getUnlockedCount(userId: Int): Int

    @Query("SELECT EXISTS(SELECT 1 FROM user_achievement WHERE userId = :userId AND achievementType = :type)")
    suspend fun isUnlocked(userId: Int, type: String): Boolean
}
