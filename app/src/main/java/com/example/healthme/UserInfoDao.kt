package com.example.healthme

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update

@Dao
interface UserInfoDao {
    @Insert
    suspend fun initInfo(info: UserInfo)

    @Update
    suspend fun updateInfo(info: UserInfo)

    @Query("SELECT * FROM user_info WHERE userId=:uid LIMIT 1")
    suspend fun getUserInfo(uid: Int): UserInfo?

    @Query("SELECT * FROM user_info WHERE userId IN (:userIds)")
    suspend fun getUserInfosByIds(userIds: List<Int>): List<UserInfo>
}
