package com.example.healthme

/**
 * 寿命计算引擎
 * 基于图片中的"影响寿命量化后天标准对比"模型
 *
 * 计算公式：
 * - 先天寿命 = (父亲寿命 + 母亲寿命) / 2
 * - 预计寿命 = 先天寿命 + 后天各项分数总和
 */
object LifespanCalculator {

    // ==================== 枚举定义 ====================

    enum class SmokingLevel(val score: Int, val label: String) {
        NONE(0, "不吸烟"),
        LIGHT(-3, "少量"),
        MEDIUM(-5, "中等"),
        HEAVY(-7, "大量")
    }

    enum class DrinkingLevel(val score: Int, val label: String) {
        NONE(0, "不喝酒"),
        LIGHT(-3, "少量"),
        MEDIUM(-5, "中等"),
        HEAVY(-7, "大量")
    }

    enum class SugarLevel(val score: Int, val label: String) {
        NONE(0, "不吃"),
        LIGHT(-1, "少量"),
        MEDIUM(-2, "中等"),
        HEAVY(-3, "大量")
    }

    enum class HotFoodLevel(val score: Int, val label: String) {
        NONE(0, "不吃烫食"),
        OCCASIONAL(-1, "偶尔"),
        FREQUENT(-2, "经常")
    }

    enum class PreservedFriedLevel(val score: Int, val label: String) {
        NONE(0, "不吃"),
        LIGHT(-1, "少量"),
        MEDIUM(-2, "中等"),
        HEAVY(-3, "大量")
    }

    enum class ExerciseLevel(val score: Int, val label: String) {
        NONE(-1, "不运动"),
        MODERATE(2, "适量"),
        EXCESSIVE(-1, "过多")
    }

    enum class DayNightExercise(val score: Int, val label: String) {
        NONE(0, "不运动"),
        DAY(2, "白天运动"),
        NIGHT(-1, "晚上运动")
    }

    enum class EconomicCondition(val score: Int, val label: String) {
        POOR(0, "差"),
        FAIR(1, "一般"),
        GOOD(2, "好"),
        EXCELLENT(3, "很好")
    }

    enum class PsychologicalStress(val score: Int, val label: String) {
        NONE(0, "无压力"),
        LIGHT(-1, "小"),
        MEDIUM(-2, "中"),
        HEAVY(-3, "大")
    }

    enum class SedentaryLevel(val score: Int, val label: String) {
        NONE(0, "不久坐"),
        OCCASIONAL(-1, "偶尔"),
        FREQUENT(-2, "经常"),
        SEVERE(-3, "严重")
    }

    enum class LateNightSnack(val score: Int, val label: String) {
        NONE(0, "不吃"),
        OCCASIONAL(-1, "偶尔"),
        FREQUENT(-2, "经常"),
        DAILY(-3, "每天")
    }

    enum class SleepQuality(val score: Int, val label: String) {
        EXCELLENT(2, "充足"),
        GOOD(0, "一般"),
        POOR(-1, "不足"),
        SEVERE(-3, "严重不足")
    }

    enum class TeaLevel(val score: Int, val label: String) {
        NONE(0, "不喝"),
        OCCASIONAL(1, "偶尔"),
        FREQUENT(2, "经常"),
        DAILY(3, "每天")
    }

    enum class NewClothesCarHouse(val score: Int, val label: String) {
        NONE(0, "无"),
        SOME(-1, "有"),
        MANY(-2, "多"),
        EXCESSIVE(-3, "很多")
    }

    enum class RegularMeals(val score: Int, val label: String) {
        IRREGULAR(0, "不准时"),
        REGULAR(1, "准时"),
        VERY_REGULAR(2, "很准时")
    }

    enum class TalkingLevel(val score: Int, val label: String) {
        LITTLE(0, "少"),
        MEDIUM(-1, "中"),
        MUCH(-2, "多")
    }

    enum class AngerLevel(val score: Int, val label: String) {
        CALM(0, "平静"),
        EASILY_EXCITED(-1, "容易激动"),
        OFTEN_ANGRY(-2, "经常生气")
    }

