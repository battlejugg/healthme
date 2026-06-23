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
    val matchedTags: String, // 逗号分隔的匹配标签
    val timestamp: Long = System.currentTimeMillis()
)
