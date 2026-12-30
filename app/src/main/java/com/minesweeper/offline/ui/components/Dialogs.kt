package com.minesweeper.offline.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.minesweeper.offline.data.LocalStorage
import com.minesweeper.offline.model.AutoBackupInfo
import com.minesweeper.offline.model.BoardConfig
import com.minesweeper.offline.model.BoardState
import com.minesweeper.offline.model.BoardTheme
import com.minesweeper.offline.model.Difficulty
import com.minesweeper.offline.model.DifficultyStats
import com.minesweeper.offline.model.EndgameSlot
import com.minesweeper.offline.model.GameSettings
import com.minesweeper.offline.model.GameStatus
import com.minesweeper.offline.model.MatchRecord
import com.minesweeper.offline.ui.theme.MinesweeperPalette
import com.minesweeper.offline.ui.theme.ThemePalettes
import kotlin.math.roundToInt

@Composable
fun DifficultyDialog(
    currentConfig: BoardConfig,
    statsMap: Map<Difficulty, DifficultyStats>,
    savedEndgames: List<EndgameSlot>,
    initialCustomRows: Int,
    initialCustomCols: Int,
    initialCustomMines: Int,
    palette: MinesweeperPalette,
    onSelectPreset: (Difficulty) -> Unit,
    onResumeDifficultyEndgame: (Difficulty) -> Unit,
    onOpenEndgames: () -> Unit,
    onStartCustom: (Int, Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    var customExpanded by remember { mutableStateOf(currentConfig.difficulty == Difficulty.CUSTOM) }
    var rows by remember { mutableIntStateOf(initialCustomRows) }
    var cols by remember { mutableIntStateOf(initialCustomCols) }
    val maxMines = (rows * cols - 9).coerceAtLeast(1).coerceAtMost(250)
    var mines by remember { mutableIntStateOf(initialCustomMines.coerceIn(1, maxMines)) }
    if (mines > maxMines) {
        mines = maxMines
    }

    DialogContainer(
        title = "选择难度",
        palette = palette,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            listOf(Difficulty.BEGINNER, Difficulty.INTERMEDIATE, Difficulty.EXPERT).forEach { diff ->
                val isSelected = currentConfig.difficulty == diff
                val bestTime = statsMap[diff]?.bestTimeSeconds
                val diffEndgame = savedEndgames.firstOrNull { it.difficulty == diff }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) palette.accent.copy(alpha = 0.14f) else palette.surfaceVariant)
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) palette.accent else palette.divider,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelectPreset(diff) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = diff.label,
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = diff.subtitle,
                            color = palette.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (diffEndgame != null) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(palette.accent)
                                    .clickable { onResumeDifficultyEndgame(diff) }
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = palette.onAccent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(
                                    text = "继续残局 ${diffEndgame.progressPercent}%",
                                    color = palette.onAccent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                        } else if (bestTime != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(palette.surfaceCard)
                                    .border(1.dp, palette.divider, RoundedCornerShape(99.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "最佳 ${formatDuration(bestTime)}",
                                    color = palette.textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "当前选择",
                                tint = palette.accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Custom board section
            val isCustomSelected = currentConfig.difficulty == Difficulty.CUSTOM
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isCustomSelected) palette.accent.copy(alpha = 0.12f) else palette.surfaceVariant)
                    .border(
                        width = if (isCustomSelected) 1.5.dp else 1.dp,
                        color = if (isCustomSelected) palette.accent else palette.divider,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { customExpanded = !customExpanded },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "自定义棋盘",
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "宽${cols} × 高${rows} · ${mines}雷 (密度 ${((mines * 100f) / (rows * cols)).roundToInt()}%)",
                            color = palette.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        text = if (customExpanded) "收起" else "展开",
                        color = palette.accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (customExpanded) {
                    Spacer(modifier = Modifier.height(10.dp))
                    SliderRow(
                        label = "列数 (宽度)",
                        value = cols,
                        range = 6..24,
                        palette = palette,
                        onValueChange = { newCols ->
                            cols = newCols
                            val cap = (rows * newCols - 9).coerceAtLeast(1).coerceAtMost(250)
                            if (mines > cap) mines = cap
                        }
                    )
                    SliderRow(
                        label = "行数 (高度)",
                        value = rows,
                        range = 6..30,
                        palette = palette,
                        onValueChange = { newRows ->
                            rows = newRows
                            val cap = (newRows * cols - 9).coerceAtLeast(1).coerceAtMost(250)
                            if (mines > cap) mines = cap
                        }
                    )
                    SliderRow(
                        label = "地雷数量",
                        value = mines,
                        range = 1..maxMines,
                        palette = palette,
                        onValueChange = { mines = it }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { onStartCustom(rows, cols, mines) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("开始自定义对局", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (savedEndgames.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.surfaceVariant)
                        .border(1.dp, palette.divider, RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenEndgames)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "查看全部未完残局（${savedEndgames.size} 个）",
                        color = palette.accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Int,
    range: IntRange,
    palette: MinesweeperPalette,
    onValueChange: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, color = palette.textPrimary, fontSize = 13.sp)
            Text(
                text = value.toString(),
                color = palette.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt().coerceIn(range.first, range.last)) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = palette.accent,
                activeTrackColor = palette.accent,
                inactiveTrackColor = palette.divider
            )
        )
    }
}

@Composable
fun StatsDialog(
    statsMap: Map<Difficulty, DifficultyStats>,
    matchHistory: List<MatchRecord>,
    palette: MinesweeperPalette,
    onOpenBackup: () -> Unit,
    onResetStats: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var confirmReset by remember { mutableStateOf(false) }

    DialogContainer(
        title = "战绩统计",
        palette = palette,
        onDismiss = onDismiss
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Segmented tabs: Overview vs Match History
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(10.dp))
                    .padding(3.dp)
            ) {
                StatsTabButton(
                    label = "总览统计",
                    selected = selectedTab == 0,
                    palette = palette,
                    modifier = Modifier.weight(1f),
                    onClick = { selectedTab = 0 }
                )
                Spacer(modifier = Modifier.width(4.dp))
                StatsTabButton(
                    label = "历史对局 (${matchHistory.size})",
                    selected = selectedTab == 1,
                    palette = palette,
                    modifier = Modifier.weight(1f),
                    onClick = { selectedTab = 1 }
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (selectedTab == 0) {
                    LocalStorage.TRACKED_DIFFICULTIES.forEach { diff ->
                        val stats = statsMap[diff] ?: DifficultyStats()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.surfaceVariant)
                                .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${diff.label} (${diff.subtitle})",
                                    color = palette.textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stats.bestTimeSeconds?.let { "最佳 ${formatDuration(it)}" } ?: "暂无纪录",
                                    color = if (stats.bestTimeSeconds != null) palette.accent else palette.textSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                StatMetric("总局数", stats.played.toString(), palette)
                                StatMetric("胜场", stats.won.toString(), palette)
                                StatMetric("胜率", "${stats.winRatePercent}%", palette)
                                StatMetric("连胜/最高", "${stats.currentStreak}/${stats.bestStreak}", palette)
                            }
                        }
                    }

                    val customStats = statsMap[Difficulty.CUSTOM] ?: DifficultyStats()
                    if (customStats.played > 0) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.surfaceVariant)
                                .border(1.dp, palette.divider, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "自定义棋盘",
                                color = palette.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "总 ${customStats.played} 局 · 胜 ${customStats.won} 场 (${customStats.winRatePercent}%)",
                                color = palette.textSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Text(
                        text = "注：为保证公平，使用“提示”功能的对局不刷新最佳用时纪录。",
                        color = palette.textSecondary,
                        fontSize = 11.sp
                    )
                } else {
                    if (matchHistory.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.surfaceVariant)
                                .padding(vertical = 28.dp, horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "暂无历史对局记录，完成一局游戏后将自动保存明细。",
                                color = palette.textSecondary,
                                fontSize = 12.sp
                            )
                        }
                    } else {
                        matchHistory.forEach { record ->
                            MatchHistoryRow(record = record, palette = palette)
                        }
                    }
                }
            }

            HorizontalDivider(color = palette.divider)

            if (!confirmReset) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onOpenBackup) {
                        Icon(
                            imageVector = Icons.Rounded.Backup,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("备份与迁移", color = palette.accent, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = { confirmReset = true }) {
                        Text("重置战绩", color = palette.flagColor)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("确定清空全部战绩和历史？", color = palette.textPrimary, fontSize = 12.sp)
                    Row {
                        TextButton(onClick = { confirmReset = false }) {
                            Text("取消", color = palette.textSecondary)
                        }
                        TextButton(onClick = {
                            onResetStats()
                            confirmReset = false
                        }) {
                            Text("确认重置", color = palette.flagColor, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsTabButton(
    label: String,
    selected: Boolean,
    palette: MinesweeperPalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) palette.accent else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) palette.onAccent else palette.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun MatchHistoryRow(record: MatchRecord, palette: MinesweeperPalette) {
    val badgeColor = if (record.won) Color(0xFF16A34A) else palette.flagColor
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, palette.divider, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(badgeColor.copy(alpha = 0.16f))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (record.won) "胜" else "负",
                    color = badgeColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = "${record.difficulty.label} · ${record.cols}×${record.rows}",
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                val hintSuffix = if (record.hintsUsed > 0) " · 提示${record.hintsUsed}次" else ""
                Text(
                    text = "进度 ${record.revealedSafeCells}/${record.totalSafeCells}$hintSuffix",
                    color = palette.textSecondary,
                    fontSize = 11.sp
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = formatDuration(record.elapsedSeconds),
                color = palette.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = formatDateTime(record.timestampMs),
                color = palette.textSecondary,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun StatMetric(label: String, value: String, palette: MinesweeperPalette) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = palette.textPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            color = palette.textSecondary,
            fontSize = 11.sp
        )
    }
}

@Composable
fun SettingsDialog(
    settings: GameSettings,
    autoBackupInfo: AutoBackupInfo,
    palette: MinesweeperPalette,
    onThemeChange: (BoardTheme) -> Unit,
    onChordingChange: (Boolean) -> Unit,
    onQuestionMarkChange: (Boolean) -> Unit,
    onSoundChange: (Boolean) -> Unit,
    onVibrationChange: (Boolean) -> Unit,
    onOpenBackup: () -> Unit,
    onDismiss: () -> Unit
) {
    DialogContainer(
        title = "游戏设置",
        palette = palette,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "视觉主题",
                color = palette.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BoardTheme.entries.forEach { themeOption ->
                    val optionPalette = ThemePalettes.fromTheme(themeOption)
                    val selected = settings.theme == themeOption
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(optionPalette.background)
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) palette.accent else palette.divider,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onThemeChange(themeOption) }
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(optionPalette.tileHiddenFace)
                                    .border(0.5.dp, optionPalette.tileHiddenShadow, RoundedCornerShape(3.dp))
                            )
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(optionPalette.tileRevealedEven)
                                    .border(0.5.dp, optionPalette.tileGridLine, RoundedCornerShape(3.dp))
                            )
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(optionPalette.accent)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = themeOption.displayName,
                            color = optionPalette.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }

            HorizontalDivider(color = palette.divider)

            SettingSwitchRow(
                title = "点击数字快捷展开",
                subtitle = "当周围旗数等于数字时，点数字自动翻开其余安全格",
                checked = settings.chordingEnabled,
                palette = palette,
                onCheckedChange = onChordingChange
            )
            SettingSwitchRow(
                title = "启用问号标记 (?)",
                subtitle = "插旗循环顺序变为：未标记 → 红旗 → 问号 → 未标记",
                checked = settings.questionMarkEnabled,
                palette = palette,
                onCheckedChange = onQuestionMarkChange
            )
            SettingSwitchRow(
                title = "游戏音效",
                subtitle = "离线合成清脆操作音效",
                checked = settings.soundEnabled,
                palette = palette,
                onCheckedChange = onSoundChange
            )
            SettingSwitchRow(
                title = "触觉震动反馈",
                subtitle = "挖雷、插旗与排雷结束时提供轻柔震动",
                checked = settings.vibrationEnabled,
                palette = palette,
                onCheckedChange = onVibrationChange
            )

            HorizontalDivider(color = palette.divider)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenBackup)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Backup,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "对战数据备份与换机迁移",
                            color = palette.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = autoBackupInfo.lastBackupAtMs?.let {
                                "上次备份：${formatDateTime(it)}"
                            } ?: "导出文件或备份口令，重装/换机不丢数据",
                            color = palette.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    palette: MinesweeperPalette,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                color = palette.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = palette.textSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent,
                checkedTrackColor = palette.accent
            )
        )
    }
}