    enum class SunExposure(val score: Int, val label: String) {
        NONE(0, "不晒"),
        OCCASIONAL(1, "偶尔"),
        FREQUENT(2, "经常")
    }

    // ==================== 计算逻辑 ====================

    /**
     * 计算先天寿命
     * 公式：(父亲寿命 + 母亲寿命) / 2
     */
    fun calculateInnateLifespan(fatherLifespan: Int?, motherLifespan: Int?): Int? {
        if (fatherLifespan == null || motherLifespan == null) return null
        return (fatherLifespan + motherLifespan) / 2
    }

    /**
     * 计算后天总分
     */
    fun calculateTotalScore(factors: LifespanFactors): Int {
        return factors.smoking +
                factors.drinking +
                factors.sugar +
                factors.hotFood +
                factors.preservedFried +
                factors.exercise +
                factors.dayNightExercise +
                factors.economicCondition +
                factors.psychologicalStress +
                factors.sedentary +
                factors.lateNightSnack +
                factors.sleep +
                factors.tea +
                factors.newClothesCarHouse +
                factors.regularMeals +
                factors.talking +
                factors.anger +
                factors.sunExposure
    }

    /**
     * 计算预计寿命
     * 公式：先天寿命 + 后天总分
     */
    fun calculatePredictedLifespan(innateLifespan: Int, totalScore: Int): Int {
        return innateLifespan + totalScore
    }

    /**
     * 完整计算流程
     */
    fun calculate(factors: LifespanFactors): LifespanFactors {
        val innate = calculateInnateLifespan(factors.fatherLifespan, factors.motherLifespan)
        val totalScore = calculateTotalScore(factors)
        val predicted = if (innate != null) calculatePredictedLifespan(innate, totalScore) else 0

        return factors.copy(
            innateLifespan = innate ?: 0,
            totalScore = totalScore,
            predictedLifespan = predicted
        )
    }

    /**
     * 获取各项分数明细
     */
    fun getScoreDetails(factors: LifespanFactors): List<ScoreDetail> {
        return listOf(
            ScoreDetail("吸烟", factors.smoking, getLabel(SmokingLevel.values().find { it.score == factors.smoking })),
            ScoreDetail("喝酒", factors.drinking, getLabel(DrinkingLevel.values().find { it.score == factors.drinking })),
            ScoreDetail("糖", factors.sugar, getLabel(SugarLevel.values().find { it.score == factors.sugar })),
            ScoreDetail("烫", factors.hotFood, getLabel(HotFoodLevel.values().find { it.score == factors.hotFood })),
            ScoreDetail("腌制、油炸", factors.preservedFried, getLabel(PreservedFriedLevel.values().find { it.score == factors.preservedFried })),
            ScoreDetail("运动量", factors.exercise, getLabel(ExerciseLevel.values().find { it.score == factors.exercise })),
            ScoreDetail("白天或黑夜", factors.dayNightExercise, getLabel(DayNightExercise.values().find { it.score == factors.dayNightExercise })),
            ScoreDetail("经济条件", factors.economicCondition, getLabel(EconomicCondition.values().find { it.score == factors.economicCondition })),
            ScoreDetail("心理压力", factors.psychologicalStress, getLabel(PsychologicalStress.values().find { it.score == factors.psychologicalStress })),
            ScoreDetail("久坐", factors.sedentary, getLabel(SedentaryLevel.values().find { it.score == factors.sedentary })),
            ScoreDetail("夜宵", factors.lateNightSnack, getLabel(LateNightSnack.values().find { it.score == factors.lateNightSnack })),
            ScoreDetail("睡眠", factors.sleep, getLabel(SleepQuality.values().find { it.score == factors.sleep })),
            ScoreDetail("喝茶", factors.tea, getLabel(TeaLevel.values().find { it.score == factors.tea })),
            ScoreDetail("新衣服车房", factors.newClothesCarHouse, getLabel(NewClothesCarHouse.values().find { it.score == factors.newClothesCarHouse })),
            ScoreDetail("准时吃饭", factors.regularMeals, getLabel(RegularMeals.values().find { it.score == factors.regularMeals })),
            ScoreDetail("说话", factors.talking, getLabel(TalkingLevel.values().find { it.score == factors.talking })),
            ScoreDetail("激动生气", factors.anger, getLabel(AngerLevel.values().find { it.score == factors.anger })),
            ScoreDetail("晒太阳", factors.sunExposure, getLabel(SunExposure.values().find { it.score == factors.sunExposure }))
        )
    }

