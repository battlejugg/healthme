package com.example.healthme

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 寿命计算 - 后天影响因素数据实体
 * 基于图片中的16项后天标准对比模型
 */
@Entity(tableName = "lifespan_factors")
data class LifespanFactors(
    @PrimaryKey val userId: Int,

    // 先天因素
    val fatherLifespan: Int? = null,    // 父亲寿命（已故）或当前年龄（在世）
    val motherLifespan: Int? = null,    // 母亲寿命（已故）或当前年龄（在世）
    val fatherAlive: Boolean = true, // 父亲是否在世
    val motherAlive: Boolean = true, // 母亲是否在世

    // 后天因素（18项）
    val smoking: Int = 0,           // 1. 吸烟：小到大减3到7岁
    val drinking: Int = 0,          // 2. 喝酒：小到大减3到7岁
    val sugar: Int = 0,             // 3. 糖：减1到3岁
    val hotFood: Int = 0,           // 4. 烫：减1到2岁
    val preservedFried: Int = 0,    // 5. 腌制、油炸：减1到3岁
    val exercise: Int = 0,          // 6. 运动量：适量加2，少多减1岁
    val dayNightExercise: Int = 0,  // 7. 白天或黑夜：白天运动加2，晚上减1岁
    val economicCondition: Int = 0, // 8. 经济条件：条件好加1到3岁
    val psychologicalStress: Int = 0, // 9. 心理压力：减1到3岁
    val sedentary: Int = 0,         // 10. 久坐：打牌等根据程度减1到3岁
    val lateNightSnack: Int = 0,    // 11. 夜宵：减1到3岁
    val sleep: Int = 0,             // 12. 睡眠：加2到减3岁
    val tea: Int = 0,               // 13. 喝茶：加1到3岁
    val newClothesCarHouse: Int = 0, // 14. 新衣服车房：减1到3岁
    val regularMeals: Int = 0,      // 15. 准时吃饭：晚饭早吃，加1到2岁
    val talking: Int = 0,           // 16. 说话：从少到多，减1到2岁
    val anger: Int = 0,             // 17. 激动生气：容易激动减1，生气减2
    val sunExposure: Int = 0,       // 18. 晒太阳：加1到2岁

    // 计算结果
    val innateLifespan: Int = 0,    // 先天寿命 = (父亲+母亲)/2
    val totalScore: Int = 0,        // 后天总分
    val predictedLifespan: Int = 0  // 预计寿命 = 先天 + 后天总分
)
