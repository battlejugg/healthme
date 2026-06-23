package com.example.healthme

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface SleepDao {
    @Insert
    suspend fun addSleep(sleep: SleepRecord)

    @Query("SELECT * FROM sleep_record WHERE userId=:uid ORDER BY date DESC")
    suspend fun getSleepList(uid: Int): List<SleepRecord>
}
