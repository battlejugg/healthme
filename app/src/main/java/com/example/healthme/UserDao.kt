package com.example.healthme

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update

@Dao
interface UserDao {
    @Insert
    suspend fun register(user: User)

    @Update
    suspend fun updateUser(user: User)

    @Query("SELECT * FROM users WHERE phone = :phone LIMIT 1")
    suspend fun findByPhone(phone: String): User?

    @Query("SELECT * FROM users WHERE username = :username LIMIT 1")
    suspend fun findByUsername(username: String): User?

    @Query("SELECT * FROM users WHERE phone = :phone AND loginPassword = :password LIMIT 1")
    suspend fun login(phone: String, password: String): User?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    suspend fun getUserById(id: Int): User?

    @Query("SELECT * FROM users")
    suspend fun getAllUsers(): List<User>?

    @Query("SELECT * FROM users WHERE phone = :phone AND securityQuestion = :question AND securityAnswer = :answer LIMIT 1")
    suspend fun verifySecurityAnswer(phone: String, question: String, answer: String): User?

    @Query("UPDATE users SET loginPassword = :newPassword WHERE phone = :phone")
    suspend fun updatePassword(phone: String, newPassword: String)

    @Query("SELECT securityQuestion FROM users WHERE phone = :phone LIMIT 1")
    suspend fun getSecurityQuestionByPhone(phone: String): String?

    @Query("UPDATE users SET securityQuestion = :question, securityAnswer = :answer, email = :email WHERE phone = :phone")
    suspend fun updateSecurityInfo(phone: String, question: String, answer: String, email: String)

    @Query("SELECT * FROM users WHERE id IN (:ids)")
    suspend fun getUsersByIds(ids: List<Int>): List<User>

    @Query("SELECT phone, securityQuestion, securityAnswer FROM users WHERE phone = :phone LIMIT 1")
    suspend fun getUserSecurityInfo(phone: String): UserSecurityInfo?

    @Query("UPDATE users SET isRestricted = :isRestricted WHERE id = :userId")
    suspend fun updateUserRestriction(userId: Int, isRestricted: Boolean)

    @Query("SELECT isRestricted FROM users WHERE id = :userId LIMIT 1")
    suspend fun isUserRestricted(userId: Int): Boolean?

    @Query("UPDATE users SET isPaidUser = :isPaid WHERE id = :userId")
    suspend fun updateUserPaidStatus(userId: Int, isPaid: Boolean)
}

data class UserSecurityInfo(
    val phone: String,
    val securityQuestion: String,
    val securityAnswer: String
)
