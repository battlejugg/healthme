package com.example.healthme

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface SuperAdminDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSuperAdmin(superAdmin: SuperAdmin)

    @Query("SELECT * FROM super_admins WHERE phone = :phone LIMIT 1")
    suspend fun getSuperAdminByPhone(phone: String): SuperAdmin?

    @Query("SELECT * FROM super_admins LIMIT 1")
    suspend fun getFirstSuperAdmin(): SuperAdmin?

    @Query("UPDATE super_admins SET isVerified = :verified WHERE phone = :phone")
    suspend fun updateVerificationStatus(phone: String, verified: Boolean)

    @Query("DELETE FROM super_admins WHERE phone = :phone")
    suspend fun deleteSuperAdmin(phone: String)
}
