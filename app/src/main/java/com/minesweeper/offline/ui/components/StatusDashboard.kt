package com.minesweeper.offline.ui.components

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minesweeper.offline.model.GameStatus
import com.minesweeper.offline.ui.theme.MinesweeperPalette

@Composable
fun StatusDashboard(
    remainingMines: Int,
    elapsedSeconds: Int,
    progressFraction: Float,
    status: GameStatus,
    isFaceSurprised: Boolean,
    palette: MinesweeperPalette,
    onSmileClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfacePanel)
            .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            LedCounter(
                value = remainingMines,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Flag,
                        contentDescription = "剩余雷数",
                        tint = palette.flagColor,
                        modifier = Modifier.size(16.dp)
                    )
                },
                palette = palette
            )

            FaceStatusButton(
                status = status,
                isSurprised = isFaceSurprised,
                palette = palette,
                onClick = onSmileClick
            )

            LedCounter(
                value = elapsedSeconds.coerceAtMost(999),
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Timer,
                        contentDescription = "游戏用时",
                        tint = palette.ledLabel,
                        modifier = Modifier.size(16.dp)
                    )
                },
                palette = palette
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(palette.divider.copy(alpha = 0.55f))
        ) {
            val fraction = if (status == GameStatus.WON) 1f else progressFraction.coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(3.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(palette.accent)
            )
        }
    }
}

@Composable
private fun LedCounter(
    value: Int,
    icon: @Composable () -> Unit,
    palette: MinesweeperPalette
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.ledBackground)
            .border(1.dp, palette.ledBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon()
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = formatLedNumber(value),
            color = palette.ledDigit,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            letterSpacing = 1.sp
        )
    }
}

@Composable
private fun FaceStatusButton(
    status: GameStatus,
    isSurprised: Boolean,
    palette: MinesweeperPalette,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(shape)
            .background(palette.tileHiddenFace)
            .border(1.5.dp, palette.tileHiddenShadow, shape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "重新开始" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(30.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val radius = size.minDimension * 0.44f

            drawCircle(
                color = palette.faceCircleBg,
                radius = radius,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = palette.faceBorder,
                radius = radius,
                center = Offset(cx, cy),
                style = Stroke(width = radius * 0.13f)
            )

            val eyeY = cy - radius * 0.22f
            val eyeDx = radius * 0.34f
            val feature = palette.faceFeature

            when {
                status == GameStatus.WON -> {
                    // Cool sunglasses
                    val glassW = radius * 0.56f
                    val glassH = radius * 0.32f
                    drawRoundRect(
                        color = feature,
                        topLeft = Offset(cx - eyeDx - glassW * 0.48f, eyeY - glassH * 0.45f),
                        size = Size(glassW, glassH),
                        cornerRadius = CornerRadius(glassH * 0.3f)
                    )
                    drawRoundRect(
                        color = feature,
                        topLeft = Offset(cx + eyeDx - glassW * 0.52f, eyeY - glassH * 0.45f),
                        size = Size(glassW, glassH),
                        cornerRadius = CornerRadius(glassH * 0.3f)
                    )
                    drawLine(
                        color = feature,
                        start = Offset(cx - eyeDx * 0.35f, eyeY - glassH * 0.2f),
                        end = Offset(cx + eyeDx * 0.35f, eyeY - glassH * 0.2f),
                        strokeWidth = radius * 0.12f
                    )
                    // Confident smile
                    drawArc(
                        color = feature,
                        startAngle = 20f,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = Offset(cx - radius * 0.44f, cy - radius * 0.12f),
                        size = Size(radius * 0.88f, radius * 0.68f),
                        style = Stroke(width = radius * 0.14f, cap = StrokeCap.Round)
                    )
                }
                status == GameStatus.LOST -> {
                    // Dizzy X eyes
                    val r = radius * 0.16f
                    for (side in listOf(-1f, 1f)) {
                        val ex = cx + side * eyeDx
                        drawLine(
                            color = feature,
                            start = Offset(ex - r, eyeY - r),
                            end = Offset(ex + r, eyeY + r),
                            strokeWidth = radius * 0.12f,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = feature,
                            start = Offset(ex + r, eyeY - r),
                            end = Offset(ex - r, eyeY + r),
                            strokeWidth = radius * 0.12f,
                            cap = StrokeCap.Round
                        )
                    }
                    // Sad frown
                    drawArc(
                        color = feature,
                        startAngle = 200f,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = Offset(cx - radius * 0.42f, cy + radius * 0.22f),
                        size = Size(radius * 0.84f, radius * 0.56f),
                        style = Stroke(width = radius * 0.13f, cap = StrokeCap.Round)
                    )
                }
                isSurprised -> {
                    val eyeR = radius * 0.13f
                    drawCircle(color = feature, radius = eyeR, center = Offset(cx - eyeDx, eyeY))
                    drawCircle(color = feature, radius = eyeR, center = Offset(cx + eyeDx, eyeY))
                    // O mouth
                    drawCircle(
                        color = feature,
                        radius = radius * 0.22f,
                        center = Offset(cx, cy + radius * 0.34f),
                        style = Stroke(width = radius * 0.13f)
                    )
                }
                else -> {
                    // Classic cheerful eyes & smile
                    val eyeR = radius * 0.13f
                    drawCircle(color = feature, radius = eyeR, center = Offset(cx - eyeDx, eyeY))
                    drawCircle(color = feature, radius = eyeR, center = Offset(cx + eyeDx, eyeY))
                    drawArc(
                        color = feature,
                        startAngle = 20f,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = Offset(cx - radius * 0.42f, cy - radius * 0.10f),
                        size = Size(radius * 0.84f, radius * 0.64f),
                        style = Stroke(width = radius * 0.13f, cap = StrokeCap.Round)
                    )
                }
            }
        }
    }
}

fun formatLedNumber(value: Int): String {
    return if (value < 0) {
        val clamped = (-value).coerceAtMost(99)
        "-" + clamped.toString().padStart(2, '0')
    } else {
        value.coerceAtMost(999).toString().padStart(3, '0')
    }
}
