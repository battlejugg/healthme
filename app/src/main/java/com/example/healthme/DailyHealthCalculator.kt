package com.example.healthme

/**
 * 每日健康生活方式评分计算器
 * 
 * 评分规则：
 * 加分项（每日最高可得 51 分）：
 * - 喝水：每杯 +1 分（最高 +8 分，约 2000ml）
 * - 蔬菜：每份 +2 分（最高 +6 分，约 300-500g）
 * - 水果：每份 +2 分（最高 +4 分，约 200-350g）
 * - 运动：每 30 分钟 +2 分（最高 +10 分）
 * - 早睡：23点前入睡 +3 分
 * - 睡眠充足：7-9小时 +3 分
 * - 早餐：吃早餐 +2 分
 * - 晒太阳：每 15 分钟 +1 分（最高 +4 分）
 * - 阅读学习：每 30 分钟 +1 分（最高 +4 分）
 * - 刷牙：每次 +1 分（最高 +2 分，早晚各一次）
 * - 洗牙：当天洗牙 +5 分（建议每半年一次）
 * 
 * 扣分项（每日最高扣 -30 分）：
 * - 抽烟：每支 -2 分（最高 -10 分）
 * - 饮酒：每杯 -3 分（最高 -9 分）
 * - 含糖食品：每次 -2 分（最高 -6 分）
 * - 油炸食品：每份 -3 分（最高 -9 分）
 * - 屏幕时间：每小时 -1 分（最高 -5 分）
 * - 夜宵：吃夜宵 -3 分
 * - 久坐：每小时 -2 分（最高 -6 分）
 */
object DailyHealthCalculator {

    // 加分项权重配置
    data class BonusWeight(
        val name: String,
        val unit: String,
        val scorePerUnit: Int,
        val maxScore: Int,
        val description: String
    )

    // 扣分项权重配置
    data class PenaltyWeight(
        val name: String,
        val unit: String,
        val scorePerUnit: Int,
        val maxScore: Int,
        val description: String
    )

    val bonusWeights = listOf(
        BonusWeight("喝水", "杯", 1, 8, "每杯250ml，建议每日8杯"),
        BonusWeight("蔬菜", "份", 2, 6, "每份约100-150g"),
        BonusWeight("水果", "份", 2, 4, "每份约100-150g"),
        BonusWeight("运动", "30分钟", 2, 10, "中等强度运动"),
        BonusWeight("早睡", "次", 3, 3, "23点前入睡"),
        BonusWeight("睡眠", "次", 3, 3, "7-9小时充足睡眠"),
        BonusWeight("早餐", "次", 2, 2, "按时吃早餐"),
        BonusWeight("晒太阳", "15分钟", 1, 4, "促进维生素D合成"),
        BonusWeight("阅读", "30分钟", 1, 4, "学习或阅读"),
        BonusWeight("刷牙", "次", 1, 2, "早晚各刷一次牙"),
        BonusWeight("洗牙", "次", 5, 5, "定期洗牙（建议每半年一次）")
    )

    val penaltyWeights = listOf(
        PenaltyWeight("抽烟", "支", -2, -10, "每支烟减2分"),
        PenaltyWeight("饮酒", "杯", -3, -9, "每杯酒减3分"),
        PenaltyWeight("含糖食品", "次", -2, -6, "每次减2分"),
        PenaltyWeight("油炸食品", "份", -3, -9, "每份减3分"),
        PenaltyWeight("屏幕时间", "小时", -1, -5, "非工作屏幕时间"),
        PenaltyWeight("夜宵", "次", -3, -3, "睡前2小时进食"),
        PenaltyWeight("久坐", "小时", -2, -6, "连续久坐不动")
    )

    /**
     * 计算喝水得分
     */
    fun calculateWaterScore(glasses: Int): Int {
        return minOf(glasses * 1, 8)
    }

    /**
     * 计算蔬菜得分
     */
    fun calculateVegetableScore(servings: Int): Int {
        return minOf(servings * 2, 6)
    }

    /**
     * 计算水果得分
     */
    fun calculateFruitScore(servings: Int): Int {
        return minOf(servings * 2, 4)
    }

    /**
     * 计算运动得分
     */
    fun calculateExerciseScore(minutes: Int): Int {
        return minOf((minutes / 30) * 2, 10)
    }

    /**
     * 计算早睡得分
     */
    fun calculateEarlySleepScore(sleepBeforeMidnight: Boolean): Int {
        return if (sleepBeforeMidnight) 3 else 0
    }

    /**
     * 计算睡眠时长得分
     */
    fun calculateSleepScore(hours: Float): Int {
        return if (hours in 7f..9f) 3 else 0
    }

    /**
     * 计算早餐得分
     */
    fun calculateBreakfastScore(eaten: Boolean): Int {
        return if (eaten) 2 else 0
    }

    /**
     * 计算晒太阳得分
     */
    fun calculateSunScore(minutes: Int): Int {
        return minOf((minutes / 15) * 1, 4)
    }

    /**
     * 计算阅读得分
     */
    fun calculateReadingScore(minutes: Int): Int {
        return minOf((minutes / 30) * 1, 4)
    }

    /**
     * 计算刷牙得分
     */
    fun calculateBrushingScore(count: Int): Int {
        return minOf(count * 1, 2)
    }

    /**
     * 计算洗牙得分
     */
    fun calculateCleaningScore(done: Boolean): Int {
        return if (done) 5 else 0
    }

    /**
     * 计算抽烟扣分
     */
    fun calculateCigaretteScore(count: Int): Int {
        return maxOf(count * -2, -10)
    }

