package com.example.healthme

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 寿命计算因子模型表
 * 存储18项后天因素的计算逻辑和公式关键字
 */
@Entity(tableName = "lifespan_factor_models")
data class LifespanFactorModel(
    @PrimaryKey val factorKey: String,      // 因子标识（如 smoking, drinking）
    val factorName: String,                  // 因子名称（如 吸烟、喝酒）
    val description: String,                 // 描述
    val formulaKeyword: String,              // 公式关键字（付费用户可见）
    val weight: Int,                         // 权重/分数
    val sortOrder: Int,                      // 排序顺序
    val options: String                      // 选项JSON（如：[{"score":0,"label":"不吸烟"},{"score":-3,"label":"少量"}]）
)
