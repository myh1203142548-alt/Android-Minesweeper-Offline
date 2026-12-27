package com.minesweeper.offline

import com.minesweeper.offline.data.BackupCodec
import com.minesweeper.offline.engine.MinesweeperEngine
import com.minesweeper.offline.model.BackupSnapshot
import com.minesweeper.offline.model.BoardConfig
import com.minesweeper.offline.model.BoardTheme
import com.minesweeper.offline.model.Difficulty
import com.minesweeper.offline.model.DifficultyStats
import com.minesweeper.offline.model.GameSettings
import com.minesweeper.offline.model.MatchRecord
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BackupCodecTest {

    @Test
    fun base64UrlRoundTripAcrossEdgeLengths() {
        val lengths = listOf(0, 1, 2, 3, 4, 5, 33, 257)
        val rng = Random(1234)
        for (len in lengths) {
            val original = rng.nextBytes(len)
            val encoded = BackupCodec.base64UrlEncode(original)
            val decoded = BackupCodec.base64UrlDecode(encoded)
            assertNotNull("Decoded bytes should not be null for len=$len", decoded)
            assertArrayEquals("Round-trip mismatch for len=$len", original, decoded)
        }
        assertNull(BackupCodec.base64UrlDecode("a"))
        assertNull(BackupCodec.base64UrlDecode("invalid*char"))
    }

    @Test
    fun fileJsonRoundTripPreservesAllDataIncludingActiveGameAndHistory() {
        val sample = createSampleSnapshot()
        val json = BackupCodec.encodeToFileJson(sample, pretty = true)
        assertTrue(json.contains(BackupCodec.BACKUP_FORMAT))

        val decoded = BackupCodec.decodeFromFileJson(json)
        assertTrue("Expected success, got ${decoded.exceptionOrNull()}", decoded.isSuccess)
        val restored = decoded.getOrThrow()

        assertEquals(sample.schemaVersion, restored.schemaVersion)
        assertEquals(sample.exportedAtMs, restored.exportedAtMs)
        assertEquals(sample.stats, restored.stats)
        assertEquals(sample.matchHistory, restored.matchHistory)
        assertEquals(sample.settings, restored.settings)
        assertEquals(sample.customRows, restored.customRows)
        assertEquals(sample.customCols, restored.customCols)
        assertEquals(sample.customMines, restored.customMines)
        assertEquals(sample.activeGameRaw, restored.activeGameRaw)
    }

    @Test
    fun transferCodeRoundTripHandlesWhitespaceAndNewlines() {
        val sample = createSampleSnapshot()
        val code = BackupCodec.encodeToTransferCode(sample)
        assertTrue(code.startsWith(BackupCodec.TRANSFER_CODE_PREFIX))

        // Insert spaces and line breaks simulating messaging apps wrapping text
        val wrapped = code.chunked(24).joinToString("\n  ")
        val decoded = BackupCodec.decodeFromTransferCode(wrapped)
        assertTrue("Expected success, got ${decoded.exceptionOrNull()}", decoded.isSuccess)
        val restored = decoded.getOrThrow()

        assertEquals(sample.stats, restored.stats)
        assertEquals(sample.matchHistory, restored.matchHistory)
        assertEquals(sample.settings, restored.settings)
        assertEquals(sample.activeGameRaw, restored.activeGameRaw)
    }

    @Test
    fun corruptedOrTruncatedPayloadFailsChecksumValidation() {
        val sample = createSampleSnapshot()
        val json = BackupCodec.encodeToFileJson(sample, pretty = true)
        val tamperedJson = json.replace("\"won\": 5", "\"won\": 99")
        assertTrue(BackupCodec.decodeFromFileJson(tamperedJson).isFailure)

        val code = BackupCodec.encodeToTransferCode(sample)
        val truncatedCode = code.dropLast(5)
        assertTrue(BackupCodec.decodeFromTransferCode(truncatedCode).isFailure)

        val flippedChar = if (code.last() == 'A') 'B' else 'A'
        val tamperedCode = code.dropLast(1) + flippedChar
        assertTrue(BackupCodec.decodeFromTransferCode(tamperedCode).isFailure)
    }

    @Test
    fun decodeAutoDetectsBothTransferCodeAndJson() {
        val sample = createSampleSnapshot()
        val json = BackupCodec.encodeToFileJson(sample, pretty = true)
        val code = BackupCodec.encodeToTransferCode(sample)

        val fromJson = BackupCodec.decodeAuto("  \n$json\n ")
        val fromCode = BackupCodec.decodeAuto("\n $code \t")
        assertTrue(fromJson.isSuccess)
        assertTrue(fromCode.isSuccess)
        assertEquals(fromJson.getOrThrow().totalPlayed, fromCode.getOrThrow().totalPlayed)

        assertTrue(BackupCodec.decodeAuto("not a backup").isFailure)
        assertTrue(BackupCodec.decodeAuto("   ").isFailure)
    }

    @Test
    fun mergeSnapshotsFreshInstallMatchesBackup() {
        val emptyLocal = BackupSnapshot(
            exportedAtMs = 1000L,
            stats = Difficulty.entries.associateWith { DifficultyStats() },
            matchHistory = emptyList(),
            settings = GameSettings(),
            customRows = 12,
            customCols = 12,
            customMines = 20,
            activeGameRaw = null
        )
        val incoming = createSampleSnapshot()
        val merged = BackupCodec.mergeSnapshots(emptyLocal, incoming)

        assertEquals(incoming.stats, merged.stats)
        assertEquals(incoming.matchHistory, merged.matchHistory)
        assertEquals(incoming.settings, merged.settings)
        assertEquals(incoming.customRows, merged.customRows)
        assertEquals(incoming.customCols, merged.customCols)
        assertEquals(incoming.customMines, merged.customMines)
        assertEquals(incoming.activeGameRaw, merged.activeGameRaw)
    }

    @Test
    fun mergeSnapshotsIsIdempotentOnRepeatedImport() {
        val snapshot = createSampleSnapshot()
        val mergedOnce = BackupCodec.mergeSnapshots(snapshot, snapshot)
        val mergedTwice = BackupCodec.mergeSnapshots(mergedOnce, snapshot)

        assertEquals(snapshot.stats, mergedOnce.stats)
        assertEquals(snapshot.stats, mergedTwice.stats)
        assertEquals(snapshot.matchHistory.size, mergedOnce.matchHistory.size)
        assertEquals(snapshot.matchHistory.size, mergedTwice.matchHistory.size)
    }

    @Test
    fun mergeSnapshotsCombinesDisjointMatchesAndKeepsBetterRecords() {
        val r1 = matchRecord("id_1", 1000L, Difficulty.BEGINNER, won = true, seconds = 28)
        val r2 = matchRecord("id_2", 2000L, Difficulty.BEGINNER, won = true, seconds = 19)
        val r3 = matchRecord("id_3", 3000L, Difficulty.BEGINNER, won = false, seconds = 15)

        val local = BackupSnapshot(
            exportedAtMs = 2500L,
            stats = mapOf(
                Difficulty.BEGINNER to DifficultyStats(played = 2, won = 2, currentStreak = 2, bestStreak = 2, bestTimeSeconds = 19),
                Difficulty.INTERMEDIATE to DifficultyStats(played = 1, won = 0, currentStreak = 0, bestStreak = 0, bestTimeSeconds = null),
                Difficulty.EXPERT to DifficultyStats(),
                Difficulty.CUSTOM to DifficultyStats()
            ),
            matchHistory = listOf(r2, r1),
            settings = GameSettings(theme = BoardTheme.MIDNIGHT_DARK),
            customRows = 10,
            customCols = 10,
            customMines = 15,
            activeGameRaw = null
        )

        val incoming = BackupSnapshot(
            exportedAtMs = 3500L,
            stats = mapOf(
                Difficulty.BEGINNER to DifficultyStats(played = 2, won = 1, currentStreak = 0, bestStreak = 3, bestTimeSeconds = 14),
                Difficulty.INTERMEDIATE to DifficultyStats(),
                Difficulty.EXPERT to DifficultyStats(played = 1, won = 1, currentStreak = 1, bestStreak = 1, bestTimeSeconds = 120),
                Difficulty.CUSTOM to DifficultyStats()
            ),
            matchHistory = listOf(r3, r2),
            settings = GameSettings(theme = BoardTheme.RETRO_95),
            customRows = 14,
            customCols = 14,
            customMines = 30,
            activeGameRaw = null
        )

        val merged = BackupCodec.mergeSnapshots(local, incoming)

        val beg = merged.stats[Difficulty.BEGINNER]!!
        assertEquals(3, beg.played)
        assertEquals(2, beg.won)
        assertEquals(14, beg.bestTimeSeconds)
        assertEquals(3, beg.bestStreak)
        assertEquals(2, beg.currentStreak)

        val exp = merged.stats[Difficulty.EXPERT]!!
        assertEquals(1, exp.played)
        assertEquals(1, exp.won)
        assertEquals(120, exp.bestTimeSeconds)

        // History deduplicated and sorted descending by timestampMs
        assertEquals(listOf("id_3", "id_2", "id_1"), merged.matchHistory.map { it.id })
        // Local device already had games, so keep local theme preference
        assertEquals(BoardTheme.MIDNIGHT_DARK, merged.settings.theme)
    }

    private fun createSampleSnapshot(): BackupSnapshot {
        val fresh = MinesweeperEngine.createNewBoard(BoardConfig.fromDifficulty(Difficulty.BEGINNER))
        val (playing, _) = MinesweeperEngine.revealCell(fresh, 4, 4, Random(77))
        val activeRaw = MinesweeperEngine.serialize(playing.copy(elapsedSeconds = 12, hintsUsed = 0))

        val h1 = matchRecord("m_101", 1_760_000_001_000L, Difficulty.BEGINNER, won = true, seconds = 21)
        val h2 = matchRecord("m_102", 1_760_000_002_000L, Difficulty.EXPERT, won = false, seconds = 54)
        return BackupSnapshot(
            exportedAtMs = 1_760_000_005_000L,
            stats = mapOf(
                Difficulty.BEGINNER to DifficultyStats(played = 8, won = 5, currentStreak = 2, bestStreak = 3, bestTimeSeconds = 18),
                Difficulty.INTERMEDIATE to DifficultyStats(played = 3, won = 1, currentStreak = 1, bestStreak = 1, bestTimeSeconds = 88),
                Difficulty.EXPERT to DifficultyStats(played = 2, won = 0, currentStreak = 0, bestStreak = 0, bestTimeSeconds = null),
                Difficulty.CUSTOM to DifficultyStats(played = 1, won = 1, currentStreak = 1, bestStreak = 1, bestTimeSeconds = null)
            ),
            matchHistory = listOf(h2, h1),
            settings = GameSettings(
                theme = BoardTheme.MIDNIGHT_DARK,
                chordingEnabled = true,
                questionMarkEnabled = true,
                soundEnabled = false,
                vibrationEnabled = true
            ),
            customRows = 14,
            customCols = 11,
            customMines = 25,
            activeGameRaw = activeRaw
        )
    }

    private fun matchRecord(
        id: String,
        timestampMs: Long,
        difficulty: Difficulty,
        won: Boolean,
        seconds: Int
    ) = MatchRecord(
        id = id,
        timestampMs = timestampMs,
        difficulty = difficulty,
        rows = difficulty.rows,
        cols = difficulty.cols,
        mineCount = difficulty.mines,
        won = won,
        elapsedSeconds = seconds,
        hintsUsed = 0,
        revealedSafeCells = if (won) difficulty.rows * difficulty.cols - difficulty.mines else 12,
        totalSafeCells = difficulty.rows * difficulty.cols - difficulty.mines
    )
}
