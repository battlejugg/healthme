package com.example.healthme

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "taste_record",
    indices = [
        Index(value = ["userId"]),
        Index(value = ["date"]),
        Index(value = ["tasteType"]),
        Index(value = ["userId", "date"])
    ]
)
data class TasteRecord(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val userId: Int,
    val date: String,
    val tasteType: String,
    val tasteLevel: String
)
