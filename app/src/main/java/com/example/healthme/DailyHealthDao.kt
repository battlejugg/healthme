package com.example.healthme

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

@Dao
interface DailyHealthDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecord(record: DailyHealthRecord): Long

    @Update
    suspend fun updateRecord(record: DailyHealthRecord)

    @Query("SELECT * FROM daily_health_records WHERE userId = :userId AND date = :date LIMIT 1")
    suspend fun getRecord(userId: Int, date: String): DailyHealthRecord?

    @Query("SELECT * FROM daily_health_records WHERE userId = :userId ORDER BY date DESC LIMIT 7")
    suspend fun getRecentRecords(userId: Int): List<DailyHealthRecord>

    @Query("SELECT * FROM daily_health_records WHERE userId = :userId AND date BETWEEN :startDate AND :endDate ORDER BY date DESC LIMIT :limit")
    suspend fun getRecordsByDateRange(userId: Int, startDate: String, endDate: String, limit: Int = 366): List<DailyHealthRecord>

    @Query("SELECT AVG(totalScore) FROM daily_health_records WHERE userId = :userId AND date BETWEEN :startDate AND :endDate")
    suspend fun getAverageScore(userId: Int, startDate: String, endDate: String): Float?

    @Query("SELECT SUM(totalScore) FROM daily_health_records WHERE userId = :userId AND date BETWEEN :startDate AND :endDate")
    suspend fun getTotalScore(userId: Int, startDate: String, endDate: String): Int?

    @Query("SELECT COUNT(*) FROM daily_health_records WHERE userId = :userId")
    suspend fun getRecordCount(userId: Int): Int

    @Query("DELETE FROM daily_health_records WHERE userId = :userId AND date = :date")
    suspend fun deleteRecord(userId: Int, date: String)
}
