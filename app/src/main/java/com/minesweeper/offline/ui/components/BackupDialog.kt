package com.minesweeper.offline.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minesweeper.offline.model.AutoBackupInfo
import com.minesweeper.offline.model.BackupFeedback
import com.minesweeper.offline.model.BackupSnapshot
import com.minesweeper.offline.model.Difficulty
import com.minesweeper.offline.model.DifficultyStats
import com.minesweeper.offline.model.RestoreMode
import com.minesweeper.offline.ui.theme.MinesweeperPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BackupDialog(
    statsMap: Map<Difficulty, DifficultyStats>,
    historyCount: Int,
    savedEndgameCount: Int,
    hasActiveGame: Boolean,
    autoBackupInfo: AutoBackupInfo,
    feedback: BackupFeedback?,
    palette: MinesweeperPalette,
    onExportFile: () -> Unit,
    onImportFile: () -> Unit,
    onCopyTransferCode: () -> Unit,
    onShareTransferCode: () -> Unit,
    onReadClipboard: () -> String?,
    onParseTransferCode: (String) -> Unit,
    onToggleAutoSync: (Boolean) -> Unit,
    onUnbindAutoSync: () -> Unit,
    onEmptyClipboardFeedback: () -> Unit,
    onDismiss: () -> Unit
) {
    var codeInput by remember { mutableStateOf("") }
    val totalPlayed = statsMap.values.sumOf { it.played }
    val totalWon = statsMap.values.sumOf { it.won }

    DialogContainer(
        title = "数据备份与迁移",
        palette = palette,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Current Data Overview Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                val endgameLabel = when {
                    hasActiveGame && savedEndgameCount > 0 -> "进行中+$savedEndgameCount"
                    hasActiveGame -> "进行中"
                    savedEndgameCount > 0 -> "${savedEndgameCount}个"
                    else -> "无"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    BackupMetric("累计局数", totalPlayed.toString(), palette)
                    BackupMetric("总胜场", totalWon.toString(), palette)
                    BackupMetric("历史记录", "${historyCount}场", palette)
                    BackupMetric("残局存档", endgameLabel, palette)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = autoBackupInfo.lastBackupAtMs?.let {
                        "上次备份：${formatDateTime(it)}"
                    } ?: "尚未导出备份，建议定期保存以防误卸载",
                    color = palette.textSecondary,
                    fontSize = 11.sp
                )
            }

            // Inline Feedback Banner
            if (feedback != null) {
                val bannerColor = if (feedback.isError) palette.flagColor else Color(0xFF16A34A)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(bannerColor.copy(alpha = 0.12f))
                        .border(1.dp, bannerColor.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (feedback.isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = bannerColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = feedback.message,
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
            }

            // Section 1: Backup File (SAF)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "1. 备份文件（卸载重装最稳妥）",
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "导出为本地 JSON 文件保存至手机目录，重装后选择即可恢复。",
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onExportFile,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FileUpload,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("导出文件", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onImportFile,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FileDownload,
                            contentDescription = null,
                            tint = palette.textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            "从文件恢复",
                            color = palette.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }

                if (!autoBackupInfo.boundUri.isNullOrBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.surfaceVariant)
                            .border(1.dp, palette.divider, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "已绑定：${autoBackupInfo.displayName ?: "备份文件"}",
                                    color = palette.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "每局结束自动同步最新战绩",
                                    color = palette.textSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            Switch(
                                checked = autoBackupInfo.enabled,
                                onCheckedChange = onToggleAutoSync,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = palette.onAccent,
                                    checkedTrackColor = palette.accent
                                )
                            )
                        }
                        if (!autoBackupInfo.lastSyncError.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "同步异常：${autoBackupInfo.lastSyncError}",
                                color = palette.flagColor,
                                fontSize = 11.sp
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = onUnbindAutoSync,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) {
                                Text("解除绑定", color = palette.textSecondary, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = palette.divider)

            // Section 2: Transfer Code
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "2. 备份口令（换手机一键传输）",
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "生成带校验的紧凑口令（MSBAK1），可发至微信文件传输助手或备忘录。",
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onCopyTransferCode,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("复制备份口令", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onShareTransferCode,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("分享口令", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }

                OutlinedTextField(
                    value = codeInput,
                    onValueChange = { codeInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4,
                    placeholder = {
                        Text(
                            text = "粘贴 MSBAK1:... 口令或 JSON 备份",
                            color = palette.textSecondary.copy(alpha = 0.7f),
                            fontSize = 12.sp
                        )
                    },
                    textStyle = androidx.compose.ui.text.TextStyle(
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    ),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.divider,
                        focusedContainerColor = palette.surfaceVariant,
                        unfocusedContainerColor = palette.surfaceVariant
                    )
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val pasted = onReadClipboard()
                            if (pasted.isNullOrBlank()) {
                                onEmptyClipboardFeedback()
                            } else {
                                codeInput = pasted
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = null,
                            tint = palette.textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("从剪贴板粘贴", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    Button(
                        onClick = { onParseTransferCode(codeInput) },
                        enabled = codeInput.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        )
                    ) {
                        Text("解析并恢复", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }

            // Section 3: Privacy & System Migration Note
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surfaceVariant)
                    .padding(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(18.dp).padding(top = 1.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "已配置 Android 系统换机迁移规则。本应用完全离线运行，无联网权限，数据仅保存在本机或您主动导出的文件中。",
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
fun RestoreConfirmDialog(
    snapshot: BackupSnapshot,
    palette: MinesweeperPalette,
    onConfirm: (RestoreMode) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedMode by remember { mutableStateOf(RestoreMode.MERGE) }

    DialogContainer(
        title = "确认恢复对战数据",
        palette = palette,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "备份时间：${formatDateTime(snapshot.exportedAtMs)}",
                    color = palette.textSecondary,
                    fontSize = 12.sp
                )
                val previewEndgameLabel = when {
                    snapshot.hasActiveGame && snapshot.savedEndgameCount > 0 -> "当前+${snapshot.savedEndgameCount}"
                    snapshot.hasActiveGame -> "含残局"
                    snapshot.savedEndgameCount > 0 -> "${snapshot.savedEndgameCount}个"
                    else -> "无"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    BackupMetric("总对局", snapshot.totalPlayed.toString(), palette)
                    BackupMetric("总胜场", snapshot.totalWon.toString(), palette)
                    BackupMetric("历史记录", "${snapshot.matchHistory.size}场", palette)
                    BackupMetric("残局存档", previewEndgameLabel, palette)
                }
                val bestSummary = listOf(Difficulty.BEGINNER, Difficulty.INTERMEDIATE, Difficulty.EXPERT)
                    .mapNotNull { diff ->
                        snapshot.stats[diff]?.bestTimeSeconds?.let { "${diff.label} ${formatDuration(it)}" }
                    }
                    .joinToString(" · ")
                if (bestSummary.isNotEmpty()) {
                    Text(
                        text = "最佳纪录：$bestSummary",
                        color = palette.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            RestoreModeOption(
                title = "智能合并（推荐）",
                subtitle = "按对局 ID 自动去重，保留双方战绩和更快纪录，不会重复计算局数。",
                selected = selectedMode == RestoreMode.MERGE,
                palette = palette,
                onClick = { selectedMode = RestoreMode.MERGE }
            )
            RestoreModeOption(
                title = "完全覆盖",
                subtitle = "使用备份中的数据完全替换本机现有战绩、历史记录与偏好设置。",
                selected = selectedMode == RestoreMode.REPLACE,
                palette = palette,
                onClick = { selectedMode = RestoreMode.REPLACE }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("取消", color = palette.textPrimary)
                }
                Button(
                    onClick = { onConfirm(selectedMode) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent
                    )
                ) {
                    Text("确认恢复", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun RestoreModeOption(
    title: String,
    subtitle: String,
    selected: Boolean,
    palette: MinesweeperPalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) palette.accent.copy(alpha = 0.12f) else palette.surfaceVariant)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) palette.accent else palette.divider,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = if (selected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (selected) palette.accent else palette.textSecondary,
            modifier = Modifier.size(20.dp).padding(top = 1.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(
                text = title,
                color = palette.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = palette.textSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }
}

@Composable
private fun BackupMetric(label: String, value: String, palette: MinesweeperPalette) {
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

fun formatDateTime(timestampMs: Long): String {
    return runCatching {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestampMs))
    }.getOrDefault("--")
}
