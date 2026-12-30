package com.minesweeper.offline.data

import com.minesweeper.offline.engine.MinesweeperEngine
import com.minesweeper.offline.model.BackupSnapshot
import com.minesweeper.offline.model.BoardTheme
import com.minesweeper.offline.model.Difficulty
import com.minesweeper.offline.model.DifficultyStats
import com.minesweeper.offline.model.EndgameSlot
import com.minesweeper.offline.model.EndgameSource
import com.minesweeper.offline.model.GameSettings
import com.minesweeper.offline.model.GameStatus
import com.minesweeper.offline.model.MatchRecord
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

object BackupCodec {

    const val BACKUP_FORMAT = "minesweeper-offline-backup"
    const val CURRENT_SCHEMA_VERSION = 2
    const val TRANSFER_CODE_PREFIX = "MSBAK1:"
    const val ENDGAME_CODE_PREFIX = "MSEG1:"
    const val MAX_HISTORY_SIZE = 100
    const val MAX_ENDGAME_SLOTS = 20
    private const val MAX_DECOMPRESSED_BYTES = 2 * 1024 * 1024

    private const val BASE64URL_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    private val BASE64URL_DECODE_TABLE = IntArray(128) { -1 }.apply {
        for (i in BASE64URL_ALPHABET.indices) {
            this[BASE64URL_ALPHABET[i].code] = i
        }
    }

    // -------------------------------------------------------------------------
    // Public Encoding / Decoding API
    // -------------------------------------------------------------------------

    fun encodeToFileJson(snapshot: BackupSnapshot, pretty: Boolean = true): String {
        val normalized = normalizeSnapshot(snapshot)
        val version = CURRENT_SCHEMA_VERSION
        val payloadCompact = encodePayloadJson(normalized, schemaVersion = version, pretty = false)
        val checksum = crc32Hex8(payloadCompact.toByteArray(Charsets.UTF_8))

        val root = linkedMapOf<String, Any?>(
            "format" to BACKUP_FORMAT,
            "version" to version,
            "exportedAtMs" to normalized.exportedAtMs,
            "checksum" to checksum,
            "payload" to payloadToMap(normalized, schemaVersion = version)
        )
        return JsonWriter.write(root, pretty = pretty)
    }

    fun decodeFromFileJson(raw: String): Result<BackupSnapshot> {
        return runCatching {
            val parsed = JsonParser(raw).parse()
            val root = parsed as? Map<*, *>
                ?: throw IllegalArgumentException("备份文件格式错误：根节点必须是 JSON 对象")

            val format = root["format"] as? String
            if (format != BACKUP_FORMAT) {
                throw IllegalArgumentException("备份文件格式不匹配，请选择扫雷离线版导出的备份")
            }

            val version = root.intValue("version")
                ?: throw IllegalArgumentException("备份文件缺少版本号")
            if (version < 1 || version > CURRENT_SCHEMA_VERSION) {
                throw IllegalArgumentException("备份版本不受支持（版本 $version）")
            }

            val exportedAtMs = root.longValue("exportedAtMs")
                ?: throw IllegalArgumentException("备份文件缺少导出时间")
            val expectedChecksum = (root["checksum"] as? String)?.lowercase()
                ?: throw IllegalArgumentException("备份文件缺少校验值")
            if (expectedChecksum.length != 8 || !expectedChecksum.all { it in '0'..'9' || it in 'a'..'f' }) {
                throw IllegalArgumentException("备份文件校验值格式无效")
            }

            val payloadMap = root["payload"] as? Map<*, *>
                ?: throw IllegalArgumentException("备份文件缺少数据体")

            val parsedSnapshot = parsePayloadMap(payloadMap, version, exportedAtMs)
            val actualChecksum = crc32Hex8(
                encodePayloadJson(parsedSnapshot, schemaVersion = version, pretty = false)
                    .toByteArray(Charsets.UTF_8)
            )
            if (actualChecksum != expectedChecksum) {
                throw IllegalArgumentException("数据校验失败，文件可能已损坏或被修改")
            }

            val validActiveGame = parsedSnapshot.activeGameRaw?.let { gameRaw ->
                val board = MinesweeperEngine.deserialize(gameRaw)
                if (board != null && board.status == GameStatus.PLAYING && board.minesPlaced) {
                    gameRaw
                } else {
                    null
                }
            }
            val validEndgames = parsedSnapshot.savedEndgames.filter { slot ->
                val board = MinesweeperEngine.deserialize(slot.boardRaw)
                board != null && board.status == GameStatus.PLAYING && board.minesPlaced
            }
            parsedSnapshot.copy(
                activeGameRaw = validActiveGame,
                savedEndgames = validEndgames
            )
        }
    }

