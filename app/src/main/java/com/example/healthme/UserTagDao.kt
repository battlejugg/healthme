package com.example.healthme

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface UserTagDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTag(userTag: UserTag)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTags(userTags: List<UserTag>)

    @Query("DELETE FROM user_tags WHERE userId = :userId")
    suspend fun deleteAllTags(userId: Int)

    @Query("SELECT * FROM user_tags WHERE userId = :userId")
    suspend fun getUserTags(userId: Int): List<UserTag>

    @Query("SELECT tag FROM user_tags WHERE userId = :userId")
    suspend fun getTagNames(userId: Int): List<String>

    @Query("SELECT * FROM user_tags WHERE userId IN (:userIds)")
    suspend fun getUserTagsByUserIds(userIds: List<Int>): List<UserTag>
}


