package com.example.healthme

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update

@Dao
interface StepDao {
    @Insert
    suspend fun insertStep(stepData: StepData)

    @Update
    suspend fun updateStep(stepData: StepData)

    @Query("SELECT * FROM step_data WHERE userId = :userId AND date = :date LIMIT 1")
    suspend fun getTodaySteps(userId: Int, date: String): StepData?

    @Query("SELECT * FROM step_data WHERE userId=:uid ORDER BY date DESC LIMIT :limit")
    suspend fun getRecentByUser(uid: Int, limit: Int = 365): List<StepData>
}
