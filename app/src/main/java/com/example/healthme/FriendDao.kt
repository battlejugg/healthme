package com.example.healthme

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface FriendDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFriend(friend: Friend)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFriend(friend: Friend)

    @Delete
    suspend fun removeFriend(friend: Friend)

    @Query("SELECT * FROM friends WHERE userId = :userId")
    suspend fun getFriends(userId: Int): List<Friend>

    @Query("SELECT * FROM friends WHERE userId = :userId OR friendId = :userId")
    fun getFriendsFlow(userId: Int): kotlinx.coroutines.flow.Flow<List<Friend>>

    @Query("SELECT * FROM friends WHERE (userId = :userId OR friendId = :userId) AND friendId = :friendId")
    suspend fun getFriendRelation(userId: Int, friendId: Int): Friend?

    @Query("SELECT COUNT(*) FROM friends WHERE userId = :userId")
    suspend fun getFriendCount(userId: Int): Int

    @Query("SELECT EXISTS(SELECT 1 FROM friends WHERE userId = :userId AND friendId = :friendId)")
    suspend fun isFriend(userId: Int, friendId: Int): Boolean

    @Query("DELETE FROM friends WHERE id = :id")
    suspend fun deleteFriend(id: Int)
}
