package com.minesweeper.offline.data

import android.content.Context
import android.content.SharedPreferences
import com.minesweeper.offline.engine.MinesweeperEngine
import com.minesweeper.offline.model.AutoBackupInfo
import com.minesweeper.offline.model.BackupSnapshot
import com.minesweeper.offline.model.BoardState
import com.minesweeper.offline.model.BoardTheme
import com.minesweeper.offline.model.Difficulty
import com.minesweeper.offline.model.DifficultyStats
import com.minesweeper.offline.model.EndgameSlot
import com.minesweeper.offline.model.EndgameSource
import com.minesweeper.offline.model.GameSettings
import com.minesweeper.offline.model.GameStatus
import com.minesweeper.offline.model.MatchRecord
import com.minesweeper.offline.model.RestoreMode

class LocalStorage(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun loadSettings(): GameSettings {
        val themeName = prefs.getString(KEY_THEME, BoardTheme.CLASSIC_SLATE.name)
        val theme = runCatching {
            BoardTheme.valueOf(themeName ?: BoardTheme.CLASSIC_SLATE.name)
        }.getOrDefault(BoardTheme.CLASSIC_SLATE)

        return GameSettings(
            theme = theme,
            chordingEnabled = prefs.getBoolean(KEY_CHORDING, true),
            questionMarkEnabled = prefs.getBoolean(KEY_QUESTION_MARK, false),
            soundEnabled = prefs.getBoolean(KEY_SOUND, true),
            vibrationEnabled = prefs.getBoolean(KEY_VIBRATION, true)
        )
    }

    fun saveSettings(settings: GameSettings) {
        prefs.edit()
            .putString(KEY_THEME, settings.theme.name)
            .putBoolean(KEY_CHORDING, settings.chordingEnabled)
            .putBoolean(KEY_QUESTION_MARK, settings.questionMarkEnabled)
            .putBoolean(KEY_SOUND, settings.soundEnabled)
            .putBoolean(KEY_VIBRATION, settings.vibrationEnabled)
            .apply()
    }

    fun loadCustomConfig(): Triple<Int, Int, Int> {
        val rows = prefs.getInt(KEY_CUSTOM_ROWS, 12).coerceIn(6, 30)
        val cols = prefs.getInt(KEY_CUSTOM_COLS, 12).coerceIn(6, 24)
        val maxMines = (rows * cols - 9).coerceAtLeast(1).coerceAtMost(250)
        val mines = prefs.getInt(KEY_CUSTOM_MINES, 20).coerceIn(1, maxMines)
        return Triple(rows, cols, mines)
    }

    fun saveCustomConfig(rows: Int, cols: Int, mines: Int) {
        prefs.edit()
            .putInt(KEY_CUSTOM_ROWS, rows)
            .putInt(KEY_CUSTOM_COLS, cols)
            .putInt(KEY_CUSTOM_MINES, mines)
            .apply()
    }

    fun loadAllStats(): Map<Difficulty, DifficultyStats> {
        return ALL_STAT_DIFFICULTIES.associateWith { loadStatsFor(it) }
    }

    private fun loadStatsFor(difficulty: Difficulty): DifficultyStats {
        val prefix = "stats_${difficulty.name}_"
        val bestRaw = prefs.getInt(prefix + "best_time", -1)
        return DifficultyStats(
            played = prefs.getInt(prefix + "played", 0),
            won = prefs.getInt(prefix + "won", 0),
            currentStreak = prefs.getInt(prefix + "cur_streak", 0),
            bestStreak = prefs.getInt(prefix + "best_streak", 0),
            bestTimeSeconds = if (bestRaw >= 0) bestRaw else null
        )
    }

    fun loadMatchHistory(): List<MatchRecord> {
        return BackupCodec.decodeMatchHistoryJson(prefs.getString(KEY_MATCH_HISTORY, null))
    }

    fun saveMatchHistory(records: List<MatchRecord>) {
        prefs.edit()
            .putString(KEY_MATCH_HISTORY, BackupCodec.encodeMatchHistoryJson(records))
            .apply()
    }

    /**
     * Records a completed game result and appends a MatchRecord to local history.
     * Best time is only updated on 0-hint victories for standard difficulties.
     * Returns true if a new best time record was achieved.
     */
    fun recordGameResult(
        board: BoardState,
        won: Boolean,
        timestampMs: Long = System.currentTimeMillis()
    ): Boolean {
        val difficulty = board.config.difficulty
        val current = loadStatsFor(difficulty)
        val newPlayed = current.played + 1
        val newWon = if (won) current.won + 1 else current.won
        val newStreak = if (won) current.currentStreak + 1 else 0
        val newBestStreak = maxOf(current.bestStreak, newStreak)

        var isNewRecord = false
        var newBestTime = current.bestTimeSeconds
        if (difficulty in TRACKED_DIFFICULTIES && won && board.hintsUsed == 0 && board.continuesUsed == 0) {
            val clampedTime = board.elapsedSeconds.coerceAtLeast(1)
            if (newBestTime == null || clampedTime < newBestTime) {
                newBestTime = clampedTime
                isNewRecord = true
            }
        }

        val record = MatchRecord(
            id = "${timestampMs}_${difficulty.name}_${board.config.rows}x${board.config.cols}_${board.elapsedSeconds}_${board.revealedCount}",
            timestampMs = timestampMs,
            difficulty = difficulty,
            rows = board.config.rows,
            cols = board.config.cols,
            mineCount = board.config.mineCount,
            won = won,
            elapsedSeconds = board.elapsedSeconds.coerceAtLeast(0),
            hintsUsed = board.hintsUsed.coerceAtLeast(0),
            revealedSafeCells = board.revealedCount,
            totalSafeCells = board.safeCellCount,
            continuesUsed = board.continuesUsed.coerceAtLeast(0)
        )
        val updatedHistory = (listOf(record) + loadMatchHistory())
            .distinctBy { it.id }
            .sortedByDescending { it.timestampMs }
            .take(BackupCodec.MAX_HISTORY_SIZE)

        val prefix = "stats_${difficulty.name}_"
        prefs.edit()
            .putInt(prefix + "played", newPlayed)
            .putInt(prefix + "won", newWon)
            .putInt(prefix + "cur_streak", newStreak)
            .putInt(prefix + "best_streak", newBestStreak)
            .putInt(prefix + "best_time", newBestTime ?: -1)
            .putString(KEY_MATCH_HISTORY, BackupCodec.encodeMatchHistoryJson(updatedHistory))
            .apply()

        return isNewRecord
    }

    fun resetStats() {
        val editor = prefs.edit()
        for (diff in ALL_STAT_DIFFICULTIES) {
            val prefix = "stats_${diff.name}_"
            editor.remove(prefix + "played")
                .remove(prefix + "won")
                .remove(prefix + "cur_streak")
                .remove(prefix + "best_streak")
                .remove(prefix + "best_time")
        }
        editor.remove(KEY_MATCH_HISTORY)
        editor.apply()
    }

    fun saveActiveGame(board: BoardState) {
        if (board.status == GameStatus.PLAYING && board.minesPlaced) {
            prefs.edit().putString(KEY_SAVED_GAME, MinesweeperEngine.serialize(board)).apply()
        } else {
            clearActiveGame()
        }
    }

    fun loadActiveGame(): BoardState? {
        val raw = prefs.getString(KEY_SAVED_GAME, null) ?: return null
        val board = MinesweeperEngine.deserialize(raw) ?: return null
        return if (board.status == GameStatus.PLAYING && board.minesPlaced) board else null
    }

    fun clearActiveGame() {
        prefs.edit().remove(KEY_SAVED_GAME).apply()
    }

    // -------------------------------------------------------------------------
    // Multi-slot Saved Endgames
    // -------------------------------------------------------------------------

    fun loadSavedEndgames(): List<EndgameSlot> {
        return BackupCodec.decodeEndgameSlotsJson(prefs.getString(KEY_SAVED_ENDGAMES, null))
    }

    fun saveEndgameSlot(slot: EndgameSlot): List<EndgameSlot> {
        val updated = (listOf(slot) + loadSavedEndgames().filterNot { it.id == slot.id })
            .sortedByDescending { it.savedAtMs }
            .take(BackupCodec.MAX_ENDGAME_SLOTS)
        prefs.edit()
            .putString(KEY_SAVED_ENDGAMES, BackupCodec.encodeEndgameSlotsJson(updated))
            .apply()
        return updated
    }

    fun deleteEndgameSlot(slotId: String): List<EndgameSlot> {
        val updated = loadSavedEndgames().filterNot { it.id == slotId }
        val editor = prefs.edit()
            .putString(KEY_SAVED_ENDGAMES, BackupCodec.encodeEndgameSlotsJson(updated))
        if (loadActiveSlotId() == slotId) {
            editor.remove(KEY_ACTIVE_SLOT_ID)
        }
        editor.apply()
        return updated
    }

    fun clearAllEndgames() {
        prefs.edit()
            .remove(KEY_SAVED_ENDGAMES)
            .remove(KEY_ACTIVE_SLOT_ID)
            .apply()
    }

    fun saveActiveSlotId(slotId: String?) {
        val editor = prefs.edit()
        if (slotId.isNullOrBlank()) {
            editor.remove(KEY_ACTIVE_SLOT_ID)
        } else {
            editor.putString(KEY_ACTIVE_SLOT_ID, slotId)
        }
        editor.apply()
    }

    fun loadActiveSlotId(): String? {
        return prefs.getString(KEY_ACTIVE_SLOT_ID, null)?.takeIf { it.isNotBlank() }
    }

    fun createEndgameSlot(
        board: BoardState,
        source: EndgameSource,
        existingId: String? = null,
        customTitle: String? = null,
        savedAtMs: Long = System.currentTimeMillis()
    ): EndgameSlot? {
        if (board.status != GameStatus.PLAYING || !board.minesPlaced || board.revealedCount <= 0) {
            return null
        }
        val id = existingId?.takeIf { it.isNotBlank() }
            ?: "${source.name}_${savedAtMs}_${(System.nanoTime() and 0xFFFFL).toString(16)}"
        val title = customTitle?.takeIf { it.isNotBlank() }
            ?: "${board.config.difficulty.label} · ${board.config.cols}×${board.config.rows}"
        return EndgameSlot(
            id = id,
            title = title,
            source = source,
            savedAtMs = savedAtMs,
            difficulty = board.config.difficulty,
            rows = board.config.rows,
            cols = board.config.cols,
            mineCount = board.config.mineCount,
            elapsedSeconds = board.elapsedSeconds.coerceAtLeast(0),
            hintsUsed = board.hintsUsed.coerceAtLeast(0),
            continuesUsed = board.continuesUsed.coerceAtLeast(0),
            revealedSafeCells = board.revealedCount,
            totalSafeCells = board.safeCellCount,
            remainingMines = board.remainingMines,
            boardRaw = MinesweeperEngine.serialize(board)
        )
    }

    // -------------------------------------------------------------------------
    // Auto-backup metadata & full snapshot import/export
    // -------------------------------------------------------------------------

    fun loadAutoBackupInfo(): AutoBackupInfo {
        val lastRaw = prefs.getLong(KEY_LAST_BACKUP_AT, -1L)
        return AutoBackupInfo(
            boundUri = prefs.getString(KEY_AUTO_BACKUP_URI, null),
            displayName = prefs.getString(KEY_AUTO_BACKUP_NAME, null),
            enabled = prefs.getBoolean(KEY_AUTO_BACKUP_ENABLED, false),
            lastBackupAtMs = if (lastRaw > 0L) lastRaw else null,
            lastSyncError = prefs.getString(KEY_AUTO_BACKUP_ERROR, null)
        )
    }

    fun saveAutoBackupBinding(uri: String?, displayName: String?, enabled: Boolean) {
        val editor = prefs.edit()
        if (uri.isNullOrBlank()) {
            editor.remove(KEY_AUTO_BACKUP_URI)
                .remove(KEY_AUTO_BACKUP_NAME)
                .putBoolean(KEY_AUTO_BACKUP_ENABLED, false)
                .remove(KEY_AUTO_BACKUP_ERROR)
        } else {
            editor.putString(KEY_AUTO_BACKUP_URI, uri)
                .putString(KEY_AUTO_BACKUP_NAME, displayName)
                .putBoolean(KEY_AUTO_BACKUP_ENABLED, enabled)
                .remove(KEY_AUTO_BACKUP_ERROR)
        }
        editor.apply()
    }

    fun recordLastBackupSuccess(timestampMs: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putLong(KEY_LAST_BACKUP_AT, timestampMs)
            .remove(KEY_AUTO_BACKUP_ERROR)
            .apply()
    }

    fun recordAutoSyncError(error: String?) {
        val editor = prefs.edit()
        if (error.isNullOrBlank()) {
            editor.remove(KEY_AUTO_BACKUP_ERROR)
        } else {
            editor.putString(KEY_AUTO_BACKUP_ERROR, error)
        }
        editor.apply()
    }

    fun buildBackupSnapshot(
        activeBoard: BoardState?,
        exportedAtMs: Long = System.currentTimeMillis()
    ): BackupSnapshot {
        val (cRows, cCols, cMines) = loadCustomConfig()
        val activeGameRaw = when {
            activeBoard != null && activeBoard.status == GameStatus.PLAYING && activeBoard.minesPlaced ->
                MinesweeperEngine.serialize(activeBoard)
            else -> prefs.getString(KEY_SAVED_GAME, null)?.takeIf { raw ->
                val board = MinesweeperEngine.deserialize(raw)
                board != null && board.status == GameStatus.PLAYING && board.minesPlaced
            }
        }
        return BackupSnapshot(
            schemaVersion = BackupCodec.CURRENT_SCHEMA_VERSION,
            exportedAtMs = exportedAtMs,
            stats = loadAllStats(),
            matchHistory = loadMatchHistory(),
            settings = loadSettings(),
            customRows = cRows,
            customCols = cCols,
            customMines = cMines,
            activeGameRaw = activeGameRaw,
            savedEndgames = loadSavedEndgames()
        )
    }

    fun applyBackupSnapshot(
        incoming: BackupSnapshot,
        mode: RestoreMode,
        currentBoard: BoardState?
    ): BackupSnapshot {
        val effective = when (mode) {
            RestoreMode.MERGE -> BackupCodec.mergeSnapshots(buildBackupSnapshot(currentBoard), incoming)
            RestoreMode.REPLACE -> incoming
        }

        val editor = prefs.edit()
        for (diff in ALL_STAT_DIFFICULTIES) {
            val s = effective.stats[diff] ?: DifficultyStats()
            val prefix = "stats_${diff.name}_"
            editor.putInt(prefix + "played", s.played)
                .putInt(prefix + "won", s.won)
                .putInt(prefix + "cur_streak", s.currentStreak)
                .putInt(prefix + "best_streak", s.bestStreak)
                .putInt(prefix + "best_time", s.bestTimeSeconds ?: -1)
        }
        editor.putString(KEY_MATCH_HISTORY, BackupCodec.encodeMatchHistoryJson(effective.matchHistory))
            .putString(KEY_SAVED_ENDGAMES, BackupCodec.encodeEndgameSlotsJson(effective.savedEndgames))
            .putString(KEY_THEME, effective.settings.theme.name)
            .putBoolean(KEY_CHORDING, effective.settings.chordingEnabled)
            .putBoolean(KEY_QUESTION_MARK, effective.settings.questionMarkEnabled)
            .putBoolean(KEY_SOUND, effective.settings.soundEnabled)
            .putBoolean(KEY_VIBRATION, effective.settings.vibrationEnabled)
            .putInt(KEY_CUSTOM_ROWS, effective.customRows)
            .putInt(KEY_CUSTOM_COLS, effective.customCols)
            .putInt(KEY_CUSTOM_MINES, effective.customMines)

        val validActiveGame = effective.activeGameRaw?.takeIf { raw ->
            val board = MinesweeperEngine.deserialize(raw)
            board != null && board.status == GameStatus.PLAYING && board.minesPlaced
        }
        if (validActiveGame != null) {
            editor.putString(KEY_SAVED_GAME, validActiveGame)
        } else {
            editor.remove(KEY_SAVED_GAME)
        }
        editor.apply()

        return effective.copy(activeGameRaw = validActiveGame)
    }

    companion object {
        private const val PREFS_NAME = "minesweeper_offline_prefs"
        private const val KEY_THEME = "theme"
        private const val KEY_CHORDING = "chording_enabled"
        private const val KEY_QUESTION_MARK = "question_mark_enabled"
        private const val KEY_SOUND = "sound_enabled"
        private const val KEY_VIBRATION = "vibration_enabled"
        private const val KEY_CUSTOM_ROWS = "custom_rows"
        private const val KEY_CUSTOM_COLS = "custom_cols"
        private const val KEY_CUSTOM_MINES = "custom_mines"
        private const val KEY_SAVED_GAME = "saved_active_game"
        private const val KEY_SAVED_ENDGAMES = "saved_endgames_json"
        private const val KEY_ACTIVE_SLOT_ID = "active_endgame_slot_id"
        private const val KEY_MATCH_HISTORY = "match_history_json"
        private const val KEY_AUTO_BACKUP_URI = "auto_backup_uri"
        private const val KEY_AUTO_BACKUP_NAME = "auto_backup_name"
        private const val KEY_AUTO_BACKUP_ENABLED = "auto_backup_enabled"
        private const val KEY_LAST_BACKUP_AT = "last_backup_at_ms"
        private const val KEY_AUTO_BACKUP_ERROR = "auto_backup_error"

        val TRACKED_DIFFICULTIES = listOf(
            Difficulty.BEGINNER,
            Difficulty.INTERMEDIATE,
            Difficulty.EXPERT
        )

        val ALL_STAT_DIFFICULTIES = Difficulty.entries
    }
}
