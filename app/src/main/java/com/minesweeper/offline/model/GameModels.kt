package com.minesweeper.offline.model

enum class Difficulty(
    val label: String,
    val rows: Int,
    val cols: Int,
    val mines: Int,
    val subtitle: String
) {
    BEGINNER("初级", 9, 9, 10, "9×9 · 10雷"),
    INTERMEDIATE("中级", 16, 16, 40, "16×16 · 40雷"),
    EXPERT("高级", 30, 16, 99, "16×30 · 99雷"),
    CUSTOM("自定义", 12, 12, 20, "自由定制")
}

data class BoardConfig(
    val difficulty: Difficulty,
    val rows: Int = difficulty.rows,
    val cols: Int = difficulty.cols,
    val mineCount: Int = difficulty.mines
) {
    val totalCells: Int get() = rows * cols

    val displaySummary: String
        get() = "${cols}×${rows} · ${mineCount}雷"

    companion object {
        fun fromDifficulty(difficulty: Difficulty): BoardConfig = BoardConfig(
            difficulty = difficulty,
            rows = difficulty.rows,
            cols = difficulty.cols,
            mineCount = difficulty.mines
        )
    }
}

enum class CellState {
    HIDDEN,
    REVEALED,
    FLAGGED,
    QUESTION
}

data class Cell(
    val row: Int,
    val col: Int,
    val isMine: Boolean = false,
    val adjacentMines: Int = 0,
    val state: CellState = CellState.HIDDEN,
    val isExploded: Boolean = false,
    val isWrongFlag: Boolean = false
)

enum class GameStatus {
    READY,
    PLAYING,
    WON,
    LOST
}

enum class InputMode {
    DIG,
    FLAG
}

enum class BoardTheme(
    val displayName: String,
    val subtitle: String
) {
    CLASSIC_SLATE("经典石板", "清朗现代 · 柔和倒角"),
    RETRO_95("复古 95", "怀旧银灰 · 经典数码管"),
    MIDNIGHT_DARK("暗夜护眼", "深邃夜蓝 · 舒适低眩光")
}

data class HintAction(
    val row: Int,
    val col: Int,
    val shouldFlag: Boolean,
    val reason: String
)

data class BoardState(
    val config: BoardConfig,
    val cells: List<Cell>,
    val status: GameStatus,
    val elapsedSeconds: Int = 0,
    val hintsUsed: Int = 0,
    val minesPlaced: Boolean = false,
    val newlyRevealedIndices: Set<Int> = emptySet()
) {
    val totalCells: Int get() = config.totalCells

    val flagCount: Int
        get() = cells.count { it.state == CellState.FLAGGED }

    val remainingMines: Int
        get() = config.mineCount - flagCount

    val revealedCount: Int
        get() = cells.count { it.state == CellState.REVEALED && !it.isMine }

    val safeCellCount: Int
        get() = (totalCells - config.mineCount).coerceAtLeast(0)

    val progressFraction: Float
        get() = if (safeCellCount == 0) 0f else (revealedCount.toFloat() / safeCellCount).coerceIn(0f, 1f)

    fun indexOf(row: Int, col: Int): Int = row * config.cols + col

    fun inBounds(row: Int, col: Int): Boolean =
        row in 0 until config.rows && col in 0 until config.cols

    fun cellAt(row: Int, col: Int): Cell? =
        if (inBounds(row, col)) cells[indexOf(row, col)] else null
}

data class DifficultyStats(
    val played: Int = 0,
    val won: Int = 0,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val bestTimeSeconds: Int? = null
) {
    val winRatePercent: Int
        get() = if (played == 0) 0 else ((won * 100f) / played).toInt()
}

data class GameSettings(
    val theme: BoardTheme = BoardTheme.CLASSIC_SLATE,
    val chordingEnabled: Boolean = true,
    val questionMarkEnabled: Boolean = false,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true
)

enum class SoundEffect {
    REVEAL,
    CASCADE,
    FLAG,
    WIN,
    EXPLODE,
    HINT
}

data class MatchRecord(
    val id: String,
    val timestampMs: Long,
    val difficulty: Difficulty,
    val rows: Int,
    val cols: Int,
    val mineCount: Int,
    val won: Boolean,
    val elapsedSeconds: Int,
    val hintsUsed: Int,
    val revealedSafeCells: Int,
    val totalSafeCells: Int
)

data class BackupSnapshot(
    val schemaVersion: Int = 1,
    val exportedAtMs: Long,
    val stats: Map<Difficulty, DifficultyStats>,
    val matchHistory: List<MatchRecord>,
    val settings: GameSettings,
    val customRows: Int,
    val customCols: Int,
    val customMines: Int,
    val activeGameRaw: String? = null
) {
    val totalPlayed: Int
        get() = stats.values.sumOf { it.played }

    val totalWon: Int
        get() = stats.values.sumOf { it.won }

    val hasActiveGame: Boolean
        get() = !activeGameRaw.isNullOrBlank()
}

enum class RestoreMode {
    MERGE,
    REPLACE
}

data class AutoBackupInfo(
    val boundUri: String? = null,
    val displayName: String? = null,
    val enabled: Boolean = false,
    val lastBackupAtMs: Long? = null,
    val lastSyncError: String? = null
)

data class BackupFeedback(
    val message: String,
    val isError: Boolean = false,
    val id: Long = System.currentTimeMillis()
)
