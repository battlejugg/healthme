package com.example.healthme

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

@Dao
interface LifespanDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFactors(factors: LifespanFactors)

    @Update
    suspend fun updateFactors(factors: LifespanFactors)

    @Query("SELECT * FROM lifespan_factors WHERE userId=:uid LIMIT 1")
    suspend fun getFactors(uid: Int): LifespanFactors?

    @Query("SELECT * FROM lifespan_factors WHERE userId IN (:userIds)")
    suspend fun getFactorsByUserIds(userIds: List<Int>): List<LifespanFactors>

    @Query("DELETE FROM lifespan_factors WHERE userId=:uid")
    suspend fun deleteFactors(uid: Int)

    // 数据模型管理
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFactorModel(model: LifespanFactorModel)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFactorModels(models: List<LifespanFactorModel>)

    @Query("SELECT * FROM lifespan_factor_models ORDER BY sortOrder ASC")
    suspend fun getAllFactorModels(): List<LifespanFactorModel>?

    @Query("SELECT * FROM lifespan_factor_models WHERE factorKey = :key LIMIT 1")
    suspend fun getFactorModel(key: String): LifespanFactorModel?

    @Query("DELETE FROM lifespan_factor_models WHERE factorKey = :key")
    suspend fun deleteFactorModel(key: String)

    @Query("SELECT COUNT(*) FROM lifespan_factor_models")
    suspend fun getFactorModelCount(): Int
}
