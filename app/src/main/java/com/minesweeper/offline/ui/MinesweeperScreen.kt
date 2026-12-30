package com.minesweeper.offline.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.minesweeper.offline.model.BoardConfig
import com.minesweeper.offline.ui.components.BackupDialog
import com.minesweeper.offline.ui.components.BottomControlBar
import com.minesweeper.offline.ui.components.DifficultyDialog
import com.minesweeper.offline.ui.components.EndgameDialog
import com.minesweeper.offline.ui.components.GameResultCard
import com.minesweeper.offline.ui.components.MinesweeperCanvas
import com.minesweeper.offline.ui.components.MinesweeperViewportController
import com.minesweeper.offline.ui.components.RestartConfirmDialog
import com.minesweeper.offline.ui.components.RestoreConfirmDialog
import com.minesweeper.offline.ui.components.ResumePausedCard
import com.minesweeper.offline.ui.components.RulesDialog
import com.minesweeper.offline.ui.components.SettingsDialog
import com.minesweeper.offline.ui.components.StatsDialog
import com.minesweeper.offline.ui.components.StatusDashboard
import com.minesweeper.offline.ui.theme.MinesweeperPalette
import com.minesweeper.offline.ui.theme.ThemePalettes
import com.minesweeper.offline.viewmodel.MinesweeperViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MinesweeperScreen(
    viewModel: MinesweeperViewModel,
    onPaletteChanged: (MinesweeperPalette) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val palette = remember(uiState.settings.theme) {
        ThemePalettes.fromTheme(uiState.settings.theme)
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            val fileName = queryDisplayName(context, uri)
            viewModel.exportBackupToUri(uri, fileName)
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importBackupFromUri(uri)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> viewModel.onLifecyclePause()
                Lifecycle.Event.ON_RESUME -> viewModel.onLifecycleResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(palette) {
        onPaletteChanged(palette)
        onDispose {}
    }

    val viewportController = remember { MinesweeperViewportController() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .safeDrawingPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            TopHeaderBar(
                config = uiState.board.config,
                savedEndgameCount = uiState.savedEndgames.size,
                palette = palette,
                onDifficultyClick = { viewModel.setShowDifficultySheet(true) },
                onEndgameClick = { viewModel.setShowEndgameDialog(true) },
                onBackupClick = { viewModel.setShowBackupDialog(true) },
                onStatsClick = { viewModel.setShowStatsDialog(true) },
                onRulesClick = { viewModel.setShowRulesDialog(true) },
                onSettingsClick = { viewModel.setShowSettingsDialog(true) }
            )

            Spacer(modifier = Modifier.height(8.dp))

            StatusDashboard(
                remainingMines = uiState.board.remainingMines,
                elapsedSeconds = uiState.board.elapsedSeconds,
                progressFraction = uiState.board.progressFraction,
                status = uiState.board.status,
                isFaceSurprised = uiState.isFaceSurprised,
                palette = palette,
                onSmileClick = { viewModel.onSmileButtonClick() }
            )

            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                MinesweeperCanvas(
                    board = uiState.board,
                    chordingEnabled = uiState.settings.chordingEnabled,
                    activeHint = uiState.activeHint,
                    hintEventId = uiState.hintEventId,
                    resetViewEventId = uiState.resetViewEventId,
                    chordHighlightCells = uiState.chordHighlightCells,
                    showResultCard = uiState.showResultCard,
                    palette = palette,
                    viewportController = viewportController,
                    onCellTap = viewModel::onCellTap,
                    onCellLongPress = viewModel::onCellLongPress,
                    onPressStateChange = viewModel::setFaceSurprised,
                    onRestartClick = viewModel::restartCurrentGame
                )

                androidx.compose.animation.AnimatedVisibility(
                    visible = uiState.isPausedForResume && !uiState.showResultCard,
                    enter = fadeIn() + scaleIn(initialScale = 0.94f),
                    exit = fadeOut() + scaleOut(targetScale = 0.94f),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    ResumePausedCard(
                        board = uiState.board,
                        savedEndgameCount = uiState.savedEndgames.size,
                        palette = palette,
                        onResume = viewModel::resumePausedGame,
                        onNewGame = viewModel::restartCurrentGame,
                        onOpenEndgames = {
                            viewModel.resumePausedGame()
                            viewModel.setShowEndgameDialog(true)
                        }
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = uiState.showResultCard,
                    enter = fadeIn() + scaleIn(initialScale = 0.94f),
                    exit = fadeOut() + scaleOut(targetScale = 0.94f),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    GameResultCard(
                        board = uiState.board,
                        isNewRecord = uiState.isNewRecord,
                        canContinueAfterLoss = uiState.canContinueAfterLoss,
                        palette = palette,
                        onContinueAfterLoss = viewModel::continueFromExplosion,
                        onInspectBoard = viewModel::dismissResultCard,
                        onPlayAgain = viewModel::restartCurrentGame
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            BottomControlBar(
                inputMode = uiState.inputMode,
                gameStatus = uiState.board.status,
                canZoomOut = viewportController.canZoomOut,
                canZoomIn = viewportController.canZoomIn,
                isZoomed = viewportController.isZoomed,
                palette = palette,
                onModeChange = viewModel::setInputMode,
                onHintClick = viewModel::requestHint,
                onZoomOut = viewportController::zoomOut,
                onResetZoom = viewportController::fitToScreen,
                onZoomIn = viewportController::zoomIn
            )
        }
    }

    if (uiState.showDifficultySheet) {
        DifficultyDialog(
            currentConfig = uiState.board.config,
            statsMap = uiState.statsMap,
            savedEndgames = uiState.savedEndgames,
            initialCustomRows = uiState.customRows,
            initialCustomCols = uiState.customCols,
            initialCustomMines = uiState.customMines,
            palette = palette,
            onSelectPreset = viewModel::selectDifficulty,
            onResumeDifficultyEndgame = viewModel::resumeLatestEndgameForDifficulty,
            onOpenEndgames = {
                viewModel.setShowDifficultySheet(false)
                viewModel.setShowEndgameDialog(true)
            },
            onStartCustom = viewModel::startCustomGame,
            onDismiss = { viewModel.setShowDifficultySheet(false) }
        )
    }

    if (uiState.showEndgameDialog) {
        EndgameDialog(
            currentBoard = uiState.board,
            savedEndgames = uiState.savedEndgames,
            activeSlotId = uiState.activeEndgameSlotId,
            feedback = uiState.endgameFeedback,
            palette = palette,
            onSaveCurrentEndgame = viewModel::saveCurrentGameAsManualEndgame,
            onResumeSlot = viewModel::resumeEndgameSlot,
            onCopySlotCode = { slot ->
                val code = viewModel.buildEndgameTransferCode(slot)
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("扫雷残局码", code))
                viewModel.showEndgameFeedback("已复制残局码（共 ${code.length} 字符），可用于跨机或分享继续")
            },
            onDeleteSlot = viewModel::deleteEndgameSlot,
            onReadClipboard = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clip = clipboard?.primaryClip
                if (clip != null && clip.itemCount > 0) {
                    clip.getItemAt(0).coerceToText(context)?.toString()
                } else {
                    null
                }
            },
            onImportCode = viewModel::importEndgameFromCode,
            onEmptyClipboardFeedback = {
                viewModel.showEndgameFeedback("剪贴板为空，请先复制单局残局码", isError = true)
            },
            onDismiss = { viewModel.setShowEndgameDialog(false) }
        )
    }

    if (uiState.showStatsDialog) {
        StatsDialog(
            statsMap = uiState.statsMap,
            matchHistory = uiState.matchHistory,
            palette = palette,
            onOpenBackup = {
                viewModel.setShowStatsDialog(false)
                viewModel.setShowBackupDialog(true)
            },
            onResetStats = viewModel::resetStats,
            onDismiss = { viewModel.setShowStatsDialog(false) }
        )
    }

    if (uiState.showSettingsDialog) {
        SettingsDialog(
            settings = uiState.settings,
            autoBackupInfo = uiState.autoBackupInfo,
            palette = palette,
            onThemeChange = viewModel::setTheme,
            onChordingChange = viewModel::setChordingEnabled,
            onQuestionMarkChange = viewModel::setQuestionMarkEnabled,
            onSoundChange = viewModel::setSoundEnabled,
            onVibrationChange = viewModel::setVibrationEnabled,
            onOpenBackup = {
                viewModel.setShowSettingsDialog(false)
                viewModel.setShowBackupDialog(true)
            },
            onDismiss = { viewModel.setShowSettingsDialog(false) }
        )
    }

    if (uiState.showBackupDialog && uiState.pendingRestoreSnapshot == null) {
        BackupDialog(
            statsMap = uiState.statsMap,
            historyCount = uiState.matchHistory.size,
            savedEndgameCount = uiState.savedEndgames.size,
            hasActiveGame = uiState.board.status == com.minesweeper.offline.model.GameStatus.PLAYING &&
                uiState.board.minesPlaced,
            autoBackupInfo = uiState.autoBackupInfo,
            feedback = uiState.backupFeedback,
            palette = palette,
            onExportFile = {
                val dateStr = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())
                createBackupLauncher.launch("扫雷对战数据_$dateStr.json")
            },
            onImportFile = {
                openBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onCopyTransferCode = {
                val code = viewModel.buildTransferCode()
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("扫雷备份口令", code))
                viewModel.showBackupFeedback("已复制备份口令（共 ${code.length} 字符），请粘贴保存到备忘录或微信")
            },
            onShareTransferCode = {
                val code = viewModel.buildTransferCode()
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "扫雷对战数据备份口令")
                    putExtra(Intent.EXTRA_TEXT, code)
                }
                val chooser = Intent.createChooser(sendIntent, "分享扫雷备份口令")
                runCatching {
                    context.startActivity(chooser)
                    viewModel.showBackupFeedback("已生成并唤起系统分享")
                }.onFailure {
                    viewModel.showBackupFeedback("无法打开系统分享，请改用「复制备份口令」", isError = true)
                }
            },
            onReadClipboard = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clip = clipboard?.primaryClip
                if (clip != null && clip.itemCount > 0) {
                    clip.getItemAt(0).coerceToText(context)?.toString()
                } else {
                    null
                }
            },
            onParseTransferCode = viewModel::parseTransferCode,
            onToggleAutoSync = viewModel::setAutoSyncEnabled,
            onUnbindAutoSync = viewModel::unbindAutoSyncFile,
            onEmptyClipboardFeedback = {
                viewModel.showBackupFeedback("剪贴板为空，请先复制备份口令", isError = true)
            },
            onDismiss = { viewModel.setShowBackupDialog(false) }
        )
    }

    uiState.pendingRestoreSnapshot?.let { snapshot ->
        RestoreConfirmDialog(
            snapshot = snapshot,
            palette = palette,
            onConfirm = viewModel::confirmRestore,
            onDismiss = viewModel::cancelPendingRestore
        )
    }

    if (uiState.showRulesDialog) {
        RulesDialog(
            palette = palette,
            onDismiss = { viewModel.setShowRulesDialog(false) }
        )
    }

    if (uiState.showRestartConfirmDialog) {
        RestartConfirmDialog(
            palette = palette,
            onConfirm = viewModel::restartCurrentGame,
            onDismiss = { viewModel.setShowRestartConfirmDialog(false) }
        )
    }
}