    fun encodeToTransferCode(snapshot: BackupSnapshot): String {
        val compactJson = encodeToFileJson(snapshot, pretty = false)
        val jsonBytes = compactJson.toByteArray(Charsets.UTF_8)
        val compressed = gzipCompress(jsonBytes)
        val crc = crc32Hex8(compressed)
        return "$TRANSFER_CODE_PREFIX$crc.${base64UrlEncode(compressed)}"
    }

    fun decodeFromTransferCode(raw: String): Result<BackupSnapshot> {
        return runCatching {
            val cleaned = raw.filterNot { it.isWhitespace() }
            if (!cleaned.startsWith(TRANSFER_CODE_PREFIX)) {
                throw IllegalArgumentException("备份口令无效，请以 $TRANSFER_CODE_PREFIX 开头")
            }
            val body = cleaned.removePrefix(TRANSFER_CODE_PREFIX)
            val dotIndex = body.indexOf('.')
            if (dotIndex != 8 || dotIndex != body.lastIndexOf('.')) {
                throw IllegalArgumentException("备份口令结构不完整，请确认复制完整")
            }
            val expectedCrc = body.substring(0, 8).lowercase()
            if (!expectedCrc.all { it in '0'..'9' || it in 'a'..'f' }) {
                throw IllegalArgumentException("备份口令校验码无效")
            }
            val encodedPayload = body.substring(dotIndex + 1)
            val compressed = base64UrlDecode(encodedPayload)
                ?: throw IllegalArgumentException("备份口令编码损坏，请确认没有漏字符")

            val actualCrc = crc32Hex8(compressed)
            if (actualCrc != expectedCrc) {
                throw IllegalArgumentException("数据校验失败，请确认备份口令复制完整")
            }

            val jsonBytes = gzipDecompress(compressed, MAX_DECOMPRESSED_BYTES)
            decodeFromFileJson(jsonBytes.toString(Charsets.UTF_8)).getOrThrow()
        }
    }

