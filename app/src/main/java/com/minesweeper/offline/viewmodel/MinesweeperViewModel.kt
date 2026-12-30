package com.minesweeper.offline.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.minesweeper.offline.audio.SoundFeedbackManager
import com.minesweeper.offline.data.BackupCodec
import com.minesweeper.offline.data.LocalStorage
import com.minesweeper.offline.engine.MinesweeperEngine
import com.minesweeper.offline.model.AutoBackupInfo
import com.minesweeper.offline.model.BackupFeedback
import com.minesweeper.offline.model.BackupSnapshot
import com.minesweeper.offline.model.BoardConfig
import com.minesweeper.offline.model.BoardState
import com.minesweeper.offline.model.BoardTheme
import com.minesweeper.offline.model.CellState
import com.minesweeper.offline.model.Difficulty
import com.minesweeper.offline.model.DifficultyStats
import com.minesweeper.offline.model.EndgameSlot
import com.minesweeper.offline.model.EndgameSource
import com.minesweeper.offline.model.GameSettings
import com.minesweeper.offline.model.GameStatus
import com.minesweeper.offline.model.HintAction
import com.minesweeper.offline.model.InputMode
import com.minesweeper.offline.model.MatchRecord
import com.minesweeper.offline.model.RestoreMode
import com.minesweeper.offline.model.SoundEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

data class MinesweeperUiState(
    val board: BoardState,
    val inputMode: InputMode = InputMode.DIG,
    val settings: GameSettings = GameSettings(),
    val statsMap: Map<Difficulty, DifficultyStats> = emptyMap(),
    val matchHistory: List<MatchRecord> = emptyList(),
    val savedEndgames: List<EndgameSlot> = emptyList(),
    val activeEndgameSlotId: String? = null,
    val isPausedForResume: Boolean = false,
    val canContinueAfterLoss: Boolean = false,
    val autoBackupInfo: AutoBackupInfo = AutoBackupInfo(),
    val customRows: Int = 12,
    val customCols: Int = 12,
    val customMines: Int = 20,
    val activeHint: HintAction? = null,
    val hintEventId: Long = 0L,
    val resetViewEventId: Long = 0L,
    val chordHighlightCells: Set<Pair<Int, Int>> = emptySet(),
    val isNewRecord: Boolean = false,
    val showResultCard: Boolean = false,
    val isFaceSurprised: Boolean = false,
    val showDifficultySheet: Boolean = false,
    val showStatsDialog: Boolean = false,
    val showSettingsDialog: Boolean = false,
    val showRulesDialog: Boolean = false,
    val showBackupDialog: Boolean = false,
    val showEndgameDialog: Boolean = false,
    val showRestartConfirmDialog: Boolean = false,
    val pendingRestoreSnapshot: BackupSnapshot? = null,
    val backupFeedback: BackupFeedback? = null,
    val endgameFeedback: BackupFeedback? = null
) {
    val hasBlockingModal: Boolean
        get() = showDifficultySheet ||
            showStatsDialog ||
            showSettingsDialog ||
            showRulesDialog ||
            showBackupDialog ||
            showEndgameDialog ||
            showRestartConfirmDialog ||
            pendingRestoreSnapshot != null ||
            isPausedForResume
}

class MinesweeperViewModel(application: Application) : AndroidViewModel(application) {

    private val storage = LocalStorage(application)
    private val soundManager = SoundFeedbackManager(application)

    private val _uiState: MutableStateFlow<MinesweeperUiState>
    val uiState: StateFlow<MinesweeperUiState>

    private var isAppForeground = true
    private var timerJob: Job? = null
    private var hintClearJob: Job? = null
    private var chordClearJob: Job? = null
    private var preExplosionBoard: BoardState? = null
    private var lastExplodedCoord: Pair<Int, Int>? = null

    init {
        val settings = storage.loadSettings()
        val statsMap = storage.loadAllStats()
        val matchHistory = storage.loadMatchHistory()
        val savedEndgames = storage.loadSavedEndgames()
        val activeSlotId = storage.loadActiveSlotId()
        val autoBackupInfo = storage.loadAutoBackupInfo()
        val (cRows, cCols, cMines) = storage.loadCustomConfig()
        val savedBoard = storage.loadActiveGame()
        val initialBoard = savedBoard ?: MinesweeperEngine.createNewBoard(
            BoardConfig.fromDifficulty(Difficulty.BEGINNER)
        )

        _uiState = MutableStateFlow(
            MinesweeperUiState(
                board = initialBoard,
                settings = settings,
                statsMap = statsMap,
                matchHistory = matchHistory,
                savedEndgames = savedEndgames,
                activeEndgameSlotId = if (savedBoard != null) activeSlotId else null,
                isPausedForResume = savedBoard != null,
                autoBackupInfo = autoBackupInfo,
                customRows = cRows,
                customCols = cCols,
                customMines = cMines
            )
        )
        uiState = _uiState.asStateFlow()

        startTimerLoop()
    }

