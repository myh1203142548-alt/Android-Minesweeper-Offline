package com.minesweeper.offline.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Hardware
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minesweeper.offline.model.GameStatus
import com.minesweeper.offline.model.InputMode
import com.minesweeper.offline.ui.theme.MinesweeperPalette

@Composable
fun BottomControlBar(
    inputMode: InputMode,
    gameStatus: GameStatus,
    canZoomOut: Boolean,
    canZoomIn: Boolean,
    isZoomed: Boolean,
    palette: MinesweeperPalette,
    onModeChange: (InputMode) -> Unit,
    onHintClick: () -> Unit,
    onZoomOut: () -> Unit,
    onResetZoom: () -> Unit,
    onZoomIn: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hintEnabled = gameStatus == GameStatus.READY || gameStatus == GameStatus.PLAYING

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfacePanel)
            .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Dual mode switch: Dig vs Flag
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                .padding(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModeSegmentButton(
                label = "挖雷",
                icon = Icons.Rounded.Hardware,
                selected = inputMode == InputMode.DIG,
                palette = palette,
                selectedColor = palette.accent,
                selectedContentColor = palette.onAccent,
                onClick = { onModeChange(InputMode.DIG) }
            )
            Spacer(modifier = Modifier.width(3.dp))
            ModeSegmentButton(
                label = "插旗",
                icon = Icons.Rounded.Flag,
                selected = inputMode == InputMode.FLAG,
                palette = palette,
                selectedColor = palette.flagColor,
                selectedContentColor = androidx.compose.ui.graphics.Color.White,
                onClick = { onModeChange(InputMode.FLAG) }
            )
        }

        // Hint button
        Row(
            modifier = Modifier
                .height(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surfaceCard)
                .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                .alpha(if (hintEnabled) 1f else 0.45f)
                .clickable(enabled = hintEnabled, onClick = onHintClick)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Lightbulb,
                contentDescription = "提示",
                tint = if (hintEnabled) palette.hintMineRing else palette.textSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "提示",
                color = palette.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }

        // Compact zoom controls
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surfaceCard)
                .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                .padding(horizontal = 2.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ZoomIconButton(
                icon = Icons.Rounded.Remove,
                contentDescription = "缩小",
                enabled = canZoomOut,
                palette = palette,
                onClick = onZoomOut
            )
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .alpha(if (isZoomed) 1f else 0.55f)
                    .clickable(onClick = onResetZoom)
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.FitScreen,
                    contentDescription = "适配全盘",
                    tint = if (isZoomed) palette.accent else palette.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            ZoomIconButton(
                icon = Icons.Rounded.Add,
                contentDescription = "放大",
                enabled = canZoomIn,
                palette = palette,
                onClick = onZoomIn
            )
        }
    }
}

@Composable
private fun ModeSegmentButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    palette: MinesweeperPalette,
    selectedColor: androidx.compose.ui.graphics.Color = palette.accent,
    selectedContentColor: androidx.compose.ui.graphics.Color = palette.onAccent,
    onClick: () -> Unit
) {
    val bg = if (selected) selectedColor else androidx.compose.ui.graphics.Color.Transparent
    val fg = if (selected) selectedContentColor else palette.textSecondary

    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = fg,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun ZoomIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    palette: MinesweeperPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = palette.textPrimary,
            modifier = Modifier.size(18.dp)
        )
    }
}
