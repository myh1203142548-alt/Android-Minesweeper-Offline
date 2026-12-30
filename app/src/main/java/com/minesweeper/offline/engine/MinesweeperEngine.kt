package com.minesweeper.offline.engine

import com.minesweeper.offline.model.BoardConfig
import com.minesweeper.offline.model.BoardState
import com.minesweeper.offline.model.Cell
import com.minesweeper.offline.model.CellState
import com.minesweeper.offline.model.Difficulty
import com.minesweeper.offline.model.GameStatus
import com.minesweeper.offline.model.HintAction
import com.minesweeper.offline.model.SoundEffect
import kotlin.math.abs
import kotlin.random.Random

object MinesweeperEngine {

    private val neighborDeltas = arrayOf(
        -1 to -1, -1 to 0, -1 to 1,
        0 to -1,           0 to 1,
        1 to -1,  1 to 0,  1 to 1
    )

    fun createNewBoard(config: BoardConfig): BoardState {
        val safeRows = config.rows.coerceIn(4, 40)
        val safeCols = config.cols.coerceIn(4, 30)
        val maxMines = (safeRows * safeCols - 1).coerceAtLeast(1)
        val safeMines = config.mineCount.coerceIn(1, maxMines)
        val normalizedConfig = config.copy(
            rows = safeRows,
            cols = safeCols,
            mineCount = safeMines
        )
        val cells = List(safeRows * safeCols) { idx ->
            Cell(
                row = idx / safeCols,
                col = idx % safeCols
            )
        }
        return BoardState(
            config = normalizedConfig,
            cells = cells,
            status = GameStatus.READY,
            elapsedSeconds = 0,
            hintsUsed = 0,
            minesPlaced = false,
            newlyRevealedIndices = emptySet()
        )
    }

    fun placeMines(
        board: BoardState,
        safeRow: Int,
        safeCol: Int,
        random: Random = Random.Default
    ): BoardState {
        val rows = board.config.rows
        val cols = board.config.cols
        val total = board.totalCells
        val mineCount = board.config.mineCount.coerceIn(1, (total - 1).coerceAtLeast(1))

        val excluded3x3 = HashSet<Int>(9)
        for (dr in -1..1) {
            for (dc in -1..1) {
                val nr = safeRow + dr
                val nc = safeCol + dc
                if (nr in 0 until rows && nc in 0 until cols) {
                    excluded3x3.add(nr * cols + nc)
                }
            }
        }

        val safeCenterIdx = safeRow * cols + safeCol
        val excluded = if (total - excluded3x3.size >= mineCount) {
            excluded3x3
        } else {
            setOf(safeCenterIdx)
        }

        val candidates = ArrayList<Int>(total - excluded.size)
        for (i in 0 until total) {
            if (i !in excluded) {
                candidates.add(i)
            }
        }
        val selectedMines = candidates.shuffled(random).take(mineCount).toHashSet()

        val updatedCells = MutableList(total) { idx ->
            val cell = board.cells[idx]
            cell.copy(
                isMine = idx in selectedMines,
                adjacentMines = 0,
                isExploded = false,
                isWrongFlag = false
            )
        }

        computeAdjacentMineCounts(updatedCells, rows, cols)

        return board.copy(
            cells = updatedCells,
            minesPlaced = true
        )
    }

    fun revealCell(
        board: BoardState,
        row: Int,
        col: Int,
        random: Random = Random.Default
    ): Pair<BoardState, SoundEffect?> {
        if (board.status == GameStatus.WON || board.status == GameStatus.LOST) {
            return board to null
        }
        if (!board.inBounds(row, col)) {
            return board to null
        }

        val idx = board.indexOf(row, col)
        val initialCell = board.cells[idx]
        if (initialCell.state == CellState.REVEALED || initialCell.state == CellState.FLAGGED) {
            return board to null
        }

        var working = if (!board.minesPlaced) {
            placeMines(board, row, col, random).copy(status = GameStatus.PLAYING)
        } else if (board.status == GameStatus.READY) {
            board.copy(status = GameStatus.PLAYING)
        } else {
            board
        }

        val targetCell = working.cells[idx]
        if (targetCell.isMine) {
            return applyLoss(working, setOf(idx)) to SoundEffect.EXPLODE
        }

        val mutableCells = working.cells.toMutableList()
        val newlyRevealed = bfsReveal(mutableCells, working.config.rows, working.config.cols, listOf(idx))

        working = working.copy(
            cells = mutableCells,
            newlyRevealedIndices = newlyRevealed
        )
        return finalizeSafeReveal(working, newlyRevealed.size)
    }

