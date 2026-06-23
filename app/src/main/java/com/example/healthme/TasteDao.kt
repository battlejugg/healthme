package com.example.healthme

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface TasteDao {
    @Insert
    suspend fun addTasteRecord(record: TasteRecord)

    @Query("SELECT * FROM taste_record WHERE userId=:uid ORDER BY date DESC")
    suspend fun getTasteList(uid: Int): List<TasteRecord>

    @Query("SELECT * FROM taste_record WHERE userId=:uid AND tasteType=:type ORDER BY date DESC")
    suspend fun getTasteByType(uid: Int, type: String): List<TasteRecord>
}