    private fun startTimerLoop() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                val current = _uiState.value
                if (isAppForeground &&
                    !current.hasBlockingModal &&
                    current.board.status == GameStatus.PLAYING
                ) {
                    _uiState.update { state ->
                        if (state.board.status == GameStatus.PLAYING) {
                            state.copy(
                                board = state.board.copy(
                                    elapsedSeconds = (state.board.elapsedSeconds + 1).coerceAtMost(9999)
                                )
                            )
                        } else {
                            state
                        }
                    }
                }
            }
        }
    }

    fun onCellTap(row: Int, col: Int) {
        if (_uiState.value.isPausedForResume) {
            resumePausedGame()
        }
        val current = _uiState.value
        val board = current.board
        if (board.status == GameStatus.WON || board.status == GameStatus.LOST) return

        val cell = board.cellAt(row, col) ?: return

        if (cell.state == CellState.REVEALED) {
            if (cell.adjacentMines > 0 && current.settings.chordingEnabled) {
                performChord(row, col)
            }
            return
        }

        when (current.inputMode) {
            InputMode.DIG -> performReveal(row, col)
            InputMode.FLAG -> performToggleFlag(row, col)
        }
    }

    fun onCellLongPress(row: Int, col: Int) {
        if (_uiState.value.isPausedForResume) {
            resumePausedGame()
        }
        val current = _uiState.value
        val board = current.board
        if (board.status == GameStatus.WON || board.status == GameStatus.LOST) return

        val cell = board.cellAt(row, col) ?: return

        if (cell.state == CellState.REVEALED) {
            if (cell.adjacentMines > 0 && current.settings.chordingEnabled) {
                performChord(row, col)
            }
            return
        }

        when (current.inputMode) {
            InputMode.DIG -> performToggleFlag(row, col)
            InputMode.FLAG -> performReveal(row, col)
        }
    }

    private fun performReveal(row: Int, col: Int) {
        val current = _uiState.value
        val beforeBoard = current.board
        val (nextBoard, sound) = MinesweeperEngine.revealCell(beforeBoard, row, col)
        if (nextBoard === beforeBoard && sound == null) return
        applyBoardTransition(beforeBoard, nextBoard, sound, fallbackExploded = row to col)
    }

    private fun performToggleFlag(row: Int, col: Int) {
        val current = _uiState.value
        val beforeBoard = current.board
        val (nextBoard, sound) = MinesweeperEngine.toggleFlag(
            beforeBoard,
            row,
            col,
            current.settings.questionMarkEnabled
        )
        if (nextBoard === beforeBoard && sound == null) return
        applyBoardTransition(beforeBoard, nextBoard, sound)
    }

    private fun performChord(row: Int, col: Int) {
        val current = _uiState.value
        val beforeBoard = current.board
        val (nextBoard, sound) = MinesweeperEngine.chordCell(beforeBoard, row, col)
        if (sound == null) {
            val highlight = MinesweeperEngine.getUnflaggedNeighbors(beforeBoard, row, col)
            if (highlight.isNotEmpty()) {
                triggerChordHighlight(highlight)
            }
            return
        }
        applyBoardTransition(beforeBoard, nextBoard, sound)
    }

    private fun applyBoardTransition(
        beforeBoard: BoardState,
        nextBoard: BoardState,
        sound: SoundEffect?,
        fallbackExploded: Pair<Int, Int>? = null
    ) {
        val currentState = _uiState.value
        val settings = currentState.settings
        if (sound != null) {
            soundManager.play(sound, settings.soundEnabled, settings.vibrationEnabled)
        }

        hintClearJob?.cancel()
        var newRecord = false
        var showResult = false
        var updatedStats = currentState.statsMap
        var updatedHistory = currentState.matchHistory
        var updatedEndgames = currentState.savedEndgames
        var updatedActiveSlotId = currentState.activeEndgameSlotId
        var canContinueLoss = false
        var shouldAutoSync = false

        when (nextBoard.status) {
            GameStatus.WON -> {
                preExplosionBoard = null
                lastExplodedCoord = null
                newRecord = storage.recordGameResult(board = nextBoard, won = true)
                updatedStats = storage.loadAllStats()
                updatedHistory = storage.loadMatchHistory()
                if (updatedActiveSlotId != null) {
                    updatedEndgames = storage.deleteEndgameSlot(updatedActiveSlotId)
                    updatedActiveSlotId = null
                }
                storage.saveActiveSlotId(null)
                storage.clearActiveGame()
                showResult = true
                shouldAutoSync = true
            }
            GameStatus.LOST -> {
                if (beforeBoard.status == GameStatus.PLAYING && beforeBoard.minesPlaced) {
                    preExplosionBoard = beforeBoard
                    lastExplodedCoord = nextBoard.cells.firstOrNull { it.isExploded }
                        ?.let { it.row to it.col }
                        ?: fallbackExploded
                    canContinueLoss = true
                } else {
                    preExplosionBoard = null
                    lastExplodedCoord = null
                }
                newRecord = storage.recordGameResult(board = nextBoard, won = false)
                updatedStats = storage.loadAllStats()
                updatedHistory = storage.loadMatchHistory()
                storage.clearActiveGame()
                showResult = true
                shouldAutoSync = true
            }
            GameStatus.PLAYING -> {
                storage.saveActiveGame(nextBoard)
            }
            GameStatus.READY -> Unit
        }

        _uiState.update { state ->
            state.copy(
                board = nextBoard,
                activeHint = null,
                chordHighlightCells = emptySet(),
                statsMap = updatedStats,
                matchHistory = updatedHistory,
                savedEndgames = updatedEndgames,
                activeEndgameSlotId = updatedActiveSlotId,
                canContinueAfterLoss = canContinueLoss,
                isPausedForResume = false,
                isNewRecord = newRecord,
                showResultCard = showResult,
                isFaceSurprised = false
            )
        }

        if (shouldAutoSync) {
            triggerAutoSyncIfEnabled()
        }
    }

    private fun archiveCurrentBoardIfNeeded(excludeSlotId: String? = null): List<EndgameSlot> {
        val current = _uiState.value
        val board = current.board
        val existingId = current.activeEndgameSlotId
        val shouldUpdateExisting = existingId != null && existingId != excludeSlotId

        val updatedList = when {
            board.status == GameStatus.PLAYING && board.minesPlaced && board.revealedCount > 0 -> {
                if (existingId != null && existingId == excludeSlotId) {
                    current.savedEndgames
                } else {
                    val existingSlot = if (shouldUpdateExisting) {
                        current.savedEndgames.firstOrNull { it.id == existingId }
                    } else {
                        null
                    }
                    val slot = storage.createEndgameSlot(
                        board = board,
                        source = existingSlot?.source ?: EndgameSource.AUTO_ARCHIVED,
                        existingId = if (shouldUpdateExisting) existingId else null,
                        customTitle = existingSlot?.title
                    )
                    if (slot != null) storage.saveEndgameSlot(slot) else current.savedEndgames
                }
            }
            board.status == GameStatus.LOST -> {
                val rescued = preExplosionBoard
                if (rescued != null && rescued.revealedCount >= 5) {
                    val slot = storage.createEndgameSlot(
                        board = rescued,
                        source = EndgameSource.PRE_EXPLOSION,
                        existingId = if (shouldUpdateExisting) existingId else null
                    )
                    if (slot != null) storage.saveEndgameSlot(slot) else current.savedEndgames
                } else {
                    current.savedEndgames
                }
            }
            else -> current.savedEndgames
        }

        preExplosionBoard = null
        lastExplodedCoord = null
        return updatedList
    }

    private fun triggerChordHighlight(cells: Set<Pair<Int, Int>>) {
        chordClearJob?.cancel()
        _uiState.update { it.copy(chordHighlightCells = cells) }
        chordClearJob = viewModelScope.launch {
            delay(260L)
            _uiState.update { it.copy(chordHighlightCells = emptySet()) }
        }
    }

    fun setInputMode(mode: InputMode) {
        _uiState.update { it.copy(inputMode = mode) }
    }

    fun toggleInputMode() {
        _uiState.update { state ->
            val next = if (state.inputMode == InputMode.DIG) InputMode.FLAG else InputMode.DIG
            state.copy(inputMode = next)
        }
    }

    fun setFaceSurprised(surprised: Boolean) {
        val status = _uiState.value.board.status
        val effective = surprised && (status == GameStatus.READY || status == GameStatus.PLAYING)
        if (_uiState.value.isFaceSurprised != effective) {
            _uiState.update { it.copy(isFaceSurprised = effective) }
        }
    }

    fun onSmileButtonClick() {
        val board = _uiState.value.board
        if (board.status == GameStatus.PLAYING && board.elapsedSeconds >= 15) {
            _uiState.update { it.copy(showRestartConfirmDialog = true) }
        } else {
            restartCurrentGame()
        }
    }

    fun restartCurrentGame() {
        hintClearJob?.cancel()
        chordClearJob?.cancel()
        val updatedEndgames = archiveCurrentBoardIfNeeded()
        storage.saveActiveSlotId(null)
        storage.clearActiveGame()
        val config = _uiState.value.board.config
        val freshBoard = MinesweeperEngine.createNewBoard(config)
        _uiState.update { state ->
            state.copy(
                board = freshBoard,
                savedEndgames = updatedEndgames,
                activeEndgameSlotId = null,
                isPausedForResume = false,
                canContinueAfterLoss = false,
                activeHint = null,
                chordHighlightCells = emptySet(),
                isNewRecord = false,
                showResultCard = false,
                isFaceSurprised = false,
                showRestartConfirmDialog = false,
                resetViewEventId = state.resetViewEventId + 1L
            )
        }
    }

    fun selectDifficulty(difficulty: Difficulty) {
        if (difficulty == Difficulty.CUSTOM) return
        startNewConfig(BoardConfig.fromDifficulty(difficulty))
    }

    fun startCustomGame(rows: Int, cols: Int, mines: Int) {
        val safeRows = rows.coerceIn(6, 30)
        val safeCols = cols.coerceIn(6, 24)
        val maxMines = (safeRows * safeCols - 9).coerceAtLeast(1).coerceAtMost(250)
        val safeMines = mines.coerceIn(1, maxMines)
        storage.saveCustomConfig(safeRows, safeCols, safeMines)
        _uiState.update {
            it.copy(
                customRows = safeRows,
                customCols = safeCols,
                customMines = safeMines
            )
        }
        startNewConfig(
            BoardConfig(
                difficulty = Difficulty.CUSTOM,
                rows = safeRows,
                cols = safeCols,
                mineCount = safeMines
            )
        )
    }

    private fun startNewConfig(config: BoardConfig) {
        hintClearJob?.cancel()
        chordClearJob?.cancel()
        val updatedEndgames = archiveCurrentBoardIfNeeded()
        storage.saveActiveSlotId(null)
        storage.clearActiveGame()
        val freshBoard = MinesweeperEngine.createNewBoard(config)
        _uiState.update { state ->
            state.copy(
                board = freshBoard,
                savedEndgames = updatedEndgames,
                activeEndgameSlotId = null,
                isPausedForResume = false,
                canContinueAfterLoss = false,
                activeHint = null,
                chordHighlightCells = emptySet(),
                isNewRecord = false,
                showResultCard = false,
                isFaceSurprised = false,
                showDifficultySheet = false,
                resetViewEventId = state.resetViewEventId + 1L
            )
        }
    }

    // -------------------------------------------------------------------------
    // Endgame Save, Resume, Pre-explosion Rescue & Transfer Code (MSEG1:)
    // -------------------------------------------------------------------------

    fun resumePausedGame() {
        _uiState.update { it.copy(isPausedForResume = false) }
    }

    fun continueFromExplosion() {
        val rescued = preExplosionBoard ?: return
        val exploded = lastExplodedCoord
        val resumedBoard = rescued.copy(
            continuesUsed = rescued.continuesUsed + 1,
            status = GameStatus.PLAYING,
            newlyRevealedIndices = emptySet()
        )
        preExplosionBoard = null
        lastExplodedCoord = null
        storage.saveActiveGame(resumedBoard)

        val settings = _uiState.value.settings
        soundManager.play(SoundEffect.HINT, settings.soundEnabled, settings.vibrationEnabled)

        val warnHint = exploded?.let { (r, c) ->
            HintAction(
                row = r,
                col = c,
                shouldFlag = true,
                reason = "已撤回上次踩雷，此格为地雷，可先插旗绕过"
            )
        }

        hintClearJob?.cancel()
        _uiState.update { state ->
            state.copy(
                board = resumedBoard,
                canContinueAfterLoss = false,
                showResultCard = false,
                isPausedForResume = false,
                isNewRecord = false,
                activeHint = warnHint,
                hintEventId = if (warnHint != null) state.hintEventId + 1L else state.hintEventId
            )
        }

        if (warnHint != null) {
            hintClearJob = viewModelScope.launch {
                delay(2800L)
                _uiState.update { it.copy(activeHint = null) }
            }
        }
    }

    fun saveCurrentGameAsManualEndgame() {
        val board = _uiState.value.board
        val slot = storage.createEndgameSlot(
            board = board,
            source = EndgameSource.MANUAL_SAVE,
            existingId = null
        )
        if (slot == null) {
            showEndgameFeedback("请先开局翻开至少一个格子后再保存残局", isError = true)
            return
        }
        val updated = storage.saveEndgameSlot(slot)
        _uiState.update {
            it.copy(
                savedEndgames = updated,
                endgameFeedback = BackupFeedback(
                    message = "已保存残局快照「${slot.title}」(${slot.progressPercent}%)",
                    isError = false
                )
            )
        }
    }

    fun resumeEndgameSlot(slotId: String) {
        val targetSlot = _uiState.value.savedEndgames.firstOrNull { it.id == slotId } ?: return
        val restoredBoard = MinesweeperEngine.deserialize(targetSlot.boardRaw)
        if (restoredBoard == null || restoredBoard.status != GameStatus.PLAYING || !restoredBoard.minesPlaced) {
            val cleaned = storage.deleteEndgameSlot(slotId)
            _uiState.update {
                it.copy(
                    savedEndgames = cleaned,
                    endgameFeedback = BackupFeedback("该残局数据已损坏，已自动移除", isError = true)
                )
            }
            return
        }

        hintClearJob?.cancel()
        chordClearJob?.cancel()
        val updatedEndgames = archiveCurrentBoardIfNeeded(excludeSlotId = targetSlot.id)
        storage.saveActiveSlotId(targetSlot.id)
        storage.saveActiveGame(restoredBoard)

        _uiState.update { state ->
            state.copy(
                board = restoredBoard,
                savedEndgames = updatedEndgames,
                activeEndgameSlotId = targetSlot.id,
                isPausedForResume = false,
                canContinueAfterLoss = false,
                showEndgameDialog = false,
                showDifficultySheet = false,
                showResultCard = false,
                isNewRecord = false,
                activeHint = null,
                chordHighlightCells = emptySet(),
                resetViewEventId = state.resetViewEventId + 1L
            )
        }
    }

    fun resumeLatestEndgameForDifficulty(difficulty: Difficulty) {
        val slot = _uiState.value.savedEndgames.firstOrNull { it.difficulty == difficulty } ?: return
        resumeEndgameSlot(slot.id)
    }

    fun deleteEndgameSlot(slotId: String) {
        val updated = storage.deleteEndgameSlot(slotId)
        _uiState.update { state ->
            state.copy(
                savedEndgames = updated,
                activeEndgameSlotId = if (state.activeEndgameSlotId == slotId) null else state.activeEndgameSlotId,
                endgameFeedback = BackupFeedback("已删除该残局存档", isError = false)
            )
        }
    }

    fun buildEndgameTransferCode(slot: EndgameSlot): String {
        return BackupCodec.encodeEndgameCode(slot)
    }

    fun importEndgameFromCode(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            showEndgameFeedback("请输入残局码", isError = true)
            return
        }

        val slotResult: Result<EndgameSlot> = when {
            trimmed.filterNot { it.isWhitespace() }.startsWith(BackupCodec.ENDGAME_CODE_PREFIX) -> {
                BackupCodec.decodeEndgameCode(trimmed)
            }
            trimmed.filterNot { it.isWhitespace() }.startsWith(BackupCodec.TRANSFER_CODE_PREFIX) -> {
                BackupCodec.decodeFromTransferCode(trimmed).mapCatching { snapshot ->
                    val activeRaw = snapshot.activeGameRaw
                    val activeBoard = activeRaw?.let { MinesweeperEngine.deserialize(it) }
                    if (activeBoard != null && activeBoard.status == GameStatus.PLAYING && activeBoard.minesPlaced) {
                        storage.createEndgameSlot(
                            board = activeBoard,
                            source = EndgameSource.IMPORTED,
                            customTitle = "${activeBoard.config.difficulty.label} · 备份残局"
                        ) ?: throw IllegalArgumentException("备份中的残局尚未开局")
                    } else {
                        snapshot.savedEndgames.firstOrNull()
                            ?: throw IllegalArgumentException("该全量备份口令中不包含进行中残局，请到「数据备份」中恢复战绩")
                    }
                }
            }
            else -> Result.failure(
                IllegalArgumentException("未识别的残局码，请粘贴 ${BackupCodec.ENDGAME_CODE_PREFIX}... 开头的单局残局码")
            )
        }

        slotResult.onSuccess { decoded ->
            val board = MinesweeperEngine.deserialize(decoded.boardRaw)
            if (board == null || board.status != GameStatus.PLAYING || !board.minesPlaced) {
                showEndgameFeedback("残局棋盘数据无效", isError = true)
                return@onSuccess
            }
            val importedSlot = decoded.copy(
                id = "${EndgameSource.IMPORTED.name}_${System.currentTimeMillis()}_${(System.nanoTime() and 0xFFFFL).toString(16)}",
                source = EndgameSource.IMPORTED,
                savedAtMs = System.currentTimeMillis()
            )
            val archived = archiveCurrentBoardIfNeeded()
            val updated = storage.saveEndgameSlot(importedSlot)
            storage.saveActiveSlotId(importedSlot.id)
            storage.saveActiveGame(board)

            hintClearJob?.cancel()
            chordClearJob?.cancel()
            _uiState.update { state ->
                state.copy(
                    board = board,
                    savedEndgames = if (updated.size >= archived.size) updated else storage.loadSavedEndgames(),
                    activeEndgameSlotId = importedSlot.id,
                    isPausedForResume = false,
                    canContinueAfterLoss = false,
                    showEndgameDialog = false,
                    showResultCard = false,
                    isNewRecord = false,
                    activeHint = null,
                    chordHighlightCells = emptySet(),
                    resetViewEventId = state.resetViewEventId + 1L
                )
            }
        }.onFailure { err ->
            showEndgameFeedback(err.message ?: "残局码解析失败", isError = true)
        }
    }

    fun setShowEndgameDialog(show: Boolean) {
        _uiState.update { state ->
            state.copy(
                showEndgameDialog = show,
                endgameFeedback = if (show) null else null
            )
        }
    }

    fun showEndgameFeedback(message: String, isError: Boolean = false) {
        _uiState.update { it.copy(endgameFeedback = BackupFeedback(message = message, isError = isError)) }
    }

    fun requestHint() {
        if (_uiState.value.isPausedForResume) {
            resumePausedGame()
        }
        val current = _uiState.value
        val board = current.board
        if (board.status == GameStatus.WON || board.status == GameStatus.LOST) return

        val hint = MinesweeperEngine.computeHint(board) ?: return
        val nextBoard = if (board.status == GameStatus.PLAYING) {
            val incremented = board.copy(hintsUsed = board.hintsUsed + 1)
            storage.saveActiveGame(incremented)
            incremented
        } else {
            board
        }

        soundManager.play(
            SoundEffect.HINT,
            current.settings.soundEnabled,
            current.settings.vibrationEnabled
        )

        hintClearJob?.cancel()
        _uiState.update { state ->
            state.copy(
                board = nextBoard,
                activeHint = hint,
                hintEventId = state.hintEventId + 1L
            )
        }
        hintClearJob = viewModelScope.launch {
            delay(2600L)
            _uiState.update { it.copy(activeHint = null) }
        }
    }

    fun dismissResultCard() {
        _uiState.update { it.copy(showResultCard = false) }
    }

    fun setTheme(theme: BoardTheme) {
        updateSettings { it.copy(theme = theme) }
    }

    fun setChordingEnabled(enabled: Boolean) {
        updateSettings { it.copy(chordingEnabled = enabled) }
    }

    fun setQuestionMarkEnabled(enabled: Boolean) {
        updateSettings { it.copy(questionMarkEnabled = enabled) }
    }

    fun setSoundEnabled(enabled: Boolean) {
        updateSettings { it.copy(soundEnabled = enabled) }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        updateSettings { it.copy(vibrationEnabled = enabled) }
    }

    private fun updateSettings(transform: (GameSettings) -> GameSettings) {
        _uiState.update { state ->
            val updated = transform(state.settings)
            storage.saveSettings(updated)
            state.copy(settings = updated)
        }
    }

    fun resetStats() {
        storage.resetStats()
        _uiState.update {
            it.copy(
                statsMap = storage.loadAllStats(),
                matchHistory = emptyList()
            )
        }
    }

    // -------------------------------------------------------------------------
    // Offline Backup, Transfer Code, Auto-Sync & Restore
    // -------------------------------------------------------------------------

    fun setShowDifficultySheet(show: Boolean) {
        _uiState.update { it.copy(showDifficultySheet = show) }
    }

    fun setShowStatsDialog(show: Boolean) {
        _uiState.update { it.copy(showStatsDialog = show) }
    }

    fun setShowSettingsDialog(show: Boolean) {
        _uiState.update { it.copy(showSettingsDialog = show) }
    }

    fun setShowRulesDialog(show: Boolean) {
        _uiState.update { it.copy(showRulesDialog = show) }
    }

    fun setShowBackupDialog(show: Boolean) {
        _uiState.update { state ->
            state.copy(
                showBackupDialog = show,
                backupFeedback = if (show) state.backupFeedback else null
            )
        }
    }

    fun setShowRestartConfirmDialog(show: Boolean) {
        _uiState.update { it.copy(showRestartConfirmDialog = show) }
    }

    fun showBackupFeedback(message: String, isError: Boolean = false) {
        _uiState.update { it.copy(backupFeedback = BackupFeedback(message = message, isError = isError)) }
    }

    fun clearBackupFeedback() {
        _uiState.update { it.copy(backupFeedback = null) }
    }

    fun buildTransferCode(): String {
        val snapshot = storage.buildBackupSnapshot(_uiState.value.board)
        val code = BackupCodec.encodeToTransferCode(snapshot)
        val now = System.currentTimeMillis()
        storage.recordLastBackupSuccess(now)
        _uiState.update { it.copy(autoBackupInfo = storage.loadAutoBackupInfo()) }
        return code
    }

    fun parseTransferCode(raw: String) {
        val result = BackupCodec.decodeAuto(raw)
        result.onSuccess { snapshot ->
            _uiState.update {
                it.copy(
                    pendingRestoreSnapshot = snapshot,
                    backupFeedback = null
                )
            }
        }.onFailure { err ->
            showBackupFeedback(err.message ?: "备份内容解析失败", isError = true)
        }
    }

    fun exportBackupToUri(uri: Uri, displayName: String?) {
        val currentBoard = _uiState.value.board
        viewModelScope.launch(Dispatchers.IO) {
            val snapshot = storage.buildBackupSnapshot(currentBoard)
            val json = BackupCodec.encodeToFileJson(snapshot, pretty = true)
            val resolver = getApplication<Application>().contentResolver

            val writeResult = runCatching {
                val bytes = json.toByteArray(Charsets.UTF_8)
                val out = runCatching { resolver.openOutputStream(uri, "wt") }.getOrNull()
                    ?: resolver.openOutputStream(uri)
                    ?: throw IllegalStateException("无法打开目标备份文件")
                out.use { it.write(bytes) }
            }

            if (writeResult.isFailure) {
                showBackupFeedback(
                    "导出失败：${writeResult.exceptionOrNull()?.message ?: "无法写入文件"}",
                    isError = true
                )
                return@launch
            }

            val persistableGranted = runCatching {
                resolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                true
            }.getOrDefault(false)

            val now = System.currentTimeMillis()
            val safeName = displayName?.takeIf { it.isNotBlank() } ?: "扫雷对战数据.json"
            if (persistableGranted) {
                storage.saveAutoBackupBinding(uri.toString(), safeName, enabled = true)
            }
            storage.recordLastBackupSuccess(now)

            _uiState.update { state ->
                state.copy(
                    autoBackupInfo = storage.loadAutoBackupInfo(),
                    backupFeedback = BackupFeedback(
                        message = if (persistableGranted) {
                            "已导出并绑定「$safeName」，后续对局结束将自动同步"
                        } else {
                            "已导出备份文件「$safeName」"
                        },
                        isError = false
                    )
                )
            }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            val readResult = runCatching {
                val input = resolver.openInputStream(uri)
                    ?: throw IllegalStateException("无法读取所选备份文件")
                input.use { stream ->
                    val buffer = ByteArray(4096)
                    val out = ByteArrayOutputStream()
                    var total = 0
                    while (true) {
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_IMPORT_FILE_BYTES) {
                            throw IllegalArgumentException("备份文件过大（超过 2 MB）")
                        }
                        out.write(buffer, 0, read)
                    }
                    out.toString(Charsets.UTF_8.name())
                }
            }

            readResult.onSuccess { text ->
                BackupCodec.decodeAuto(text).onSuccess { snapshot ->
                    _uiState.update {
                        it.copy(
                            pendingRestoreSnapshot = snapshot,
                            backupFeedback = null
                        )
                    }
                }.onFailure { err ->
                    showBackupFeedback(err.message ?: "备份文件校验失败", isError = true)
                }
            }.onFailure { err ->
                showBackupFeedback(err.message ?: "读取备份文件失败", isError = true)
            }
        }
    }

    fun confirmRestore(mode: RestoreMode) {
        val pending = _uiState.value.pendingRestoreSnapshot ?: return
        val currentBoard = _uiState.value.board
        val effective = storage.applyBackupSnapshot(pending, mode, currentBoard)

        val currentSerialized = if (currentBoard.status == GameStatus.PLAYING && currentBoard.minesPlaced) {
            MinesweeperEngine.serialize(currentBoard)
        } else {
            null
        }

        val nextBoard: BoardState
        val shouldResetView: Boolean
        val pauseForResume: Boolean
        val restoredBoard = effective.activeGameRaw?.let { MinesweeperEngine.deserialize(it) }
        if (restoredBoard != null && (mode == RestoreMode.REPLACE || effective.activeGameRaw != currentSerialized)) {
            nextBoard = restoredBoard
            shouldResetView = true
            pauseForResume = true
        } else if (mode == RestoreMode.REPLACE && restoredBoard == null) {
            nextBoard = MinesweeperEngine.createNewBoard(currentBoard.config)
            shouldResetView = true
            pauseForResume = false
        } else {
            nextBoard = currentBoard
            shouldResetView = false
            pauseForResume = _uiState.value.isPausedForResume
        }

        preExplosionBoard = null
        lastExplodedCoord = null

        _uiState.update { state ->
            state.copy(
                board = nextBoard,
                statsMap = storage.loadAllStats(),
                matchHistory = storage.loadMatchHistory(),
                savedEndgames = storage.loadSavedEndgames(),
                isPausedForResume = pauseForResume,
                canContinueAfterLoss = false,
                settings = effective.settings,
                customRows = effective.customRows,
                customCols = effective.customCols,
                customMines = effective.customMines,
                pendingRestoreSnapshot = null,
                showBackupDialog = true,
                activeHint = null,
                chordHighlightCells = emptySet(),
                showResultCard = false,
                isNewRecord = false,
                resetViewEventId = if (shouldResetView) state.resetViewEventId + 1L else state.resetViewEventId,
                backupFeedback = BackupFeedback(
                    message = if (mode == RestoreMode.MERGE) {
                        "已合并恢复数据（共 ${effective.totalPlayed} 局，残局 ${effective.savedEndgames.size} 个）"
                    } else {
                        "已覆盖恢复数据（共 ${effective.totalPlayed} 局，残局 ${effective.savedEndgames.size} 个）"
                    },
                    isError = false
                )
            )
        }

        triggerAutoSyncIfEnabled()
    }

    fun cancelPendingRestore() {
        _uiState.update { it.copy(pendingRestoreSnapshot = null) }
    }

    fun setAutoSyncEnabled(enabled: Boolean) {
        val current = storage.loadAutoBackupInfo()
        if (current.boundUri.isNullOrBlank()) return
        storage.saveAutoBackupBinding(current.boundUri, current.displayName, enabled)
        _uiState.update { it.copy(autoBackupInfo = storage.loadAutoBackupInfo()) }
        if (enabled) {
            triggerAutoSyncIfEnabled()
        }
    }

    fun unbindAutoSyncFile() {
        val current = storage.loadAutoBackupInfo()
        current.boundUri?.let { uriStr ->
            runCatching {
                val uri = Uri.parse(uriStr)
                getApplication<Application>().contentResolver.releasePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
        }
        storage.saveAutoBackupBinding(null, null, false)
        _uiState.update {
            it.copy(
                autoBackupInfo = storage.loadAutoBackupInfo(),
                backupFeedback = BackupFeedback("已解除自动同步文件绑定", isError = false)
            )
        }
    }

    private fun triggerAutoSyncIfEnabled() {
        val info = storage.loadAutoBackupInfo()
        val uriStr = info.boundUri
        if (!info.enabled || uriStr.isNullOrBlank()) return

        val boardSnapshot = _uiState.value.board
        viewModelScope.launch(Dispatchers.IO) {
            val uri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return@launch
            val snapshot = storage.buildBackupSnapshot(boardSnapshot)
            val json = BackupCodec.encodeToFileJson(snapshot, pretty = true)
            val resolver = getApplication<Application>().contentResolver

            val writeResult = runCatching {
                val bytes = json.toByteArray(Charsets.UTF_8)
                val out = runCatching { resolver.openOutputStream(uri, "wt") }.getOrNull()
                    ?: resolver.openOutputStream(uri)
                    ?: throw IllegalStateException("文件不可写或已被移除")
                out.use { it.write(bytes) }
            }

            if (writeResult.isSuccess) {
                storage.recordLastBackupSuccess()
            } else {
                storage.recordAutoSyncError(writeResult.exceptionOrNull()?.message ?: "自动同步失败")
            }
            _uiState.update { it.copy(autoBackupInfo = storage.loadAutoBackupInfo()) }
        }
    }

    fun onLifecyclePause() {
        isAppForeground = false
        storage.saveActiveGame(_uiState.value.board)
    }

    fun onLifecycleResume() {
        isAppForeground = true
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        hintClearJob?.cancel()
        chordClearJob?.cancel()
        soundManager.release()
    }

    companion object {
        private const val MAX_IMPORT_FILE_BYTES = 2 * 1024 * 1024
    }
}