    fun toggleFlag(
        board: BoardState,
        row: Int,
        col: Int,
        questionMarkEnabled: Boolean
    ): Pair<BoardState, SoundEffect?> {
        if (board.status == GameStatus.WON || board.status == GameStatus.LOST) {
            return board to null
        }
        if (!board.inBounds(row, col)) {
            return board to null
        }

        val idx = board.indexOf(row, col)
        val cell = board.cells[idx]
        if (cell.state == CellState.REVEALED) {
            return board to null
        }

        val nextState = when (cell.state) {
            CellState.HIDDEN -> CellState.FLAGGED
            CellState.FLAGGED -> if (questionMarkEnabled) CellState.QUESTION else CellState.HIDDEN
            CellState.QUESTION -> CellState.HIDDEN
            CellState.REVEALED -> CellState.REVEALED
        }

        val mutableCells = board.cells.toMutableList()
        mutableCells[idx] = cell.copy(state = nextState)

        return board.copy(
            cells = mutableCells,
            newlyRevealedIndices = emptySet()
        ) to SoundEffect.FLAG
    }

    fun chordCell(
        board: BoardState,
        row: Int,
        col: Int
    ): Pair<BoardState, SoundEffect?> {
        if (board.status != GameStatus.PLAYING || !board.inBounds(row, col)) {
            return board to null
        }

        val idx = board.indexOf(row, col)
        val center = board.cells[idx]
        if (center.state != CellState.REVEALED || center.adjacentMines <= 0) {
            return board to null
        }

        var flagCount = 0
        val unflaggedNeighbors = ArrayList<Int>(8)
        forEachNeighbor(row, col, board.config.rows, board.config.cols) { nr, nc ->
            val nIdx = nr * board.config.cols + nc
            val nCell = board.cells[nIdx]
            when (nCell.state) {
                CellState.FLAGGED -> flagCount++
                CellState.HIDDEN, CellState.QUESTION -> unflaggedNeighbors.add(nIdx)
                CellState.REVEALED -> Unit
            }
        }

        if (flagCount != center.adjacentMines || unflaggedNeighbors.isEmpty()) {
            return board to null
        }

        val exploded = unflaggedNeighbors.filter { board.cells[it].isMine }.toSet()
        if (exploded.isNotEmpty()) {
            return applyLoss(board, exploded) to SoundEffect.EXPLODE
        }

        val mutableCells = board.cells.toMutableList()
        val newlyRevealed = bfsReveal(
            cells = mutableCells,
            rows = board.config.rows,
            cols = board.config.cols,
            startIndices = unflaggedNeighbors
        )
        val updated = board.copy(
            cells = mutableCells,
            newlyRevealedIndices = newlyRevealed
        )
        return finalizeSafeReveal(updated, newlyRevealed.size)
    }