    private fun getLabel(enumValue: Enum<*>?): String {
        return when (enumValue) {
            is SmokingLevel -> enumValue.label
            is DrinkingLevel -> enumValue.label
            is SugarLevel -> enumValue.label
            is HotFoodLevel -> enumValue.label
            is PreservedFriedLevel -> enumValue.label
            is ExerciseLevel -> enumValue.label
            is DayNightExercise -> enumValue.label
            is EconomicCondition -> enumValue.label
            is PsychologicalStress -> enumValue.label
            is SedentaryLevel -> enumValue.label
            is LateNightSnack -> enumValue.label
            is SleepQuality -> enumValue.label
            is TeaLevel -> enumValue.label
            is NewClothesCarHouse -> enumValue.label
            is RegularMeals -> enumValue.label
            is TalkingLevel -> enumValue.label
            is AngerLevel -> enumValue.label
            is SunExposure -> enumValue.label
            else -> "-"
        }
    }

    data class ScoreDetail(
        val name: String,
        val score: Int,
        val label: String
    )

    // ==================== UI 辅助方法 ====================

    fun getFactorItems(): List<FactorItem> {
        return listOf(
            FactorItem("smoking", "吸烟", "小到大减3到7岁", listOf(
                FactorOption(0, "不吸烟"),
                FactorOption(-3, "少量"),
                FactorOption(-5, "中等"),
                FactorOption(-7, "大量")
            )),
            FactorItem("drinking", "喝酒", "小到大减3到7岁", listOf(
                FactorOption(0, "不喝酒"),
                FactorOption(-3, "少量"),
                FactorOption(-5, "中等"),
                FactorOption(-7, "大量")
            )),
            FactorItem("sugar", "糖", "减1到3岁", listOf(
                FactorOption(0, "不吃"),
                FactorOption(-1, "少量"),
                FactorOption(-2, "中等"),
                FactorOption(-3, "大量")
            )),
            FactorItem("hotFood", "烫", "减1到2岁", listOf(
                FactorOption(0, "不吃烫食"),
                FactorOption(-1, "偶尔"),
                FactorOption(-2, "经常")
            )),
            FactorItem("preservedFried", "腌制、油炸", "减1到3岁", listOf(
                FactorOption(0, "不吃"),
                FactorOption(-1, "少量"),
                FactorOption(-2, "中等"),
                FactorOption(-3, "大量")
            )),
            FactorItem("exercise", "运动量", "适量加2，少多减1岁", listOf(
                FactorOption(-1, "不运动"),
                FactorOption(2, "适量"),
                FactorOption(-1, "过多")
            )),
            FactorItem("dayNightExercise", "白天或黑夜", "白天运动加2，晚上减1岁", listOf(
                FactorOption(0, "不运动"),
                FactorOption(2, "白天"),
                FactorOption(-1, "晚上")
            )),
            FactorItem("economicCondition", "经济条件", "条件好加1到3岁", listOf(
                FactorOption(0, "差"),
                FactorOption(1, "一般"),
                FactorOption(2, "好"),
                FactorOption(3, "很好")
            )),
            FactorItem("psychologicalStress", "心理压力", "减1到3岁", listOf(
                FactorOption(0, "无压力"),
                FactorOption(-1, "小"),
                FactorOption(-2, "中"),
                FactorOption(-3, "大")
            )),
            FactorItem("sedentary", "久坐", "打牌等根据程度减1到3岁", listOf(
                FactorOption(0, "不久坐"),
                FactorOption(-1, "偶尔"),
                FactorOption(-2, "经常"),
                FactorOption(-3, "严重")
            )),
            FactorItem("lateNightSnack", "夜宵", "减1到3岁", listOf(
                FactorOption(0, "不吃"),
                FactorOption(-1, "偶尔"),
                FactorOption(-2, "经常"),
                FactorOption(-3, "每天")
            )),
            FactorItem("sleep", "睡眠", "加2到减3岁", listOf(
                FactorOption(2, "充足"),
                FactorOption(0, "一般"),
                FactorOption(-1, "不足"),
                FactorOption(-3, "严重不足")
            )),
            FactorItem("tea", "喝茶", "加1到3岁", listOf(
                FactorOption(0, "不喝"),
                FactorOption(1, "偶尔"),
                FactorOption(2, "经常"),
                FactorOption(3, "每天")
            )),
            FactorItem("newClothesCarHouse", "新衣服车房", "减1到3岁", listOf(
                FactorOption(0, "无"),
                FactorOption(-1, "有"),
                FactorOption(-2, "多"),
                FactorOption(-3, "很多")
            )),
            FactorItem("regularMeals", "准时吃饭", "晚饭早吃，加1到2岁", listOf(
                FactorOption(0, "不准时"),
                FactorOption(1, "准时"),
                FactorOption(2, "很准时")
            )),
            FactorItem("talking", "说话", "从少到多，减1到2岁", listOf(
                FactorOption(0, "少"),
                FactorOption(-1, "中"),
                FactorOption(-2, "多")
            )),
            FactorItem("anger", "激动生气", "容易激动减1，生气减2", listOf(
                FactorOption(0, "平静"),
                FactorOption(-1, "容易激动"),
                FactorOption(-2, "经常生气")
            )),
            FactorItem("sunExposure", "晒太阳", "加1到2岁", listOf(
                FactorOption(0, "不晒"),
                FactorOption(1, "偶尔"),
                FactorOption(2, "经常")
            ))
        )
    }

