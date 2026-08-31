package com.example.healthme

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

@Dao
interface UserStatsDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStats(stats: UserStats)

    @Update
    suspend fun updateStats(stats: UserStats)

    @Query("SELECT * FROM user_stats WHERE userId = :userId")
    suspend fun getStats(userId: Int): UserStats?

    @Query("SELECT * FROM user_stats ORDER BY totalGames DESC LIMIT :limit")
    suspend fun getLeaderboard(limit: Int = 10): List<UserStats>

    @Query("SELECT * FROM user_stats WHERE guandanTotal > 0 ORDER BY guandanWins DESC LIMIT :limit")
    suspend fun getGuandanLeaderboard(limit: Int = 10): List<UserStats>

    @Query("SELECT * FROM user_stats WHERE game24Total > 0 ORDER BY game24Wins DESC LIMIT :limit")
    suspend fun getGame24Leaderboard(limit: Int = 10): List<UserStats>

    @Query("SELECT * FROM user_stats ORDER BY totalScore DESC LIMIT :limit")
    suspend fun getScoreLeaderboard(limit: Int = 10): List<UserStats>

    @Query("UPDATE user_stats SET lastActiveAt = :lastActiveAt WHERE userId = :userId")
    suspend fun updateLastActive(userId: Int, lastActiveAt: Long)

    @Query("DELETE FROM user_stats WHERE userId = :userId")
    suspend fun clearUserStats(userId: Int)
}
