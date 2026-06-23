package com.example.healthme

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface GameRecordDao {
    @Insert
    suspend fun insertRecord(record: GameRecord)

    @Query("SELECT * FROM game_record WHERE userId=:userId ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecords(userId: Int, limit: Int = 20): List<GameRecord>

    @Query("SELECT COUNT(*) FROM game_record WHERE userId=:userId AND gameType=:gameType AND result='win'")
    suspend fun getWinCount(userId: Int, gameType: String): Int

    @Query("SELECT COUNT(*) FROM game_record WHERE userId=:userId AND gameType=:gameType")
    suspend fun getTotalGames(userId: Int, gameType: String): Int
}