    fun getFactorValue(factors: LifespanFactors, key: String): Int {
        return when (key) {
            "smoking" -> factors.smoking
            "drinking" -> factors.drinking
            "sugar" -> factors.sugar
            "hotFood" -> factors.hotFood
            "preservedFried" -> factors.preservedFried
            "exercise" -> factors.exercise
            "dayNightExercise" -> factors.dayNightExercise
            "economicCondition" -> factors.economicCondition
            "psychologicalStress" -> factors.psychologicalStress
            "sedentary" -> factors.sedentary
            "lateNightSnack" -> factors.lateNightSnack
            "sleep" -> factors.sleep
            "tea" -> factors.tea
            "newClothesCarHouse" -> factors.newClothesCarHouse
            "regularMeals" -> factors.regularMeals
            "talking" -> factors.talking
            "anger" -> factors.anger
            "sunExposure" -> factors.sunExposure
            else -> 0
        }
    }

    fun updateFactorValue(factors: LifespanFactors, key: String, value: Int): LifespanFactors {
        return when (key) {
            "smoking" -> factors.copy(smoking = value)
            "drinking" -> factors.copy(drinking = value)
            "sugar" -> factors.copy(sugar = value)
            "hotFood" -> factors.copy(hotFood = value)
            "preservedFried" -> factors.copy(preservedFried = value)
            "exercise" -> factors.copy(exercise = value)
            "dayNightExercise" -> factors.copy(dayNightExercise = value)
            "economicCondition" -> factors.copy(economicCondition = value)
            "psychologicalStress" -> factors.copy(psychologicalStress = value)
            "sedentary" -> factors.copy(sedentary = value)
            "lateNightSnack" -> factors.copy(lateNightSnack = value)
            "sleep" -> factors.copy(sleep = value)
            "tea" -> factors.copy(tea = value)
            "newClothesCarHouse" -> factors.copy(newClothesCarHouse = value)
            "regularMeals" -> factors.copy(regularMeals = value)
            "talking" -> factors.copy(talking = value)
            "anger" -> factors.copy(anger = value)
            "sunExposure" -> factors.copy(sunExposure = value)
            else -> factors
        }
    }
}
