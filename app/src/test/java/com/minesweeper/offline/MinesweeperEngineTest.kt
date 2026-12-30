package com.minesweeper.offline

import com.minesweeper.offline.engine.MinesweeperEngine
import com.minesweeper.offline.model.BoardConfig
import com.minesweeper.offline.model.BoardState
import com.minesweeper.offline.model.Cell
import com.minesweeper.offline.model.CellState
import com.minesweeper.offline.model.Difficulty
import com.minesweeper.offline.model.GameStatus
import com.minesweeper.offline.model.SoundEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MinesweeperEngineTest {

    @Test
    fun initialBoardIsReadyAndHasNoMinesPlaced() {
        val board = MinesweeperEngine.createNewBoard(BoardConfig.fromDifficulty(Difficulty.BEGINNER))
        assertEquals(9, board.config.rows)
        assertEquals(9, board.config.cols)
        assertEquals(10, board.config.mineCount)
        assertEquals(GameStatus.READY, board.status)
        assertFalse(board.minesPlaced)
        assertTrue(board.cells.all { !it.isMine && it.state == CellState.HIDDEN && it.adjacentMines == 0 })
    }

    @Test
    fun firstClickGuaranteesSafe3x3ZoneAndExactMineCount() {
        val testPoints = listOf(0 to 0, 0 to 8, 8 to 8, 4 to 4)
        for ((seed, point) in testPoints.withIndex()) {
            val fresh = MinesweeperEngine.createNewBoard(BoardConfig.fromDifficulty(Difficulty.BEGINNER))
            val (afterClick, sound) = MinesweeperEngine.revealCell(
                fresh,
                point.first,
                point.second,
                Random(seed + 100)
            )
            assertEquals(GameStatus.PLAYING, afterClick.status)
            assertTrue(afterClick.minesPlaced)
            assertNotNull(sound)
            assertEquals(10, afterClick.cells.count { it.isMine })

            for (dr in -1..1) {
                for (dc in -1..1) {
                    val nr = point.first + dr
                    val nc = point.second + dc
                    val cell = afterClick.cellAt(nr, nc)
                    if (cell != null) {
                        assertFalse("Safe zone ($nr,$nc) must not contain a mine", cell.isMine)
                    }
                }
            }
            assertEquals(CellState.REVEALED, afterClick.cellAt(point.first, point.second)?.state)
        }
    }

    @Test
    fun floodFillRevealsConnectedZerosWithoutRevealingFlags() {
        // 4x4 board with single mine at (3, 3)
        // Row 0: 0 0 0 0
        // Row 1: 0 0 0 0
        // Row 2: 0 0 1 1
        // Row 3: 0 0 1 M
        val board = buildBoard(
            rows = 4,
            cols = 4,
            mineCoords = setOf(3 to 3),
            flaggedCoords = setOf(0 to 1)
        )
        val (revealed, sound) = MinesweeperEngine.revealCell(board, 0, 0)
        assertEquals(SoundEffect.CASCADE, sound)
        assertEquals(GameStatus.PLAYING, revealed.status)
        // Flagged cell at (0, 1) must stay FLAGGED
        assertEquals(CellState.FLAGGED, revealed.cellAt(0, 1)?.state)
        // All other 14 safe cells should be REVEALED, mine at (3, 3) stays HIDDEN
        assertEquals(14, revealed.revealedCount)
        assertEquals(CellState.HIDDEN, revealed.cellAt(3, 3)?.state)
    }

    @Test
    fun revealingMineTriggersLossAndMarksWrongFlags() {
        // Mines at (0, 0) and (2, 2); wrong flag at (0, 2); correct flag at (2, 2)
        val board = buildBoard(
            rows = 3,
            cols = 3,
            mineCoords = setOf(0 to 0, 2 to 2),
            flaggedCoords = setOf(0 to 2, 2 to 2)
        )
        val (lost, sound) = MinesweeperEngine.revealCell(board, 0, 0)
        assertEquals(GameStatus.LOST, lost.status)
        assertEquals(SoundEffect.EXPLODE, sound)

        val exploded = lost.cellAt(0, 0)!!
        assertTrue(exploded.isExploded)
        assertEquals(CellState.REVEALED, exploded.state)

        val wrongFlag = lost.cellAt(0, 2)!!
        assertTrue(wrongFlag.isWrongFlag)
        assertEquals(CellState.FLAGGED, wrongFlag.state)

        val correctFlag = lost.cellAt(2, 2)!!
        assertFalse(correctFlag.isWrongFlag)
        assertEquals(CellState.FLAGGED, correctFlag.state)
    }

    @Test
    fun revealingAllSafeCellsTriggersWinAndAutoFlagsRemainingMines() {
        // 3x3 board with mine at (2, 2), all safe cells except (0, 0) already revealed
        val board = buildBoard(
            rows = 3,
            cols = 3,
            mineCoords = setOf(2 to 2),
            revealedCoords = setOf(
                0 to 1, 0 to 2,
                1 to 0, 1 to 1, 1 to 2,
                2 to 0, 2 to 1
            )
        )
        val (won, sound) = MinesweeperEngine.revealCell(board, 0, 0)
        assertEquals(GameStatus.WON, won.status)
        assertEquals(SoundEffect.WIN, sound)
        assertEquals(CellState.FLAGGED, won.cellAt(2, 2)?.state)
        assertEquals(0, won.remainingMines)
    }

    @Test
    fun toggleFlagCyclesCorrectlyWithAndWithoutQuestionMark() {
        val board = MinesweeperEngine.createNewBoard(BoardConfig(Difficulty.CUSTOM, 5, 5, 3))

        val (b1, s1) = MinesweeperEngine.toggleFlag(board, 1, 1, questionMarkEnabled = false)
        assertEquals(CellState.FLAGGED, b1.cellAt(1, 1)?.state)
        assertEquals(SoundEffect.FLAG, s1)

        val (b2, _) = MinesweeperEngine.toggleFlag(b1, 1, 1, questionMarkEnabled = false)
        assertEquals(CellState.HIDDEN, b2.cellAt(1, 1)?.state)

        val (q1, _) = MinesweeperEngine.toggleFlag(b2, 2, 2, questionMarkEnabled = true)
        assertEquals(CellState.FLAGGED, q1.cellAt(2, 2)?.state)

        val (q2, _) = MinesweeperEngine.toggleFlag(q1, 2, 2, questionMarkEnabled = true)
        assertEquals(CellState.QUESTION, q2.cellAt(2, 2)?.state)

        val (q3, _) = MinesweeperEngine.toggleFlag(q2, 2, 2, questionMarkEnabled = true)
        assertEquals(CellState.HIDDEN, q3.cellAt(2, 2)?.state)
    }

    @Test
    fun chordRevealsNeighborsWhenFlagCountMatchesAndFailsOnMisflag() {
        // 3x3 board with mine at (0, 0). (1, 1) has adjacentMines = 1.
        val validBoard = buildBoard(
            rows = 3,
            cols = 3,
            mineCoords = setOf(0 to 0),
            flaggedCoords = setOf(0 to 0),
            revealedCoords = setOf(1 to 1)
        )
        val (won, winSound) = MinesweeperEngine.chordCell(validBoard, 1, 1)
        assertEquals(GameStatus.WON, won.status)
        assertEquals(SoundEffect.WIN, winSound)

        // Now wrong flag at (0, 1) instead of (0, 0)
        val misflaggedBoard = buildBoard(
            rows = 3,
            cols = 3,
            mineCoords = setOf(0 to 0),
            flaggedCoords = setOf(0 to 1),
            revealedCoords = setOf(1 to 1)
        )
        val (lost, loseSound) = MinesweeperEngine.chordCell(misflaggedBoard, 1, 1)
        assertEquals(GameStatus.LOST, lost.status)
        assertEquals(SoundEffect.EXPLODE, loseSound)
        assertTrue(lost.cellAt(0, 0)!!.isExploded)
        assertTrue(lost.cellAt(0, 1)!!.isWrongFlag)
    }

    @Test
    fun computeHintDeducesSafeAndMineCells() {
        // Priority 1: (1, 1) shows 1 and (0, 0) is already flagged -> remaining neighbors are safe
        val safeHintBoard = buildBoard(
            rows = 3,
            cols = 3,
            mineCoords = setOf(0 to 0),
            flaggedCoords = setOf(0 to 0),
            revealedCoords = setOf(1 to 1)
        )
        val safeHint = MinesweeperEngine.computeHint(safeHintBoard)
        assertNotNull(safeHint)
        assertFalse(safeHint!!.shouldFlag)
        assertFalse(safeHintBoard.cellAt(safeHint.row, safeHint.col)!!.isMine)

        // Priority 2: (0, 0) is the only hidden neighbor around (0, 1)=1, (1, 0)=1, (1, 1)=1
        val mineHintBoard = buildBoard(
            rows = 3,
            cols = 3,
            mineCoords = setOf(0 to 0),
            revealedCoords = setOf(
                0 to 1, 0 to 2,
                1 to 0, 1 to 1, 1 to 2,
                2 to 0, 2 to 1, 2 to 2
            )
        )
        val mineHint = MinesweeperEngine.computeHint(mineHintBoard)
        assertNotNull(mineHint)
        assertTrue(mineHint!!.shouldFlag)
        assertEquals(0, mineHint.row)
        assertEquals(0, mineHint.col)
    }

    @Test
    fun serializationRoundTripPreservesFullBoardState() {
        val board = buildBoard(
            rows = 4,
            cols = 5,
            mineCoords = setOf(0 to 4, 2 to 1, 3 to 3),
            flaggedCoords = setOf(0 to 4),
            questionCoords = setOf(1 to 2),
            revealedCoords = setOf(0 to 0, 0 to 1, 1 to 0)
        ).copy(elapsedSeconds = 42, hintsUsed = 1)

        val raw = MinesweeperEngine.serialize(board)
        val restored = MinesweeperEngine.deserialize(raw)
        assertNotNull(restored)
        assertEquals(board.config, restored!!.config)
        assertEquals(board.status, restored.status)
        assertEquals(42, restored.elapsedSeconds)
        assertEquals(1, restored.hintsUsed)
        assertEquals(board.minesPlaced, restored.minesPlaced)
        assertEquals(board.cells, restored.cells)

        assertNull(MinesweeperEngine.deserialize("INVALID_DATA"))
        assertNull(MinesweeperEngine.deserialize("MS1|BEGINNER|9|9|10|PLAYING|0|0|1\ncorrupt"))
    }

    @Test
    fun serializationPreservesContinuesUsedAndRemainsBackwardCompatible() {
        val board = buildBoard(
            rows = 4,
            cols = 4,
            mineCoords = setOf(0 to 0, 3 to 3),
            revealedCoords = setOf(1 to 1)
        ).copy(elapsedSeconds = 25, hintsUsed = 1, continuesUsed = 2)

        val serializedV2 = MinesweeperEngine.serialize(board)
        val headerParts = serializedV2.substringBefore('\n').split('|')
        assertEquals(10, headerParts.size)
        assertEquals("2", headerParts[9])

        val restored = MinesweeperEngine.deserialize(serializedV2)
        assertNotNull(restored)
        assertEquals(2, restored!!.continuesUsed)
        assertEquals(25, restored.elapsedSeconds)
        assertEquals(1, restored.hintsUsed)

        // Legacy 9-field MS1 string without continuesUsed must still decode with continuesUsed == 0
        val legacyRaw = MinesweeperEngine.serialize(board.copy(continuesUsed = 0))
        val legacyHeader = legacyRaw.substringBefore('\n').split('|')
        assertEquals(9, legacyHeader.size)
        val legacyRestored = MinesweeperEngine.deserialize(legacyRaw)
        assertNotNull(legacyRestored)
        assertEquals(0, legacyRestored!!.continuesUsed)

        // Negative continuesUsed must be rejected
        val invalidRaw = serializedV2.replace("|2\n", "|-1\n")
        assertNull(MinesweeperEngine.deserialize(invalidRaw))
    }

    private fun buildBoard(
        rows: Int,
        cols: Int,
        mineCoords: Set<Pair<Int, Int>>,
        flaggedCoords: Set<Pair<Int, Int>> = emptySet(),
        questionCoords: Set<Pair<Int, Int>> = emptySet(),
        revealedCoords: Set<Pair<Int, Int>> = emptySet()
    ): BoardState {
        val cells = MutableList(rows * cols) { idx ->
            val r = idx / cols
            val c = idx % cols
            val pos = r to c
            val isMine = pos in mineCoords
            var count = 0
            if (!isMine) {
                for (dr in -1..1) {
                    for (dc in -1..1) {
                        if (dr == 0 && dc == 0) continue
                        val nr = r + dr
                        val nc = c + dc
                        if (nr in 0 until rows && nc in 0 until cols && (nr to nc) in mineCoords) {
                            count++
                        }
                    }
                }
            }
            val state = when {
                pos in revealedCoords -> CellState.REVEALED
                pos in flaggedCoords -> CellState.FLAGGED
                pos in questionCoords -> CellState.QUESTION
                else -> CellState.HIDDEN
            }
            Cell(
                row = r,
                col = c,
                isMine = isMine,
                adjacentMines = count,
                state = state
            )
        }
        return BoardState(
            config = BoardConfig(Difficulty.CUSTOM, rows, cols, mineCoords.size),
            cells = cells,
            status = GameStatus.PLAYING,
            minesPlaced = true
        )
    }
}