    fun decodeAuto(raw: String): Result<BackupSnapshot> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("请输入或选择备份内容"))
        }
        val compact = trimmed.filterNot { it.isWhitespace() }
        return when {
            compact.startsWith(TRANSFER_CODE_PREFIX) -> decodeFromTransferCode(compact)
            trimmed.startsWith("{") -> decodeFromFileJson(trimmed)
            else -> Result.failure(
                IllegalArgumentException("未识别的备份格式，请提供 MSBAK1:... 口令或 JSON 备份文件")
            )
        }
    }

    fun encodeEndgameCode(slot: EndgameSlot): String {
        val compactJson = JsonWriter.write(endgameSlotToMap(slot), pretty = false)
        val compressed = gzipCompress(compactJson.toByteArray(Charsets.UTF_8))
        val crc = crc32Hex8(compressed)
        return "$ENDGAME_CODE_PREFIX$crc.${base64UrlEncode(compressed)}"
    }

    fun decodeEndgameCode(raw: String): Result<EndgameSlot> {
        return runCatching {
            val cleaned = raw.filterNot { it.isWhitespace() }
            if (!cleaned.startsWith(ENDGAME_CODE_PREFIX)) {
                throw IllegalArgumentException("残局码无效，请以 $ENDGAME_CODE_PREFIX 开头")
            }
            val body = cleaned.removePrefix(ENDGAME_CODE_PREFIX)
            val dotIndex = body.indexOf('.')
            if (dotIndex != 8 || dotIndex != body.lastIndexOf('.')) {
                throw IllegalArgumentException("残局码结构不完整，请确认复制完整")
            }
            val expectedCrc = body.substring(0, 8).lowercase()
            if (!expectedCrc.all { it in '0'..'9' || it in 'a'..'f' }) {
                throw IllegalArgumentException("残局码校验码无效")
            }
            val compressed = base64UrlDecode(body.substring(dotIndex + 1))
                ?: throw IllegalArgumentException("残局码编码损坏，请确认没有漏字符")
            if (crc32Hex8(compressed) != expectedCrc) {
                throw IllegalArgumentException("残局码校验失败，请确认复制完整")
            }
            val json = gzipDecompress(compressed, MAX_DECOMPRESSED_BYTES).toString(Charsets.UTF_8)
            val map = JsonParser(json).parse() as? Map<*, *>
                ?: throw IllegalArgumentException("残局码内容格式错误")
            val slot = parseEndgameSlot(map)
            val board = MinesweeperEngine.deserialize(slot.boardRaw)
            if (board == null || board.status != GameStatus.PLAYING || !board.minesPlaced) {
                throw IllegalArgumentException("残局棋盘数据无效或已结束")
            }
            slot
        }
    }

    fun encodeEndgameSlotsJson(slots: List<EndgameSlot>): String {
        val trimmed = slots
            .distinctBy { it.id }
            .sortedByDescending { it.savedAtMs }
            .take(MAX_ENDGAME_SLOTS)
        return JsonWriter.write(trimmed.map { endgameSlotToMap(it) }, pretty = false)
    }

    fun decodeEndgameSlotsJson(raw: String?): List<EndgameSlot> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val list = JsonParser(raw).parse() as? List<*> ?: return emptyList()
            list.mapNotNull { item ->
                val map = item as? Map<*, *> ?: return@mapNotNull null
                val slot = runCatching { parseEndgameSlot(map) }.getOrNull() ?: return@mapNotNull null
                val board = MinesweeperEngine.deserialize(slot.boardRaw)
                if (board != null && board.status == GameStatus.PLAYING && board.minesPlaced) {
                    slot
                } else {
                    null
                }
            }
                .distinctBy { it.id }
                .sortedByDescending { it.savedAtMs }
                .take(MAX_ENDGAME_SLOTS)
        }.getOrDefault(emptyList())
    }

    fun encodeMatchHistoryJson(records: List<MatchRecord>): String {
        val trimmed = records
            .distinctBy { it.id }
            .sortedByDescending { it.timestampMs }
            .take(MAX_HISTORY_SIZE)
        return JsonWriter.write(trimmed.map { matchRecordToMap(it, schemaVersion = CURRENT_SCHEMA_VERSION) }, pretty = false)
    }

    fun decodeMatchHistoryJson(raw: String?): List<MatchRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val list = JsonParser(raw).parse() as? List<*> ?: return emptyList()
            list.mapNotNull { item ->
                val map = item as? Map<*, *> ?: return@mapNotNull null
                runCatching { parseMatchRecord(map) }.getOrNull()
            }
                .distinctBy { it.id }
                .sortedByDescending { it.timestampMs }
                .take(MAX_HISTORY_SIZE)
        }.getOrDefault(emptyList())
    }

    // -------------------------------------------------------------------------
    // Smart Merge Algorithm (Idempotent, Deduplicated by MatchRecord.id)
    // -------------------------------------------------------------------------

    fun mergeSnapshots(local: BackupSnapshot, incoming: BackupSnapshot): BackupSnapshot {
        val localIds = local.matchHistory.mapTo(HashSet()) { it.id }
        val incomingIds = incoming.matchHistory.mapTo(HashSet()) { it.id }

        val mergedHistoryMap = LinkedHashMap<String, MatchRecord>()
        for (record in local.matchHistory) {
            mergedHistoryMap.putIfAbsent(record.id, record)
        }
        for (record in incoming.matchHistory) {
            mergedHistoryMap.putIfAbsent(record.id, record)
        }
        val mergedHistory = mergedHistoryMap.values
            .sortedByDescending { it.timestampMs }
            .take(MAX_HISTORY_SIZE)

        val mergedStats = LinkedHashMap<Difficulty, DifficultyStats>()
        for (diff in Difficulty.entries) {
            val l = local.stats[diff] ?: DifficultyStats()
            val r = incoming.stats[diff] ?: DifficultyStats()
            val localOnly = local.matchHistory.filter { it.difficulty == diff && it.id !in incomingIds }
            val incomingOnly = incoming.matchHistory.filter { it.difficulty == diff && it.id !in localIds }

            val mergedPlayed = maxOf(l.played + incomingOnly.size, r.played + localOnly.size)
            val mergedWon = maxOf(
                l.won + incomingOnly.count { it.won },
                r.won + localOnly.count { it.won }
            ).coerceIn(0, mergedPlayed)
            val mergedBestStreak = maxOf(l.bestStreak, r.bestStreak)
            val mergedCurrentStreak = if (l.played == 0) r.currentStreak else l.currentStreak
            val mergedBestTime = listOfNotNull(l.bestTimeSeconds, r.bestTimeSeconds).minOrNull()

            mergedStats[diff] = DifficultyStats(
                played = mergedPlayed,
                won = mergedWon,
                currentStreak = mergedCurrentStreak,
                bestStreak = mergedBestStreak,
                bestTimeSeconds = mergedBestTime
            )
        }

        val isFreshLocal = local.totalPlayed == 0 && !local.hasActiveGame
        val mergedActiveGame = if (!local.activeGameRaw.isNullOrBlank()) {
            local.activeGameRaw
        } else {
            incoming.activeGameRaw
        }

        val mergedEndgamesMap = LinkedHashMap<String, EndgameSlot>()
        for (slot in local.savedEndgames) {
            mergedEndgamesMap[slot.id] = slot
        }
        for (slot in incoming.savedEndgames) {
            val existing = mergedEndgamesMap[slot.id]
            if (existing == null || slot.savedAtMs > existing.savedAtMs) {
                mergedEndgamesMap[slot.id] = slot
            }
        }
        val mergedEndgames = mergedEndgamesMap.values
            .sortedByDescending { it.savedAtMs }
            .take(MAX_ENDGAME_SLOTS)

        return BackupSnapshot(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            exportedAtMs = maxOf(local.exportedAtMs, incoming.exportedAtMs),
            stats = mergedStats,
            matchHistory = mergedHistory,
            settings = if (isFreshLocal) incoming.settings else local.settings,
            customRows = if (isFreshLocal) incoming.customRows else local.customRows,
            customCols = if (isFreshLocal) incoming.customCols else local.customCols,
            customMines = if (isFreshLocal) incoming.customMines else local.customMines,
            activeGameRaw = mergedActiveGame,
            savedEndgames = mergedEndgames
        )
    }

    // -------------------------------------------------------------------------
    // Pure Kotlin Base64URL (RFC 4648, no padding, API 24+ & JVM safe)
    // -------------------------------------------------------------------------

    fun base64UrlEncode(input: ByteArray): String {
        if (input.isEmpty()) return ""
        val out = StringBuilder(((input.size + 2) / 3) * 4)
        var i = 0
        while (i < input.size) {
            val b0 = input[i].toInt() and 0xFF
            val hasB1 = i + 1 < input.size
            val hasB2 = i + 2 < input.size
            val b1 = if (hasB1) input[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) input[i + 2].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(BASE64URL_ALPHABET[(triple ushr 18) and 0x3F])
            out.append(BASE64URL_ALPHABET[(triple ushr 12) and 0x3F])
            if (hasB1) {
                out.append(BASE64URL_ALPHABET[(triple ushr 6) and 0x3F])
            }
            if (hasB2) {
                out.append(BASE64URL_ALPHABET[triple and 0x3F])
            }
            i += 3
        }
        return out.toString()
    }

    fun base64UrlDecode(input: String): ByteArray? {
        if (input.isEmpty()) return ByteArray(0)
        if (input.length % 4 == 1) return null

        val outputLen = (input.length * 3) / 4
        val out = ByteArray(outputLen)
        var inIdx = 0
        var outIdx = 0

        while (inIdx < input.length) {
            val remaining = input.length - inIdx
            val c0 = decodeBase64Char(input[inIdx])
            val c1 = decodeBase64Char(input[inIdx + 1])
            val c2 = if (remaining >= 3) decodeBase64Char(input[inIdx + 2]) else 0
            val c3 = if (remaining >= 4) decodeBase64Char(input[inIdx + 3]) else 0
            if (c0 < 0 || c1 < 0 || c2 < 0 || c3 < 0) return null
            if (remaining == 2 && (c1 and 0x0F) != 0) return null
            if (remaining == 3 && (c2 and 0x03) != 0) return null

            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            out[outIdx++] = ((triple ushr 16) and 0xFF).toByte()
            if (remaining >= 3) {
                out[outIdx++] = ((triple ushr 8) and 0xFF).toByte()
            }
            if (remaining >= 4) {
                out[outIdx++] = (triple and 0xFF).toByte()
            }
            inIdx += 4
        }
        return out
    }

    private fun decodeBase64Char(ch: Char): Int {
        val code = ch.code
        return if (code in 0..127) BASE64URL_DECODE_TABLE[code] else -1
    }

    // -------------------------------------------------------------------------
    // Payload Mapping & Canonical Serialization
    // -------------------------------------------------------------------------

    private fun encodePayloadJson(snapshot: BackupSnapshot, schemaVersion: Int, pretty: Boolean): String {
        return JsonWriter.write(payloadToMap(snapshot, schemaVersion), pretty = pretty)
    }

    private fun normalizeSnapshot(snapshot: BackupSnapshot): BackupSnapshot {
        val statsNormalized = LinkedHashMap<Difficulty, DifficultyStats>()
        for (diff in Difficulty.entries) {
            statsNormalized[diff] = snapshot.stats[diff] ?: DifficultyStats()
        }
        val historyNormalized = snapshot.matchHistory
            .distinctBy { it.id }
            .sortedByDescending { it.timestampMs }
            .take(MAX_HISTORY_SIZE)
        val endgamesNormalized = snapshot.savedEndgames
            .distinctBy { it.id }
            .sortedByDescending { it.savedAtMs }
            .take(MAX_ENDGAME_SLOTS)
        val safeRows = snapshot.customRows.coerceIn(6, 30)
        val safeCols = snapshot.customCols.coerceIn(6, 24)
        val maxMines = (safeRows * safeCols - 9).coerceAtLeast(1).coerceAtMost(250)
        val safeMines = snapshot.customMines.coerceIn(1, maxMines)
        return snapshot.copy(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            stats = statsNormalized,
            matchHistory = historyNormalized,
            customRows = safeRows,
            customCols = safeCols,
            customMines = safeMines,
            activeGameRaw = snapshot.activeGameRaw?.takeIf { it.isNotBlank() },
            savedEndgames = endgamesNormalized
        )
    }

    private fun payloadToMap(snapshot: BackupSnapshot, schemaVersion: Int): Map<String, Any?> {
        val statsMap = linkedMapOf<String, Any?>()
        for (diff in Difficulty.entries) {
            val s = snapshot.stats[diff] ?: DifficultyStats()
            statsMap[diff.name] = linkedMapOf<String, Any?>(
                "played" to s.played.coerceAtLeast(0),
                "won" to s.won.coerceAtLeast(0),
                "currentStreak" to s.currentStreak.coerceAtLeast(0),
                "bestStreak" to s.bestStreak.coerceAtLeast(0),
                "bestTimeSeconds" to s.bestTimeSeconds
            )
        }

        val customConfig = linkedMapOf<String, Any?>(
            "rows" to snapshot.customRows,
            "cols" to snapshot.customCols,
            "mines" to snapshot.customMines
        )

        val settingsMap = linkedMapOf<String, Any?>(
            "theme" to snapshot.settings.theme.name,
            "chordingEnabled" to snapshot.settings.chordingEnabled,
            "questionMarkEnabled" to snapshot.settings.questionMarkEnabled,
            "soundEnabled" to snapshot.settings.soundEnabled,
            "vibrationEnabled" to snapshot.settings.vibrationEnabled
        )

        val historyList = snapshot.matchHistory
            .distinctBy { it.id }
            .sortedByDescending { it.timestampMs }
            .take(MAX_HISTORY_SIZE)
            .map { matchRecordToMap(it, schemaVersion) }

        val map = linkedMapOf<String, Any?>(
            "stats" to statsMap,
            "matchHistory" to historyList,
            "settings" to settingsMap,
            "customConfig" to customConfig,
            "activeGame" to snapshot.activeGameRaw
        )
        if (schemaVersion >= 2) {
            map["savedEndgames"] = snapshot.savedEndgames
                .distinctBy { it.id }
                .sortedByDescending { it.savedAtMs }
                .take(MAX_ENDGAME_SLOTS)
                .map { endgameSlotToMap(it) }
        }
        return map
    }

    private fun matchRecordToMap(record: MatchRecord, schemaVersion: Int): Map<String, Any?> {
        val map = linkedMapOf<String, Any?>(
            "id" to record.id,
            "timestampMs" to record.timestampMs,
            "difficulty" to record.difficulty.name,
            "rows" to record.rows,
            "cols" to record.cols,
            "mineCount" to record.mineCount,
            "won" to record.won,
            "elapsedSeconds" to record.elapsedSeconds,
            "hintsUsed" to record.hintsUsed,
            "revealedSafeCells" to record.revealedSafeCells,
            "totalSafeCells" to record.totalSafeCells
        )
        if (schemaVersion >= 2) {
            map["continuesUsed"] = record.continuesUsed.coerceAtLeast(0)
        }
        return map
    }

    private fun endgameSlotToMap(slot: EndgameSlot): Map<String, Any?> = linkedMapOf(
        "id" to slot.id,
        "title" to slot.title,
        "source" to slot.source.name,
        "savedAtMs" to slot.savedAtMs,
        "difficulty" to slot.difficulty.name,
        "rows" to slot.rows,
        "cols" to slot.cols,
        "mineCount" to slot.mineCount,
        "elapsedSeconds" to slot.elapsedSeconds.coerceAtLeast(0),
        "hintsUsed" to slot.hintsUsed.coerceAtLeast(0),
        "continuesUsed" to slot.continuesUsed.coerceAtLeast(0),
        "revealedSafeCells" to slot.revealedSafeCells.coerceAtLeast(0),
        "totalSafeCells" to slot.totalSafeCells.coerceAtLeast(0),
        "remainingMines" to slot.remainingMines,
        "boardRaw" to slot.boardRaw
    )

    private fun parsePayloadMap(
        payload: Map<*, *>,
        version: Int,
        exportedAtMs: Long
    ): BackupSnapshot {
        val statsObj = payload["stats"] as? Map<*, *>
            ?: throw IllegalArgumentException("备份数据缺少 stats 字段")
        val parsedStats = LinkedHashMap<Difficulty, DifficultyStats>()
        for (diff in Difficulty.entries) {
            val diffObj = statsObj[diff.name] as? Map<*, *>
            parsedStats[diff] = if (diffObj != null) {
                val played = (diffObj.intValue("played") ?: 0).coerceAtLeast(0)
                val won = (diffObj.intValue("won") ?: 0).coerceIn(0, played)
                DifficultyStats(
                    played = played,
                    won = won,
                    currentStreak = (diffObj.intValue("currentStreak") ?: 0).coerceAtLeast(0),
                    bestStreak = (diffObj.intValue("bestStreak") ?: 0).coerceAtLeast(0),
                    bestTimeSeconds = diffObj.intValue("bestTimeSeconds")?.takeIf { it >= 0 }
                )
            } else {
                DifficultyStats()
            }
        }

        val historyRaw = payload["matchHistory"] as? List<*> ?: emptyList<Any>()
        val parsedHistory = historyRaw.map { entry ->
            val map = entry as? Map<*, *>
                ?: throw IllegalArgumentException("备份历史记录格式错误")
            parseMatchRecord(map)
        }
            .distinctBy { it.id }
            .sortedByDescending { it.timestampMs }
            .take(MAX_HISTORY_SIZE)

        val settingsObj = payload["settings"] as? Map<*, *>
            ?: throw IllegalArgumentException("备份数据缺少 settings 字段")
        val themeStr = settingsObj["theme"] as? String ?: BoardTheme.CLASSIC_SLATE.name
        val theme = runCatching { BoardTheme.valueOf(themeStr) }.getOrDefault(BoardTheme.CLASSIC_SLATE)
        val parsedSettings = GameSettings(
            theme = theme,
            chordingEnabled = settingsObj["chordingEnabled"] as? Boolean ?: true,
            questionMarkEnabled = settingsObj["questionMarkEnabled"] as? Boolean ?: false,
            soundEnabled = settingsObj["soundEnabled"] as? Boolean ?: true,
            vibrationEnabled = settingsObj["vibrationEnabled"] as? Boolean ?: true
        )

        val customObj = payload["customConfig"] as? Map<*, *>
            ?: throw IllegalArgumentException("备份数据缺少 customConfig 字段")
        val rows = (customObj.intValue("rows") ?: 12).coerceIn(6, 30)
        val cols = (customObj.intValue("cols") ?: 12).coerceIn(6, 24)
        val maxMines = (rows * cols - 9).coerceAtLeast(1).coerceAtMost(250)
        val mines = (customObj.intValue("mines") ?: 20).coerceIn(1, maxMines)

        val activeGameValue = payload["activeGame"]
        val activeGameRaw = when (activeGameValue) {
            null -> null
            is String -> activeGameValue.takeIf { it.isNotBlank() }
            else -> throw IllegalArgumentException("备份数据 activeGame 字段类型无效")
        }

        val savedEndgames = if (version >= 2) {
            val endgamesRaw = payload["savedEndgames"] as? List<*> ?: emptyList<Any>()
            endgamesRaw.map { entry ->
                val map = entry as? Map<*, *>
                    ?: throw IllegalArgumentException("备份残局记录格式错误")
                parseEndgameSlot(map)
            }
                .distinctBy { it.id }
                .sortedByDescending { it.savedAtMs }
                .take(MAX_ENDGAME_SLOTS)
        } else {
            emptyList()
        }

        return BackupSnapshot(
            schemaVersion = version,
            exportedAtMs = exportedAtMs,
            stats = parsedStats,
            matchHistory = parsedHistory,
            settings = parsedSettings,
            customRows = rows,
            customCols = cols,
            customMines = mines,
            activeGameRaw = activeGameRaw,
            savedEndgames = savedEndgames
        )
    }

    private fun parseMatchRecord(map: Map<*, *>): MatchRecord {
        val id = (map["id"] as? String)?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("对局记录缺少 ID")
        val timestampMs = map.longValue("timestampMs")
            ?: throw IllegalArgumentException("对局记录缺少时间戳")
        val diffName = map["difficulty"] as? String
            ?: throw IllegalArgumentException("对局记录缺少难度")
        val difficulty = runCatching { Difficulty.valueOf(diffName) }
            .getOrElse { throw IllegalArgumentException("未知难度: $diffName") }
        val rows = (map.intValue("rows") ?: difficulty.rows).coerceIn(4, 40)
        val cols = (map.intValue("cols") ?: difficulty.cols).coerceIn(4, 30)
        val mineCount = (map.intValue("mineCount") ?: difficulty.mines).coerceIn(1, (rows * cols - 1).coerceAtLeast(1))
        val won = map["won"] as? Boolean ?: false
        val elapsedSeconds = (map.intValue("elapsedSeconds") ?: 0).coerceAtLeast(0)
        val hintsUsed = (map.intValue("hintsUsed") ?: 0).coerceAtLeast(0)
        val continuesUsed = (map.intValue("continuesUsed") ?: 0).coerceAtLeast(0)
        val totalSafeCells = (map.intValue("totalSafeCells") ?: (rows * cols - mineCount)).coerceAtLeast(0)
        val revealedSafeCells = (map.intValue("revealedSafeCells") ?: 0).coerceIn(0, totalSafeCells)

        return MatchRecord(
            id = id,
            timestampMs = timestampMs,
            difficulty = difficulty,
            rows = rows,
            cols = cols,
            mineCount = mineCount,
            won = won,
            elapsedSeconds = elapsedSeconds,
            hintsUsed = hintsUsed,
            revealedSafeCells = revealedSafeCells,
            totalSafeCells = totalSafeCells,
            continuesUsed = continuesUsed
        )
    }

    private fun parseEndgameSlot(map: Map<*, *>): EndgameSlot {
        val id = (map["id"] as? String)?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("残局记录缺少 ID")
        val savedAtMs = map.longValue("savedAtMs")
            ?: throw IllegalArgumentException("残局记录缺少保存时间")
        val diffName = map["difficulty"] as? String
            ?: throw IllegalArgumentException("残局记录缺少难度")
        val difficulty = runCatching { Difficulty.valueOf(diffName) }
            .getOrElse { throw IllegalArgumentException("未知难度: $diffName") }
        val sourceName = map["source"] as? String ?: EndgameSource.AUTO_ARCHIVED.name
        val source = runCatching { EndgameSource.valueOf(sourceName) }.getOrDefault(EndgameSource.AUTO_ARCHIVED)
        val rows = (map.intValue("rows") ?: difficulty.rows).coerceIn(4, 40)
        val cols = (map.intValue("cols") ?: difficulty.cols).coerceIn(4, 30)
        val mineCount = (map.intValue("mineCount") ?: difficulty.mines).coerceIn(1, (rows * cols - 1).coerceAtLeast(1))
        val title = (map["title"] as? String)?.takeIf { it.isNotBlank() }
            ?: "${difficulty.label} · ${cols}×${rows}"
        val elapsedSeconds = (map.intValue("elapsedSeconds") ?: 0).coerceAtLeast(0)
        val hintsUsed = (map.intValue("hintsUsed") ?: 0).coerceAtLeast(0)
        val continuesUsed = (map.intValue("continuesUsed") ?: 0).coerceAtLeast(0)
        val totalSafeCells = (map.intValue("totalSafeCells") ?: (rows * cols - mineCount)).coerceAtLeast(0)
        val revealedSafeCells = (map.intValue("revealedSafeCells") ?: 0).coerceIn(0, totalSafeCells)
        val remainingMines = map.intValue("remainingMines") ?: mineCount
        val boardRaw = (map["boardRaw"] as? String)?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("残局记录缺少棋盘数据")

        return EndgameSlot(
            id = id,
            title = title,
            source = source,
            savedAtMs = savedAtMs,
            difficulty = difficulty,
            rows = rows,
            cols = cols,
            mineCount = mineCount,
            elapsedSeconds = elapsedSeconds,
            hintsUsed = hintsUsed,
            continuesUsed = continuesUsed,
            revealedSafeCells = revealedSafeCells,
            totalSafeCells = totalSafeCells,
            remainingMines = remainingMines,
            boardRaw = boardRaw
        )
    }

    private fun Map<*, *>.longValue(key: String): Long? {
        return when (val v = this[key]) {
            is Long -> v
            is Int -> v.toLong()
            is Double -> if (v.isFinite()) v.toLong() else null
            else -> null
        }
    }

    private fun Map<*, *>.intValue(key: String): Int? {
        val l = longValue(key) ?: return null
        return if (l in Int.MIN_VALUE..Int.MAX_VALUE) l.toInt() else null
    }

    // -------------------------------------------------------------------------
    // Checksum & GZIP Helpers
    // -------------------------------------------------------------------------

    private fun crc32Hex8(bytes: ByteArray): String {
        val crc = CRC32()
        crc.update(bytes)
        return crc.value.toString(16).padStart(8, '0').lowercase()
    }

    private fun gzipCompress(data: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { it.write(data) }
        return baos.toByteArray()
    }

    private fun gzipDecompress(compressed: ByteArray, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        var total = 0
        GZIPInputStream(ByteArrayInputStream(compressed)).use { gzip ->
            while (true) {
                val read = gzip.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    throw IllegalArgumentException("备份数据体积超出安全上限")
                }
                out.write(buffer, 0, read)
            }
        }
        return out.toByteArray()
    }

    // -------------------------------------------------------------------------
    // Minimal Pure Kotlin JSON Writer & Strict Recursive-Descent Parser
    // -------------------------------------------------------------------------

    private object JsonWriter {
        fun write(value: Any?, pretty: Boolean): String {
            val sb = StringBuilder()
            writeValue(sb, value, pretty, 0)
            return sb.toString()
        }

        private fun writeValue(sb: StringBuilder, value: Any?, pretty: Boolean, depth: Int) {
            when (value) {
                null -> sb.append("null")
                is Boolean -> sb.append(if (value) "true" else "false")
                is Int, is Long -> sb.append(value.toString())
                is Number -> sb.append(value.toString())
                is String -> writeString(sb, value)
                is Map<*, *> -> writeObject(sb, value, pretty, depth)
                is Iterable<*> -> writeArray(sb, value.toList(), pretty, depth)
                else -> writeString(sb, value.toString())
            }
        }

        private fun writeObject(sb: StringBuilder, map: Map<*, *>, pretty: Boolean, depth: Int) {
            if (map.isEmpty()) {
                sb.append("{}")
                return
            }
            sb.append('{')
            val entries = map.entries.toList()
            for (i in entries.indices) {
                if (pretty) {
                    sb.append('\n')
                    appendIndent(sb, depth + 1)
                }
                writeString(sb, entries[i].key.toString())
                sb.append(if (pretty) ": " else ":")
                writeValue(sb, entries[i].value, pretty, depth + 1)
                if (i < entries.lastIndex) sb.append(',')
            }
            if (pretty) {
                sb.append('\n')
                appendIndent(sb, depth)
            }
            sb.append('}')
        }

        private fun writeArray(sb: StringBuilder, list: List<*>, pretty: Boolean, depth: Int) {
            if (list.isEmpty()) {
                sb.append("[]")
                return
            }
            sb.append('[')
            for (i in list.indices) {
                if (pretty) {
                    sb.append('\n')
                    appendIndent(sb, depth + 1)
                }
                writeValue(sb, list[i], pretty, depth + 1)
                if (i < list.lastIndex) sb.append(',')
            }
            if (pretty) {
                sb.append('\n')
                appendIndent(sb, depth)
            }
            sb.append(']')
        }

        private fun writeString(sb: StringBuilder, s: String) {
            sb.append('"')
            for (ch in s) {
                when (ch) {
                    '"' -> sb.append("\\\"")
                    '\\' -> sb.append("\\\\")
                    '\b' -> sb.append("\\b")
                    '\u000C' -> sb.append("\\f")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else -> {
                        if (ch.code < 0x20) {
                            sb.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                        } else {
                            sb.append(ch)
                        }
                    }
                }
            }
            sb.append('"')
        }

        private fun appendIndent(sb: StringBuilder, depth: Int) {
            repeat(depth * 2) { sb.append(' ') }
        }
    }

    private class JsonParser(private val text: String) {
        private var pos = 0

        fun parse(): Any? {
            skipWhitespace()
            val value = parseValue()
            skipWhitespace()
            if (pos != text.length) {
                throw IllegalArgumentException("JSON 末尾存在多余字符（位置 $pos）")
            }
            return value
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= text.length) {
                throw IllegalArgumentException("JSON 提前结束")
            }
            return when (text[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("JSON 遇到非法字符 '${text[pos]}'（位置 $pos）")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                if (peek() != '"') {
                    throw IllegalArgumentException("JSON 对象键名必须是字符串（位置 $pos）")
                }
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("JSON 对象缺少 ',' 或 '}'（位置 $pos）")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("JSON 数组缺少 ',' 或 ']'（位置 $pos）")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < text.length) {
                val ch = text[pos++]
                when {
                    ch == '"' -> return sb.toString()
                    ch == '\\' -> {
                        if (pos >= text.length) {
                            throw IllegalArgumentException("JSON 转义字符不完整")
                        }
                        when (val esc = text[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > text.length) {
                                    throw IllegalArgumentException("JSON Unicode 转义不完整")
                                }
                                val hex = text.substring(pos, pos + 4)
                                val codePoint = hex.toIntOrNull(16)
                                    ?: throw IllegalArgumentException("JSON Unicode 转义非法: \\u$hex")
                                sb.append(codePoint.toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("JSON 非法转义: \\$esc")
                        }
                    }
                    ch.code < 0x20 -> throw IllegalArgumentException("JSON 字符串包含非法控制字符")
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("JSON 字符串未闭合")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek() == '-') pos++
            if (pos >= text.length || text[pos] !in '0'..'9') {
                throw IllegalArgumentException("JSON 数字格式错误（位置 $pos）")
            }
            if (text[pos] == '0') {
                pos++
            } else {
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            var isFloating = false
            if (pos < text.length && text[pos] == '.') {
                isFloating = true
                pos++
                if (pos >= text.length || text[pos] !in '0'..'9') {
                    throw IllegalArgumentException("JSON 小数格式错误（位置 $pos）")
                }
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            if (pos < text.length && (text[pos] == 'e' || text[pos] == 'E')) {
                isFloating = true
                pos++
                if (pos < text.length && (text[pos] == '+' || text[pos] == '-')) pos++
                if (pos >= text.length || text[pos] !in '0'..'9') {
                    throw IllegalArgumentException("JSON 指数格式错误（位置 $pos）")
                }
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            val token = text.substring(start, pos)
            return if (isFloating) {
                token.toDoubleOrNull() ?: throw IllegalArgumentException("JSON 数值非法: $token")
            } else {
                token.toLongOrNull()
                    ?: token.toDoubleOrNull()
                    ?: throw IllegalArgumentException("JSON 整数非法: $token")
            }
        }

        private fun parseLiteral(expected: String, result: Any?): Any? {
            if (!text.startsWith(expected, pos)) {
                throw IllegalArgumentException("JSON 非法字面量（位置 $pos）")
            }
            pos += expected.length
            return result
        }

        private fun skipWhitespace() {
            while (pos < text.length) {
                when (text[pos]) {
                    ' ', '\t', '\r', '\n' -> pos++
                    else -> return
                }
            }
        }

        private fun peek(): Char? = if (pos < text.length) text[pos] else null

        private fun expect(expected: Char) {
            if (pos >= text.length || text[pos] != expected) {
                throw IllegalArgumentException("JSON 期望 '$expected'（位置 $pos）")
            }
            pos++
        }
    }
}