    fun computeHint(board: BoardState): HintAction? {
        if (board.status == GameStatus.WON || board.status == GameStatus.LOST) {
            return null
        }

        val rows = board.config.rows
        val cols = board.config.cols

        if (!board.minesPlaced) {
            val centerR = rows / 2
            val centerC = cols / 2
            val centerCell = board.cellAt(centerR, centerC)
            if (centerCell != null && centerCell.state != CellState.FLAGGED) {
                return HintAction(centerR, centerC, shouldFlag = false, reason = "点击中心位置安全开局")
            }
            val anyHidden = board.cells.firstOrNull { it.state == CellState.HIDDEN || it.state == CellState.QUESTION }
            return anyHidden?.let {
                HintAction(it.row, it.col, shouldFlag = false, reason = "点击格子安全开局")
            }
        }

        // Priority 1: Deterministic safe cell around satisfied revealed numbers
        for (cell in board.cells) {
            if (cell.state != CellState.REVEALED || cell.adjacentMines <= 0) continue
            var flagged = 0
            val candidates = ArrayList<Cell>(8)
            forEachNeighbor(cell.row, cell.col, rows, cols) { nr, nc ->
                val neighbor = board.cells[nr * cols + nc]
                when (neighbor.state) {
                    CellState.FLAGGED -> flagged++
                    CellState.HIDDEN, CellState.QUESTION -> candidates.add(neighbor)
                    CellState.REVEALED -> Unit
                }
            }
            if (flagged == cell.adjacentMines) {
                val safeTarget = candidates.firstOrNull { !it.isMine }
                if (safeTarget != null) {
                    return HintAction(
                        row = safeTarget.row,
                        col = safeTarget.col,
                        shouldFlag = false,
                        reason = "数字 ${cell.adjacentMines} 周围地雷已标满，此处可安全翻开"
                    )
                }
            }
        }

        // Priority 2: Deterministic mine cell where remaining hidden neighbors equal remaining mine count
        for (cell in board.cells) {
            if (cell.state != CellState.REVEALED || cell.adjacentMines <= 0) continue
            var flagged = 0
            val unrevealed = ArrayList<Cell>(8)
            forEachNeighbor(cell.row, cell.col, rows, cols) { nr, nc ->
                val neighbor = board.cells[nr * cols + nc]
                when (neighbor.state) {
                    CellState.FLAGGED -> flagged++
                    CellState.HIDDEN, CellState.QUESTION -> unrevealed.add(neighbor)
                    CellState.REVEALED -> Unit
                }
            }
            if (unrevealed.isNotEmpty() && flagged + unrevealed.size == cell.adjacentMines) {
                val mineTarget = unrevealed.firstOrNull { it.isMine }
                if (mineTarget != null) {
                    return HintAction(
                        row = mineTarget.row,
                        col = mineTarget.col,
                        shouldFlag = true,
                        reason = "根据数字 ${cell.adjacentMines} 可确定此格必为地雷"
                    )
                }
            }
        }

        // Priority 3: Frontier safe cell next to revealed territory
        val frontierSafe = board.cells.firstOrNull { cell ->
            (cell.state == CellState.HIDDEN || cell.state == CellState.QUESTION) &&
                !cell.isMine &&
                hasRevealedNeighbor(board, cell.row, cell.col)
        }
        if (frontierSafe != null) {
            return HintAction(
                row = frontierSafe.row,
                col = frontierSafe.col,
                shouldFlag = false,
                reason = "当前局面需猜雷，已为您定位一处边界安全格"
            )
        }

        // Priority 4: Any unflagged safe cell
        val anySafe = board.cells.firstOrNull { cell ->
            (cell.state == CellState.HIDDEN || cell.state == CellState.QUESTION) && !cell.isMine
        }
        if (anySafe != null) {
            return HintAction(
                row = anySafe.row,
                col = anySafe.col,
                shouldFlag = false,
                reason = "已为您找到一处安全格"
            )
        }

        // Fallback: unflagged mine if all safe cells were somehow done (won't happen in PLAYING)
        return null
    }

    fun getUnflaggedNeighbors(board: BoardState, row: Int, col: Int): Set<Pair<Int, Int>> {
        if (!board.inBounds(row, col)) return emptySet()
        val result = HashSet<Pair<Int, Int>>(8)
        forEachNeighbor(row, col, board.config.rows, board.config.cols) { nr, nc ->
            val state = board.cells[nr * board.config.cols + nc].state
            if (state == CellState.HIDDEN || state == CellState.QUESTION) {
                result.add(nr to nc)
            }
        }
        return result
    }