@Composable
private fun TopHeaderBar(
    config: BoardConfig,
    savedEndgameCount: Int,
    palette: MinesweeperPalette,
    onDifficultyClick: () -> Unit,
    onEndgameClick: () -> Unit,
    onBackupClick: () -> Unit,
    onStatsClick: () -> Unit,
    onRulesClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f, fill = false).padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "扫雷",
                color = palette.textPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
            Spacer(modifier = Modifier.width(6.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(palette.surfaceCard)
                    .border(1.dp, palette.divider, RoundedCornerShape(99.dp))
                    .clickable(onClick = onDifficultyClick)
                    .padding(start = 9.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${config.difficulty.label} · ${config.compactSizeSummary}",
                    color = palette.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = "切换难度",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                TopBarActionIcon(
                    icon = Icons.Rounded.Bookmarks,
                    contentDescription = "残局继续",
                    palette = palette,
                    onClick = onEndgameClick
                )
                if (savedEndgameCount > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = (-1).dp, y = 1.dp)
                            .size(15.dp)
                            .clip(CircleShape)
                            .background(palette.accent),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (savedEndgameCount > 9) "9+" else savedEndgameCount.toString(),
                            color = palette.onAccent,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            TopBarActionIcon(
                icon = Icons.Rounded.Backup,
                contentDescription = "数据备份",
                palette = palette,
                onClick = onBackupClick
            )
            TopBarActionIcon(
                icon = Icons.Rounded.BarChart,
                contentDescription = "战绩",
                palette = palette,
                onClick = onStatsClick
            )
            TopBarActionIcon(
                icon = Icons.AutoMirrored.Rounded.HelpOutline,
                contentDescription = "玩法说明",
                palette = palette,
                onClick = onRulesClick
            )
            TopBarActionIcon(
                icon = Icons.Rounded.Settings,
                contentDescription = "设置",
                palette = palette,
                onClick = onSettingsClick
            )
        }
    }
}

@Composable
private fun TopBarActionIcon(
    icon: ImageVector,
    contentDescription: String,
    palette: MinesweeperPalette,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(32.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = palette.textPrimary,
            modifier = Modifier.size(19.dp)
        )
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
    }.getOrNull()
}
