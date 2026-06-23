package com.example.healthme.game24

/**
 * 24分游戏卡片模型
 */
data class Card24(
    val value: Int,
    val display: String
)

/**
 * 24分游戏状态
 */
data class Game24State(
    val cards: List<Card24> = emptyList(),
    val currentExpression: String = "",
    val result: Int? = null,
    val isCorrect: Boolean? = null,
    val score: Int = 0,
    val round: Int = 1,
    val totalRounds: Int = 10,
    val timeRemaining: Int = 30,
    val isGameOver: Boolean = false
)

/**
 * 24分游戏引擎
 */
object Game24Engine {
    
    /**
     * 生成一组4张牌（1-13）
     */
    fun generateCards(): List<Card24> {
        val cards = mutableListOf<Card24>()
        repeat(4) {
            val value = (1..13).random()
            val display = when (value) {
                1 -> "A"
                11 -> "J"
                12 -> "Q"
                13 -> "K"
                else -> value.toString()
            }
            cards.add(Card24(value, display))
        }
        return cards
    }
    
    /**
     * 检查表达式是否等于24
     */
    fun evaluateExpression(expression: String): Int? {
        return try {
            val sanitized = expression.replace("×", "*").replace("÷", "/")
            val result = eval(sanitized)
            if (result != null && result.isFinite()) result.toInt() else null
        } catch (e: Exception) {
            null
        }
    }
    
    /**
     * 简单表达式求值
     */
    private fun eval(expression: String): Double? {
        return try {
            object : Any() {
                var pos = 0
                fun eval(): Double? {
                    var result = parseExpr()
                    while (pos < expression.length) {
                        val op = expression[pos]
                        if (op == '+' || op == '-') {
                            pos++
                            val right = parseExpr() ?: return null
                            result = if (op == '+') result + right else result - right
                        } else break
                    }
                    return result
                }
                
                private fun parseExpr(): Double {
                    var result = parseTerm()
                    while (pos < expression.length) {
                        val op = expression[pos]
                        if (op == '*' || op == '/') {
                            pos++
                            val right = parseTerm()
                            result = if (op == '*') result * right else result / right
                        } else break
                    }
                    return result
                }
                
                private fun parseTerm(): Double {
                    return if (pos < expression.length && expression[pos] == '(') {
                        pos++
                        val result = eval() ?: 0.0
                        if (pos < expression.length && expression[pos] == ')') pos++
                        result
                    } else {
                        parseNumber()
                    }
                }
                
                private fun parseNumber(): Double {
                    val start = pos
                    while (pos < expression.length && expression[pos].isDigit()) pos++
                    return if (start < pos) expression.substring(start, pos).toDouble() else 0.0
                }
            }.eval()
        } catch (e: Exception) {
            null
        }
    }
    
    /**
     * 检查是否有解
     */
    fun hasSolution(cards: List<Int>): Boolean {
        if (cards.size != 4) return false
        return solve24(cards.map { it.toDouble() }.toMutableList(), 24.0)
    }
    
    private fun solve24(nums: MutableList<Double>, target: Double = 24.0): Boolean {
        if (nums.size == 1) {
            return kotlin.math.abs(nums[0] - target) < 0.0001
        }
        
        for (i in nums.indices) {
            for (j in nums.indices) {
                if (i == j) continue
                val remaining = mutableListOf<Double>()
                for (k in nums.indices) {
                    if (k != i && k != j) remaining.add(nums[k])
                }
                
                val a = nums[i]
                val b = nums[j]
                
                // Try all operations
                val ops = listOf(a + b, a - b, a * b, if (b != 0.0) a / b else Double.NaN)
                for (result in ops) {
                    if (result.isNaN()) continue
                    remaining.add(result)
                    if (solve24(remaining, target)) return true
                    remaining.removeAt(remaining.size - 1)
                }
            }
        }
        return false
    }
    
    /**
     * 生成有解的牌组
     */
    fun generateSolvableCards(): List<Card24> {
        var cards: List<Card24>
        var attempts = 0
        do {
            cards = generateCards()
            attempts++
        } while (!hasSolution(cards.map { it.value }) && attempts < 100)
        return cards
    }
}