    fun serialize(board: BoardState): String {
        val headerFields = mutableListOf(
            "MS1",
            board.config.difficulty.name,
            board.config.rows,
            board.config.cols,
            board.config.mineCount,
            board.status.name,
            board.elapsedSeconds,
            board.hintsUsed,
            if (board.minesPlaced) 1 else 0
        )
        if (board.continuesUsed > 0) {
            headerFields.add(board.continuesUsed)
        }
        val header = headerFields.joinToString("|")

        val body = StringBuilder(board.cells.size * 2)
        for (cell in board.cells) {
            body.append(if (cell.isMine) 'M' else 'S')
            val stateCode = when {
                cell.isExploded -> '4'
                cell.isWrongFlag -> '5'
                cell.state == CellState.HIDDEN -> '0'
                cell.state == CellState.REVEALED -> '1'
                cell.state == CellState.FLAGGED -> '2'
                else -> '3'
            }
            body.append(stateCode)
        }
        return "$header\n$body"
    }

    fun deserialize(raw: String): BoardState? {
        val parts = raw.split('\n')
        if (parts.size != 2) return null
        val header = parts[0].split('|')
        if ((header.size != 9 && header.size != 10) || header[0] != "MS1") return null

        val difficulty = runCatching { Difficulty.valueOf(header[1]) }.getOrNull() ?: return null
        val rows = header[2].toIntOrNull() ?: return null
        val cols = header[3].toIntOrNull() ?: return null
        val mineCount = header[4].toIntOrNull() ?: return null
        val status = runCatching { GameStatus.valueOf(header[5]) }.getOrNull() ?: return null
        val elapsed = header[6].toIntOrNull() ?: return null
        val hintsUsed = header[7].toIntOrNull() ?: return null
        val minesPlaced = when (header[8]) {
            "1" -> true
            "0" -> false
            else -> return null
        }
        val continuesUsed = if (header.size == 10) {
            header[9].toIntOrNull()?.takeIf { it >= 0 } ?: return null
        } else {
            0
        }

        if (rows !in 4..40 || cols !in 4..30) return null
        val total = rows * cols
        if (mineCount !in 1 until total) return null
        if (elapsed < 0 || hintsUsed < 0) return null

        val body = parts[1]
        if (body.length != total * 2) return null

        val cells = MutableList(total) { idx ->
            val mineChar = body[idx * 2]
            val stateChar = body[idx * 2 + 1]
            val isMine = when (mineChar) {
                'M' -> true
                'S' -> false
                else -> return null
            }
            var isExploded = false
            var isWrongFlag = false
            val cellState = when (stateChar) {
                '0' -> CellState.HIDDEN
                '1' -> CellState.REVEALED
                '2' -> CellState.FLAGGED
                '3' -> CellState.QUESTION
                '4' -> {
                    isExploded = true
                    CellState.REVEALED
                }
                '5' -> {
                    isWrongFlag = true
                    CellState.FLAGGED
                }
                else -> return null
            }
            Cell(
                row = idx / cols,
                col = idx % cols,
                isMine = isMine,
                adjacentMines = 0,
                state = cellState,
                isExploded = isExploded,
                isWrongFlag = isWrongFlag
            )
        }

        if (minesPlaced) {
            if (cells.count { it.isMine } != mineCount) return null
            computeAdjacentMineCounts(cells, rows, cols)
        }

        return BoardState(
            config = BoardConfig(difficulty, rows, cols, mineCount),
            cells = cells,
            status = status,
            elapsedSeconds = elapsed,
            hintsUsed = hintsUsed,
            continuesUsed = continuesUsed,
            minesPlaced = minesPlaced,
            newlyRevealedIndices = emptySet()
        )
    }

