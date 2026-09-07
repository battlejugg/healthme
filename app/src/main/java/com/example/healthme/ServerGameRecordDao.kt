package com.example.healthme

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ServerGameRecordDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecord(record: ServerGameRecord)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecords(records: List<ServerGameRecord>)

    @Query("SELECT * FROM server_game_records WHERE userId = :userId ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecords(userId: Int, limit: Int = 50): List<ServerGameRecord>

    @Query("SELECT * FROM server_game_records WHERE userId = :userId AND gameType = :gameType ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecordsByGameType(userId: Int, gameType: String, limit: Int = 100): List<ServerGameRecord>

    @Query("SELECT COUNT(*) FROM server_game_records WHERE userId = :userId AND result = 'win'")
    suspend fun getWinCount(userId: Int): Int

    @Query("SELECT COUNT(*) FROM server_game_records WHERE userId = :userId")
    suspend fun getTotalCount(userId: Int): Int

    @Query("SELECT MAX(serverRecordId) FROM server_game_records WHERE userId = :userId")
    suspend fun getMaxServerRecordId(userId: Int): Int?

    @Query("DELETE FROM server_game_records WHERE userId = :userId")
    suspend fun clearUserRecords(userId: Int)
}
