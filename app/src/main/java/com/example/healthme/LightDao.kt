package com.example.healthme

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface LightDao {
    @Insert
    suspend fun addLight(record: LightRecord)

    @Query("SELECT * FROM light_record WHERE userId=:uid ORDER BY date DESC")
    suspend fun getLightList(uid: Int): List<LightRecord>
}
