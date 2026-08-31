package com.example.healthme.chess

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.Date
import java.util.UUID

/**
 * 游戏结果枚举
 */
enum class GameResult {
    WIN, LOSE, DRAW, ONGOING
}

/**
 * 棋谱移动记录
 */
data class ChessMoveRecord(
    val moveNumber: Int,
    val fromX: Int,
    val fromY: Int,
    val toX: Int,
    val toY: Int,
    val pieceType: ChessPieceType,
    val pieceColor: ChessPieceColor,
    val capturedPieceType: ChessPieceType? = null,
    val isCheck: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
) {
    val fromPosition: ChessPosition get() = ChessPosition(fromX, fromY)
    val toPosition: ChessPosition get() = ChessPosition(toX, toY)
}

/**
 * 棋谱记录
 */
data class ChessGameRecord(
    val id: String = UUID.randomUUID().toString(),
    val date: Long = System.currentTimeMillis(),
    val playerColor: ChessPieceColor,
    val aiDifficulty: Int,
    val moves: List<ChessMoveRecord>,
    var result: GameResult = GameResult.ONGOING,
    val totalMoves: Int = moves.size,
    val duration: Long = 0
)

/**
 * 棋谱管理器
 * 使用 SharedPreferences + Gson 持久化到本地
 */
class ChessRecordManager {
    companion object {
        private const val PREFS_NAME = "chess_records"
        private const val KEY_RECORDS = "records"
        private const val MAX_RECORDS = 100
        private val gson = Gson()
    }

    private val recordsList: MutableList<ChessGameRecord> by lazy { load() }

    private fun prefs(): android.content.SharedPreferences? {
        return try {
            com.example.healthme.MyApp.context
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        } catch (e: Exception) {
            null
        }
    }

    private fun load(): MutableList<ChessGameRecord> {
        val json = prefs()?.getString(KEY_RECORDS, null) ?: return mutableListOf()
        return try {
            val type = object : TypeToken<MutableList<ChessGameRecord>>() {}.type
            gson.fromJson(json, type) ?: mutableListOf()
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    private fun persist() {
        prefs()?.edit()?.putString(KEY_RECORDS, gson.toJson(recordsList))?.apply()
    }

    /**
     * 保存记录
     */
    fun saveRecord(record: ChessGameRecord) {
        recordsList.add(0, record)
        // 超出上限时丢弃最旧的记录
        while (recordsList.size > MAX_RECORDS) {
            recordsList.removeAt(recordsList.size - 1)
        }
        persist()
    }

    /**
     * 更新记录
     */
    fun updateRecord(record: ChessGameRecord) {
        val index = recordsList.indexOfFirst { it.id == record.id }
        if (index >= 0) {
            recordsList[index] = record
            persist()
        }
    }

    /**
     * 删除记录
     */
    fun deleteRecord(record: ChessGameRecord) {
        if (recordsList.removeAll { it.id == record.id }) {
            persist()
        }
    }

    /**
     * 获取所有记录
     */
    fun getRecords(): List<ChessGameRecord> = recordsList.toList()

    /**
     * 获取总游戏数
     */
    val totalGames: Int get() = recordsList.size

    /**
     * 获取胜利次数
     */
    val wins: Int get() = recordsList.count { it.result == GameResult.WIN }

    /**
     * 获取失败次数
     */
    val losses: Int get() = recordsList.count { it.result == GameResult.LOSE }

    /**
     * 获取平局次数
     */
    val draws: Int get() = recordsList.count { it.result == GameResult.DRAW }

    /**
     * 获取胜率
     */
    val winRate: Double
        get() = if (totalGames > 0) wins.toDouble() / totalGames * 100 else 0.0

    /**
     * 获取平均步数
     */
    val averageMoves: Double
        get() = if (totalGames > 0) recordsList.sumOf { it.totalMoves }.toDouble() / totalGames else 0.0

    /**
     * 获取平均时长
     */
    val averageDuration: Long
        get() = if (totalGames > 0) recordsList.sumOf { it.duration } / totalGames else 0
}
