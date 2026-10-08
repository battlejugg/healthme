package com.example.healthme

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 每日健康生活方式记录
 * 记录用户每天的各项健康行为，计算当日总分
 */
@Entity(tableName = "daily_health_records")
data class DailyHealthRecord(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val userId: Int,
    val date: String,           // yyyy-MM-dd

    // 加分项
    val waterGlasses: Int = 0,       // 喝水杯数（每杯250ml）
    val vegetableServings: Int = 0,  // 蔬菜份数
    val fruitServings: Int = 0,      // 水果份数
    val exerciseMinutes: Int = 0,    // 运动时长（分钟）
    val sleepBeforeMidnight: Boolean = false, // 是否在23点前入睡
    val sleepHours: Float = 0f,      // 睡眠时长（小时）
    val breakfastEaten: Boolean = false,      // 是否吃早餐
    val sunExposureMinutes: Int = 0, // 晒太阳时长（分钟）
    val readingMinutes: Int = 0,     // 阅读/学习时长（分钟）
    val teethBrushings: Int = 0,     // 刷牙次数（早晚各一次）
    val dentalCleaning: Boolean = false, // 当天是否洗牙

    // 扣分项
    val cigarettesSmoked: Int = 0,   // 抽烟支数
    val alcoholDrinks: Int = 0,      // 饮酒杯数
    val sugarIntake: Int = 0,        // 含糖食品次数
    val friedFoodServings: Int = 0,  // 油炸食品份数
    val screenTimeHours: Float = 0f, // 电子屏幕时长（小时，非工作）
    val lateNightSnack: Boolean = false,    // 是否吃夜宵
    val sedentaryHours: Int = 0,     // 连续久坐时长（小时）

    // 计算结果
    val totalScore: Int = 0,         // 当日总分
    val bonusScore: Int = 0,         // 加分小计
    val penaltyScore: Int = 0        // 扣分小计
)
