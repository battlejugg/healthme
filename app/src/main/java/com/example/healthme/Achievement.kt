package com.example.healthme

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 成就定义
 */
enum class AchievementType(val id: String, val title: String, val description: String) {
    FIRST_GAME("first_game", "初次游戏", "完成第一场游戏"),
    GUANDAN_NOVICE("guandan_novice", "蛋新手", "赢得1场掼蛋游戏"),
    GUANDAN_EXPERT("guandan_expert", "掼蛋高手", "赢得5场掼蛋游戏"),
    GUANDAN_MASTER("guandan_master", "掼蛋大师", "赢得10场掼蛋游戏"),
    GAME24_NOVICE("game24_novice", "24分新手", "赢得1场24分游戏"),
    GAME24_EXPERT("game24_expert", "24分高手", "赢得5场24分游戏"),
    GAME24_MASTER("game24_master", "24分大师", "赢得10场24分游戏"),
    GAME_ENTHUSIAST("game_enthusiast", "游戏达人", "总共进行20场游戏"),
    SPEED_MASTER("speed_master", "速度大师", "在30秒内完成24分游戏"),
    PERFECT_SCORE("perfect_score", "完美得分", "24分游戏连续答对5题"),
    MULTIPLAYER_WIN("multiplayer_win", "联机首胜", "赢得第一场联机游戏"),
    TEN_GAMES("ten_games", "十场纪念", "累计进行10场游戏");

    companion object {
        fun fromId(id: String): AchievementType? = entries.find { it.id == id }
    }
}

/**
 * 用户成就记录
 */
@Entity(tableName = "user_achievement")
data class UserAchievement(
    @PrimaryKey val id: String = "", // userId_achievementType
    val userId: Int,
    val achievementType: String,
    val unlockedAt: Long = System.currentTimeMillis()
)