@Composable
fun RulesDialog(
    palette: MinesweeperPalette,
    onDismiss: () -> Unit
) {
    DialogContainer(
        title = "玩法说明",
        palette = palette,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RuleItem(
                title = "1. 基础目标与首开保护",
                desc = "翻开所有不含地雷的格子即可获胜。每局第一次点击绝对安全，并优先保护周围九宫格区域。",
                palette = palette
            )
            RuleItem(
                title = "2. 数字含义",
                desc = "已翻开格子上的数字（1–8）表示它周围 8 个相邻格子里一共隐藏了多少颗地雷。",
                palette = palette
            )
            RuleItem(
                title = "3. 挖雷与插旗操作",
                desc = "点击下方「挖雷 / 插旗」按钮可切换点击行为；无论在哪种模式下，长按格子（约 0.3 秒）均可快速执行相反操作。",
                palette = palette
            )
            RuleItem(
                title = "4. 点击数字快捷展开",
                desc = "当数字周围的红旗数量已等于该数字时，直接点击该数字即可自动翻开周围剩余未标记格子。",
                palette = palette
            )
            RuleItem(
                title = "5. 缩放与平移大棋盘",
                desc = "中级、高级或自定义大棋盘支持单指拖动平移、双指捏合缩放，也可使用底部「- / 适配 / +」单手缩放。",
                palette = palette
            )
            RuleItem(
                title = "6. 残局继续、离线与备份",
                desc = "本应用无需联网权限、完全离线运行。切换难度/重开或手动存档会自动保留多槽位未完残局；踩雷后支持「撤回踩雷 · 残局继续」（不刷新最佳纪录）。可通过顶栏备份按钮导出文件或口令跨机迁移。",
                palette = palette
            )
        }
    }
}

