package com.example.healthme

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "user_tags",
    indices = [Index(value = ["userId", "tag"], unique = true)],
    foreignKeys = [
        ForeignKey(
            entity = User::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class UserTag(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val userId: Int,
    val tag: String
)


