package com.example.healthme

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "taste_record")
data class TasteRecord(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val userId: Int,
    val date: String,
    val tasteType: String,
    val tasteLevel: String
)