@Composable
private fun RuleItem(title: String, desc: String, palette: MinesweeperPalette) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.surfaceVariant)
            .padding(10.dp)
    ) {
        Text(
            text = title,
            color = palette.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = desc,
            color = palette.textSecondary,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )
    }
}

@Composable
fun RestartConfirmDialog(
    palette: MinesweeperPalette,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = palette.surfaceCard,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "重新开始本局？",
                    color = palette.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "当前对局仍在进行中，重新开始将重置当前棋盘进度。",
                    color = palette.textSecondary,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("继续当前对局", color = palette.textSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onConfirm,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        )
                    ) {
                        Text("确认重开")
                    }
                }
            }
        }
    }
}

@Composable
fun GameResultCard(
    board: BoardState,
    isNewRecord: Boolean,
    canContinueAfterLoss: Boolean,
    palette: MinesweeperPalette,
    onContinueAfterLoss: () -> Unit,
    onInspectBoard: () -> Unit,
    onPlayAgain: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isWon = board.status == GameStatus.WON
    val titleColor = if (isWon) Color(0xFF16A34A) else palette.flagColor

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        shape = RoundedCornerShape(20.dp),
        color = palette.surfaceCard.copy(alpha = 0.97f),
        shadowElevation = 10.dp
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, palette.divider, RoundedCornerShape(20.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = if (isWon) Icons.Rounded.EmojiEvents else Icons.Rounded.LocalFireDepartment,
                contentDescription = null,
                tint = titleColor,
                modifier = Modifier.size(40.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (isWon) "排雷成功！" else "踩到地雷了",
                color = palette.textPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            if (isNewRecord) {
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color(0xFFFEF3C7))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "新个人最佳纪录",
                        color = Color(0xFF92400E),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surfaceVariant)
                    .padding(vertical = 10.dp, horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ResultMetric("难度", board.config.difficulty.label, palette)
                ResultMetric("用时", formatDuration(board.elapsedSeconds), palette)
                ResultMetric("安全格", "${board.revealedCount}/${board.safeCellCount}", palette)
                if (board.continuesUsed > 0) {
                    ResultMetric("续命", "${board.continuesUsed}次", palette)
                } else {
                    ResultMetric("提示", "${board.hintsUsed}次", palette)
                }
            }

            if (!isWon && canContinueAfterLoss) {
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = onContinueAfterLoss,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFF97316),
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Undo,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("撤回踩雷 · 残局继续", fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "回到踩雷前一刻并标记雷位（使用续命不刷新最佳纪录）",
                    color = palette.textSecondary,
                    fontSize = 10.sp
                )
            }

            Spacer(modifier = Modifier.height(if (!isWon && canContinueAfterLoss) 10.dp else 16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onInspectBoard,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("查看棋盘", color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onPlayAgain,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("再来一局", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ResultMetric(label: String, value: String, palette: MinesweeperPalette) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = palette.textPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            color = palette.textSecondary,
            fontSize = 11.sp
        )
    }
}

@Composable
internal fun DialogContainer(
    title: String,
    palette: MinesweeperPalette,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f),
            shape = RoundedCornerShape(18.dp),
            color = palette.surfaceCard,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .border(1.dp, palette.divider, RoundedCornerShape(18.dp))
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        color = palette.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = palette.textSecondary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                content()
            }
        }
    }
}

fun formatDuration(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    return if (safe < 60) {
        "${safe}秒"
    } else {
        val m = safe / 60
        val s = safe % 60
        "%d分%02d秒".format(m, s)
    }
}
