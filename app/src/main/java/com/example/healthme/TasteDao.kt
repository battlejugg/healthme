package com.example.healthme

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface TasteDao {
    @Insert
    suspend fun addTasteRecord(record: TasteRecord)

    @Query("SELECT * FROM taste_record WHERE userId=:uid ORDER BY date DESC LIMIT :limit")
    suspend fun getTasteList(uid: Int, limit: Int = 365): List<TasteRecord>

    @Query("SELECT * FROM taste_record WHERE userId=:uid AND tasteType=:type ORDER BY date DESC LIMIT :limit")
    suspend fun getTasteByType(uid: Int, type: String, limit: Int = 365): List<TasteRecord>
}