    private fun bfsReveal(
        cells: MutableList<Cell>,
        rows: Int,
        cols: Int,
        startIndices: List<Int>
    ): Set<Int> {
        val queue = ArrayDeque<Int>()
        val visited = HashSet<Int>()
        val newlyRevealed = HashSet<Int>()

        for (startIdx in startIndices) {
            val c = cells[startIdx]
            if (!c.isMine && c.state != CellState.FLAGGED && c.state != CellState.REVEALED) {
                if (visited.add(startIdx)) {
                    queue.addLast(startIdx)
                }
            }
        }

        while (queue.isNotEmpty()) {
            val currentIdx = queue.removeFirst()
            val current = cells[currentIdx]
            if (current.isMine || current.state == CellState.FLAGGED || current.state == CellState.REVEALED) {
                continue
            }

            cells[currentIdx] = current.copy(state = CellState.REVEALED)
            newlyRevealed.add(currentIdx)

            if (current.adjacentMines == 0) {
                forEachNeighbor(current.row, current.col, rows, cols) { nr, nc ->
                    val nIdx = nr * cols + nc
                    val neighbor = cells[nIdx]
                    if (!neighbor.isMine &&
                        neighbor.state != CellState.FLAGGED &&
                        neighbor.state != CellState.REVEALED &&
                        visited.add(nIdx)
                    ) {
                        queue.addLast(nIdx)
                    }
                }
            }
        }

        return newlyRevealed
    }

    private fun finalizeSafeReveal(board: BoardState, newlyRevealedCount: Int): Pair<BoardState, SoundEffect?> {
        if (board.revealedCount >= board.safeCellCount) {
            val wonCells = board.cells.map { cell ->
                if (cell.isMine && cell.state != CellState.FLAGGED) {
                    cell.copy(state = CellState.FLAGGED)
                } else {
                    cell
                }
            }
            return board.copy(
                cells = wonCells,
                status = GameStatus.WON
            ) to SoundEffect.WIN
        }

        val sound = when {
            newlyRevealedCount > 1 -> SoundEffect.CASCADE
            newlyRevealedCount == 1 -> SoundEffect.REVEAL
            else -> null
        }
        return board to sound
    }

    private fun applyLoss(board: BoardState, explodedIndices: Set<Int>): BoardState {
        val lostCells = board.cells.mapIndexed { idx, cell ->
            when {
                idx in explodedIndices -> cell.copy(
                    state = CellState.REVEALED,
                    isExploded = true,
                    isWrongFlag = false
                )
                cell.isMine && cell.state != CellState.FLAGGED -> cell.copy(
                    state = CellState.REVEALED,
                    isExploded = false,
                    isWrongFlag = false
                )
                !cell.isMine && cell.state == CellState.FLAGGED -> cell.copy(
                    isWrongFlag = true
                )
                else -> cell
            }
        }
        return board.copy(
            cells = lostCells,
            status = GameStatus.LOST,
            newlyRevealedIndices = explodedIndices
        )
    }

    private fun computeAdjacentMineCounts(cells: MutableList<Cell>, rows: Int, cols: Int) {
        for (idx in cells.indices) {
            val cell = cells[idx]
            if (cell.isMine) continue
            var count = 0
            forEachNeighbor(cell.row, cell.col, rows, cols) { nr, nc ->
                if (cells[nr * cols + nc].isMine) {
                    count++
                }
            }
            cells[idx] = cell.copy(adjacentMines = count)
        }
    }

    private fun hasRevealedNeighbor(board: BoardState, row: Int, col: Int): Boolean {
        forEachNeighbor(row, col, board.config.rows, board.config.cols) { nr, nc ->
            if (board.cells[nr * board.config.cols + nc].state == CellState.REVEALED) {
                return true
            }
        }
        return false
    }

    private inline fun forEachNeighbor(
        row: Int,
        col: Int,
        rows: Int,
        cols: Int,
        action: (Int, Int) -> Unit
    ) {
        for ((dr, dc) in neighborDeltas) {
            val nr = row + dr
            val nc = col + dc
            if (nr in 0 until rows && nc in 0 until cols) {
                action(nr, nc)
            }
        }
    }
}