    /**
     * 计算饮酒扣分
     */
    fun calculateAlcoholScore(drinks: Int): Int {
        return maxOf(drinks * -3, -9)
    }

    /**
     * 计算含糖食品扣分
     */
    fun calculateSugarScore(count: Int): Int {
        return maxOf(count * -2, -6)
    }

    /**
     * 计算油炸食品扣分
     */
    fun calculateFriedScore(servings: Int): Int {
        return maxOf(servings * -3, -9)
    }

    /**
     * 计算屏幕时间扣分
     */
    fun calculateScreenScore(hours: Float): Int {
        return maxOf(hours.toInt() * -1, -5)
    }

    /**
     * 计算夜宵扣分
     */
    fun calculateLateNightScore(hasSnack: Boolean): Int {
        return if (hasSnack) -3 else 0
    }

    /**
     * 计算久坐扣分
     */
    fun calculateSedentaryScore(hours: Int): Int {
        return maxOf(hours * -2, -6)
    }

    /**
     * 计算总分
     */
    fun calculateTotalScore(record: DailyHealthRecord): DailyHealthRecord {
        val waterScore = calculateWaterScore(record.waterGlasses)
        val vegetableScore = calculateVegetableScore(record.vegetableServings)
        val fruitScore = calculateFruitScore(record.fruitServings)
        val exerciseScore = calculateExerciseScore(record.exerciseMinutes)
        val earlySleepScore = calculateEarlySleepScore(record.sleepBeforeMidnight)
        val sleepScore = calculateSleepScore(record.sleepHours)
        val breakfastScore = calculateBreakfastScore(record.breakfastEaten)
        val sunScore = calculateSunScore(record.sunExposureMinutes)
        val readingScore = calculateReadingScore(record.readingMinutes)
        val brushingScore = calculateBrushingScore(record.teethBrushings)
        val cleaningScore = calculateCleaningScore(record.dentalCleaning)

        val cigaretteScore = calculateCigaretteScore(record.cigarettesSmoked)
        val alcoholScore = calculateAlcoholScore(record.alcoholDrinks)
        val sugarScore = calculateSugarScore(record.sugarIntake)
        val friedScore = calculateFriedScore(record.friedFoodServings)
        val screenScore = calculateScreenScore(record.screenTimeHours)
        val lateNightScore = calculateLateNightScore(record.lateNightSnack)
        val sedentaryScore = calculateSedentaryScore(record.sedentaryHours)

        val bonusScore = waterScore + vegetableScore + fruitScore + exerciseScore +
                earlySleepScore + sleepScore + breakfastScore + sunScore + readingScore +
                brushingScore + cleaningScore

        val penaltyScore = cigaretteScore + alcoholScore + sugarScore + friedScore +
                screenScore + lateNightScore + sedentaryScore

        val totalScore = bonusScore + penaltyScore

        return record.copy(
            bonusScore = bonusScore,
            penaltyScore = penaltyScore,
            totalScore = totalScore
        )
    }

    /**
     * 获取详细评分说明
     */
    fun getScoreDetails(record: DailyHealthRecord): List<ScoreDetail> {
        return listOf(
            ScoreDetail("喝水", calculateWaterScore(record.waterGlasses), "${record.waterGlasses}杯"),
            ScoreDetail("蔬菜", calculateVegetableScore(record.vegetableServings), "${record.vegetableServings}份"),
            ScoreDetail("水果", calculateFruitScore(record.fruitServings), "${record.fruitServings}份"),
            ScoreDetail("运动", calculateExerciseScore(record.exerciseMinutes), "${record.exerciseMinutes}分钟"),
            ScoreDetail("早睡", calculateEarlySleepScore(record.sleepBeforeMidnight), if (record.sleepBeforeMidnight) "23点前" else "23点后"),
            ScoreDetail("睡眠", calculateSleepScore(record.sleepHours), "${record.sleepHours}小时"),
            ScoreDetail("早餐", calculateBreakfastScore(record.breakfastEaten), if (record.breakfastEaten) "已吃" else "未吃"),
            ScoreDetail("晒太阳", calculateSunScore(record.sunExposureMinutes), "${record.sunExposureMinutes}分钟"),
            ScoreDetail("阅读", calculateReadingScore(record.readingMinutes), "${record.readingMinutes}分钟"),
            ScoreDetail("刷牙", calculateBrushingScore(record.teethBrushings), "${record.teethBrushings}次"),
            ScoreDetail("洗牙", calculateCleaningScore(record.dentalCleaning), if (record.dentalCleaning) "已洗" else "未洗"),
            ScoreDetail("抽烟", calculateCigaretteScore(record.cigarettesSmoked), "${record.cigarettesSmoked}支"),
            ScoreDetail("饮酒", calculateAlcoholScore(record.alcoholDrinks), "${record.alcoholDrinks}杯"),
            ScoreDetail("含糖食品", calculateSugarScore(record.sugarIntake), "${record.sugarIntake}次"),
            ScoreDetail("油炸食品", calculateFriedScore(record.friedFoodServings), "${record.friedFoodServings}份"),
            ScoreDetail("屏幕时间", calculateScreenScore(record.screenTimeHours), "${record.screenTimeHours}小时"),
            ScoreDetail("夜宵", calculateLateNightScore(record.lateNightSnack), if (record.lateNightSnack) "已吃" else "未吃"),
            ScoreDetail("久坐", calculateSedentaryScore(record.sedentaryHours), "${record.sedentaryHours}小时")
        )
    }

    data class ScoreDetail(
        val name: String,
        val score: Int,
        val detail: String
    )
}
