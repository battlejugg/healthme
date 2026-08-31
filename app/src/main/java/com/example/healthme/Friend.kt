package com.example.healthme

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "friends",
    indices = [
        Index(value = ["userId", "friendId"], unique = true),
        Index(value = ["friendId"])
    ],
    foreignKeys = [
        ForeignKey(
            entity = User::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = User::class,
            parentColumns = ["id"],
            childColumns = ["friendId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class Friend(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val userId: Int,
    val friendId: Int,
    val matchedTags: String = "",
    val nickname: String = "",
    val avatarUrl: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis()
)
