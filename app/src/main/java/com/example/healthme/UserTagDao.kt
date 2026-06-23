package com.example.healthme

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface UserTagDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTag(userTag: UserTag)

    @Query("DELETE FROM user_tags WHERE userId = :userId")
    suspend fun deleteAllTags(userId: Int)

    @Query("SELECT * FROM user_tags WHERE userId = :userId")
    suspend fun getUserTags(userId: Int): List<UserTag>

    @Query("SELECT tag FROM user_tags WHERE userId = :userId")
    suspend fun getTagNames(userId: Int): List<String>
}

@Dao
interface FriendDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFriend(friend: Friend)

    @Query("SELECT * FROM friends WHERE userId = :userId OR friendId = :userId")
    suspend fun getFriends(userId: Int): List<Friend>

    @Query("SELECT * FROM friends WHERE (userId = :userId OR friendId = :userId) AND friendId = :friendId")
    suspend fun getFriendRelation(userId: Int, friendId: Int): Friend?

    @Query("DELETE FROM friends WHERE id = :id")
    suspend fun deleteFriend(id: Int)
}
