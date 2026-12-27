package com.minesweeper.offline.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minesweeper.offline.engine.MinesweeperEngine
import com.minesweeper.offline.model.BoardState
import com.minesweeper.offline.model.BoardTheme
import com.minesweeper.offline.model.Cell
import com.minesweeper.offline.model.CellState
import com.minesweeper.offline.model.GameStatus
import com.minesweeper.offline.model.HintAction
import com.minesweeper.offline.ui.theme.MinesweeperPalette
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

@Stable
class MinesweeperViewportController {
    var zoom by mutableFloatStateOf(1f)
        private set
    var panOffset by mutableStateOf(Offset.Zero)
        private set
    var viewportSize by mutableStateOf(IntSize.Zero)
        private set
    var fitTileSize by mutableFloatStateOf(0f)
        private set
    var maxZoom by mutableFloatStateOf(3.2f)
        private set

    private var rows by mutableIntStateOf(9)
    private var cols by mutableIntStateOf(9)
    private var comfortTilePx by mutableFloatStateOf(96f)
    private var marginPx by mutableFloatStateOf(32f)
    private var padPx by mutableFloatStateOf(20f)
    private var lastBoardDims by mutableStateOf<Pair<Int, Int>?>(null)
    private var lastResetEventId by mutableLongStateOf(-1L)

    val canZoomOut: Boolean get() = zoom > 1.03f
    val canZoomIn: Boolean get() = zoom < maxZoom - 0.03f
    val isZoomed: Boolean get() = zoom > 1.03f

    fun updateLayout(
        rows: Int,
        cols: Int,
        viewport: IntSize,
        pad: Float,
        comfortTile: Float,
        margin: Float,
        resetEventId: Long
    ) {
        if (viewport.width <= 0 || viewport.height <= 0) return
        this.rows = rows
        this.cols = cols
        this.viewportSize = viewport
        this.padPx = pad
        this.comfortTilePx = comfortTile
        this.marginPx = margin

        val availW = (viewport.width - 2f * pad).coerceAtLeast(32f)
        val availH = (viewport.height - 2f * pad).coerceAtLeast(32f)
        val computedFit = min(availW / cols, availH / rows).coerceAtLeast(4f)
        this.fitTileSize = computedFit

        val comfortRatio = (comfortTile / computedFit).coerceAtLeast(1f)
        this.maxZoom = maxOf(2.8f, comfortRatio * 2.2f)

        val dimsChanged = lastBoardDims != (rows to cols)
        val resetRequested = lastResetEventId != resetEventId
        if (dimsChanged || resetRequested) {
            lastBoardDims = rows to cols
            lastResetEventId = resetEventId
            resetToDefault()
        } else {
            panOffset = clampPan(panOffset, zoom)
        }
    }

    fun resetToDefault() {
        if (fitTileSize <= 0f || viewportSize.width <= 0) return
        val defaultZoom = if (cols <= 10 && rows <= 14) {
            1f
        } else {
            (comfortTilePx / fitTileSize).coerceIn(1f, maxZoom)
        }
        zoom = defaultZoom
        val tileSize = fitTileSize * defaultZoom
        val rawCenter = Offset(
            (viewportSize.width - tileSize * cols) / 2f,
            (viewportSize.height - tileSize * rows) / 2f
        )
        panOffset = clampPan(rawCenter, defaultZoom)
    }

    fun fitToScreen() {
        if (fitTileSize <= 0f || viewportSize.width <= 0) return
        zoom = 1f
        val rawCenter = Offset(
            (viewportSize.width - fitTileSize * cols) / 2f,
            (viewportSize.height - fitTileSize * rows) / 2f
        )
        panOffset = clampPan(rawCenter, 1f)
    }

    fun zoomIn() {
        val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
        zoomBy(1.30f, center)
    }

    fun zoomOut() {
        val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
        zoomBy(1f / 1.30f, center)
    }

    fun zoomBy(factor: Float, anchor: Offset) {
        if (fitTileSize <= 0f) return
        val oldZoom = zoom
        val newZoom = (oldZoom * factor).coerceIn(1f, maxZoom)
        if (newZoom == oldZoom) return
        val boardPoint = (anchor - panOffset) / (fitTileSize * oldZoom)
        val rawPan = anchor - boardPoint * (fitTileSize * newZoom)
        zoom = newZoom
        panOffset = clampPan(rawPan, newZoom)
    }

    fun panAndZoom(centroid: Offset, panDelta: Offset, zoomFactor: Float) {
        if (fitTileSize <= 0f) return
        val oldZoom = zoom
        val newZoom = (oldZoom * zoomFactor).coerceIn(1f, maxZoom)
        val boardPoint = (centroid - panOffset) / (fitTileSize * oldZoom)
        val rawPan = centroid + panDelta - boardPoint * (fitTileSize * newZoom)
        zoom = newZoom
        panOffset = clampPan(rawPan, newZoom)
    }

    fun panBy(delta: Offset) {
        if (fitTileSize <= 0f) return
        panOffset = clampPan(panOffset + delta, zoom)
    }

    fun centerOnCell(row: Int, col: Int) {
        if (fitTileSize <= 0f || viewportSize.width <= 0) return
        val tileSize = fitTileSize * zoom
        val cellCx = (col + 0.5f) * tileSize
        val cellCy = (row + 0.5f) * tileSize
        val target = Offset(
            viewportSize.width / 2f - cellCx,
            viewportSize.height / 2f - cellCy
        )
        panOffset = clampPan(target, zoom)
    }

    fun cellAtScreenPosition(pos: Offset): Pair<Int, Int>? {
        if (fitTileSize <= 0f) return null
        val tileSize = fitTileSize * zoom
        val localX = pos.x - panOffset.x
        val localY = pos.y - panOffset.y
        if (localX < 0f || localY < 0f || localX >= tileSize * cols || localY >= tileSize * rows) {
            return null
        }
        val col = floor(localX / tileSize).toInt().coerceIn(0, cols - 1)
        val row = floor(localY / tileSize).toInt().coerceIn(0, rows - 1)
        return row to col
    }

    private fun clampPan(rawPan: Offset, targetZoom: Float): Offset {
        val tileSize = fitTileSize * targetZoom
        val boardW = tileSize * cols
        val boardH = tileSize * rows
        val vw = viewportSize.width.toFloat()
        val vh = viewportSize.height.toFloat()

        val x = if (boardW <= vw) {
            (vw - boardW) / 2f
        } else {
            rawPan.x.coerceIn(vw - boardW - marginPx, marginPx)
        }
        val y = if (boardH <= vh) {
            (vh - boardH) / 2f
        } else {
            rawPan.y.coerceIn(vh - boardH - marginPx, marginPx)
        }
        return Offset(x, y)
    }
}

private data class ConfettiParticle(
    val startXFraction: Float,
    val speedY: Float,
    val driftX: Float,
    val sizeDp: Float,
    val colorIndex: Int,
    val rotationSpeed: Float
)

@Composable
fun MinesweeperCanvas(
    board: BoardState,
    chordingEnabled: Boolean,
    activeHint: HintAction?,
    hintEventId: Long,
    resetViewEventId: Long,
    chordHighlightCells: Set<Pair<Int, Int>>,
    showResultCard: Boolean,
    palette: MinesweeperPalette,
    viewportController: MinesweeperViewportController,
    onCellTap: (Int, Int) -> Unit,
    onCellLongPress: (Int, Int) -> Unit,
    onPressStateChange: (Boolean) -> Unit,
    onRestartClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val coroutineScope = rememberCoroutineScope()

    val padPx = with(density) { 8.dp.toPx() }
    val comfortTilePx = with(density) { 35.dp.toPx() }
    val marginPx = with(density) { 16.dp.toPx() }

    val latestBoard by rememberUpdatedState(board)
    val latestChording by rememberUpdatedState(chordingEnabled)
    val latestOnCellTap by rememberUpdatedState(onCellTap)
    val latestOnCellLongPress by rememberUpdatedState(onCellLongPress)
    val latestOnPressChange by rememberUpdatedState(onPressStateChange)

    var pressedCell by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }
    val flagPath = remember { Path() }

    // Update layout math when board dimensions, viewport size, or reset id changes
    LaunchedEffect(
        board.config.rows,
        board.config.cols,
        viewportController.viewportSize,
        resetViewEventId
    ) {
        viewportController.updateLayout(
            rows = board.config.rows,
            cols = board.config.cols,
            viewport = viewportController.viewportSize,
            pad = padPx,
            comfortTile = comfortTilePx,
            margin = marginPx,
            resetEventId = resetViewEventId
        )
    }

    // Center viewport onto hint cell when hint is triggered
    LaunchedEffect(hintEventId) {
        if (hintEventId > 0L && activeHint != null) {
            viewportController.centerOnCell(activeHint.row, activeHint.col)
        }
    }

    // Pulse animation only active while a hint is displayed
    val hintPulseAlpha = if (activeHint != null) {
        val transition = rememberInfiniteTransition(label = "hint_pulse")
        val anim by transition.animateFloat(
            initialValue = 0.4f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(550, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "hint_alpha"
        )
        anim
    } else {
        0f
    }

    // Short-lived confetti celebration on WIN
    val confettiAnim = remember { Animatable(0f) }
    val confettiParticles = remember {
        val rng = Random(2026)
        List(38) {
            ConfettiParticle(
                startXFraction = rng.nextFloat(),
                speedY = 0.65f + rng.nextFloat() * 0.7f,
                driftX = (rng.nextFloat() - 0.5f) * 0.25f,
                sizeDp = 5f + rng.nextFloat() * 5f,
                colorIndex = rng.nextInt(5),
                rotationSpeed = (rng.nextFloat() - 0.5f) * 360f
            )
        }
    }
    LaunchedEffect(board.status == GameStatus.WON) {
        if (board.status == GameStatus.WON) {
            confettiAnim.snapTo(0f)
            confettiAnim.animateTo(1f, animationSpec = tween(durationMillis = 2200, easing = LinearEasing))
        } else {
            confettiAnim.snapTo(0f)
        }
    }

    val pressedChordNeighbors = remember(pressedCell, board, chordingEnabled) {
        val cellPos = pressedCell
        if (cellPos == null || !chordingEnabled) {
            emptySet()
        } else {
            val c = board.cellAt(cellPos.first, cellPos.second)
            if (c != null && c.state == CellState.REVEALED && c.adjacentMines > 0) {
                MinesweeperEngine.getUnflaggedNeighbors(board, c.row, c.col)
            } else {
                emptySet()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.boardFrameBg)
            .border(1.dp, palette.boardFrameBorder, RoundedCornerShape(16.dp))
            .onSizeChanged { newSize ->
                viewportController.updateLayout(
                    rows = board.config.rows,
                    cols = board.config.cols,
                    viewport = newSize,
                    pad = padPx,
                    comfortTile = comfortTilePx,
                    margin = marginPx,
                    resetEventId = resetViewEventId
                )
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    val touchSlop = viewConfig.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val boardSnapshot = latestBoard
                        val gameActive = boardSnapshot.status == GameStatus.READY ||
                            boardSnapshot.status == GameStatus.PLAYING
                        val hitCell = viewportController.cellAtScreenPosition(down.position)

                        var isDraggingOrPinching = false
                        var longPressTriggered = false
                        var longPressJob: Job? = null

                        if (hitCell != null && gameActive) {
                            pressedCell = hitCell
                            latestOnPressChange(true)
                            longPressJob = coroutineScope.launch {
                                delay(320L)
                                if (!isDraggingOrPinching && !longPressTriggered) {
                                    longPressTriggered = true
                                    pressedCell = null
                                    latestOnPressChange(false)
                                    latestOnCellLongPress(hitCell.first, hitCell.second)
                                }
                            }
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val activePointers = event.changes.filter { it.pressed }
                            if (activePointers.isEmpty()) {
                                break
                            }

                            if (activePointers.size >= 2) {
                                isDraggingOrPinching = true
                                longPressJob?.cancel()
                                pressedCell = null
                                latestOnPressChange(false)

                                val zoomFactor = event.calculateZoom()
                                val panDelta = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = false)
                                if (centroid != Offset.Unspecified) {
                                    viewportController.panAndZoom(centroid, panDelta, zoomFactor)
                                }
                                event.changes.forEach { it.consume() }
                            } else {
                                val change = activePointers.first()
                                val distFromDown = (change.position - down.position).getDistance()
                                if (!isDraggingOrPinching && distFromDown > touchSlop) {
                                    isDraggingOrPinching = true
                                    longPressJob?.cancel()
                                    pressedCell = null
                                    latestOnPressChange(false)
                                }
                                if (isDraggingOrPinching) {
                                    val delta = change.positionChange()
                                    if (delta != Offset.Zero) {
                                        viewportController.panBy(delta)
                                    }
                                    change.consume()
                                }
                            }
                        }

                        longPressJob?.cancel()
                        val tapTarget = pressedCell
                        pressedCell = null
                        latestOnPressChange(false)

                        if (!longPressTriggered && !isDraggingOrPinching && tapTarget != null && gameActive) {
                            latestOnCellTap(tapTarget.first, tapTarget.second)
                        }
                    }
                }
        ) {
            val fitSize = viewportController.fitTileSize
            if (fitSize <= 0f) return@Canvas

            val tileSize = fitSize * viewportController.zoom
            val pan = viewportController.panOffset
            val rows = board.config.rows
            val cols = board.config.cols
            val boardW = tileSize * cols
            val boardH = tileSize * rows

            // Outer frame around the grid
            val borderStroke = maxOf(2f, tileSize * 0.08f)
            drawRoundRect(
                color = palette.boardFrameBorder,
                topLeft = Offset(pan.x - borderStroke, pan.y - borderStroke),
                size = Size(boardW + borderStroke * 2f, boardH + borderStroke * 2f),
                cornerRadius = CornerRadius(maxOf(4f, tileSize * 0.16f)),
                style = Stroke(width = borderStroke)
            )

            val startCol = floor((-pan.x) / tileSize).toInt().coerceIn(0, cols - 1)
            val endCol = ceil((size.width - pan.x) / tileSize).toInt().coerceIn(0, cols - 1)
            val startRow = floor((-pan.y) / tileSize).toInt().coerceIn(0, rows - 1)
            val endRow = ceil((size.height - pan.y) / tileSize).toInt().coerceIn(0, rows - 1)

            val isRetro = palette.theme == BoardTheme.RETRO_95

            if (startRow <= endRow && startCol <= endCol) {
                for (r in startRow..endRow) {
                    val top = pan.y + r * tileSize
                    for (c in startCol..endCol) {
                        val left = pan.x + c * tileSize
                        val cell = board.cells[r * cols + c]
                        val pos = r to c
                        val isDirectPress = pressedCell == pos
                        val isChordPreview = pos in pressedChordNeighbors
                        val isChordFlash = pos in chordHighlightCells

                        drawTile(
                            cell = cell,
                            left = left,
                            top = top,
                            tileSize = tileSize,
                            isDirectPress = isDirectPress,
                            isChordHighlight = isChordPreview || isChordFlash,
                            isRetro = isRetro,
                            palette = palette,
                            textPaint = textPaint,
                            flagPath = flagPath
                        )
                    }
                }
            }

            // Hint ring overlay
            if (activeHint != null && hintPulseAlpha > 0f) {
                val hintLeft = pan.x + activeHint.col * tileSize
                val hintTop = pan.y + activeHint.row * tileSize
                val ringColor = if (activeHint.shouldFlag) palette.hintMineRing else palette.hintSafeRing
                val strokeW = maxOf(3f, tileSize * 0.12f)
                drawRoundRect(
                    color = ringColor.copy(alpha = hintPulseAlpha * 0.24f),
                    topLeft = Offset(hintLeft, hintTop),
                    size = Size(tileSize, tileSize),
                    cornerRadius = CornerRadius(tileSize * 0.14f)
                )
                drawRoundRect(
                    color = ringColor.copy(alpha = hintPulseAlpha),
                    topLeft = Offset(hintLeft + strokeW * 0.35f, hintTop + strokeW * 0.35f),
                    size = Size(tileSize - strokeW * 0.7f, tileSize - strokeW * 0.7f),
                    cornerRadius = CornerRadius(tileSize * 0.14f),
                    style = Stroke(width = strokeW)
                )
            }

            // Celebration confetti
            val prog = confettiAnim.value
            if (board.status == GameStatus.WON && prog > 0.001f && prog < 0.999f) {
                val confettiColors = listOf(
                    Color(0xFFEF4444),
                    Color(0xFFFACC15),
                    Color(0xFF22C55E),
                    Color(0xFF3B82F6),
                    Color(0xFFA855F7)
                )
                val alpha = (1f - prog).coerceIn(0f, 1f)
                for (p in confettiParticles) {
                    val x = (p.startXFraction + p.driftX * prog) * size.width
                    val y = (-0.08f + p.speedY * prog * 1.15f) * size.height
                    val pxSize = p.sizeDp * density.density
                    drawRect(
                        color = confettiColors[p.colorIndex].copy(alpha = alpha * 0.9f),
                        topLeft = Offset(x, y),
                        size = Size(pxSize, pxSize * 0.65f)
                    )
                }
            }
        }

        // Floating hint banner
        AnimatedVisibility(
            visible = activeHint != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp, start = 16.dp, end = 16.dp)
        ) {
            activeHint?.let { hint ->
                val ringColor = if (hint.shouldFlag) palette.hintMineRing else palette.hintSafeRing
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(palette.surfaceCard.copy(alpha = 0.95f))
                        .border(1.5.dp, ringColor, RoundedCornerShape(99.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lightbulb,
                        contentDescription = null,
                        tint = ringColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = hint.reason,
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        // Compact floating "Play Again" bar when user dismissed the result card to inspect the board
        AnimatedVisibility(
            visible = (board.status == GameStatus.WON || board.status == GameStatus.LOST) && !showResultCard,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(palette.surfaceCard.copy(alpha = 0.94f))
                    .border(1.dp, palette.divider, RoundedCornerShape(99.dp))
                    .clickable(onClick = onRestartClick)
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (board.status == GameStatus.WON) "胜利复盘中 · 再来一局" else "复盘中 · 再来一局",
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

private fun DrawScope.drawTile(
    cell: Cell,
    left: Float,
    top: Float,
    tileSize: Float,
    isDirectPress: Boolean,
    isChordHighlight: Boolean,
    isRetro: Boolean,
    palette: MinesweeperPalette,
    textPaint: Paint,
    flagPath: Path
) {
    val isRevealed = cell.state == CellState.REVEALED

    if (cell.isWrongFlag) {
        drawRect(
            color = palette.wrongFlagBg,
            topLeft = Offset(left, top),
            size = Size(tileSize, tileSize)
        )
        drawRect(
            color = palette.tileGridLine,
            topLeft = Offset(left, top),
            size = Size(tileSize, tileSize),
            style = Stroke(width = maxOf(1f, tileSize * 0.03f))
        )
        drawMineSymbol(left, top, tileSize, palette.mineColor.copy(alpha = 0.55f), palette.mineSpikeColor.copy(alpha = 0.55f))
        val pad = tileSize * 0.20f
        val crossStroke = maxOf(2.2f, tileSize * 0.09f)
        drawLine(
            color = palette.wrongFlagCross,
            start = Offset(left + pad, top + pad),
            end = Offset(left + tileSize - pad, top + tileSize - pad),
            strokeWidth = crossStroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = palette.wrongFlagCross,
            start = Offset(left + tileSize - pad, top + pad),
            end = Offset(left + pad, top + tileSize - pad),
            strokeWidth = crossStroke,
            cap = StrokeCap.Round
        )
        return
    }

    if (isRevealed) {
        val bg = when {
            cell.isExploded -> palette.mineExplodedBg
            (cell.row + cell.col) % 2 == 0 -> palette.tileRevealedEven
            else -> palette.tileRevealedOdd
        }
        drawRect(
            color = bg,
            topLeft = Offset(left, top),
            size = Size(tileSize, tileSize)
        )
        drawRect(
            color = palette.tileGridLine,
            topLeft = Offset(left, top),
            size = Size(tileSize, tileSize),
            style = Stroke(width = maxOf(0.8f, tileSize * 0.028f))
        )

        if (cell.isMine) {
            drawMineSymbol(left, top, tileSize, palette.mineColor, palette.mineSpikeColor)
        } else if (cell.adjacentMines in 1..8) {
            textPaint.color = palette.numberColors[cell.adjacentMines].toArgb()
            textPaint.textSize = tileSize * 0.58f
            val cx = left + tileSize * 0.5f
            val baselineY = top + tileSize * 0.5f - (textPaint.ascent() + textPaint.descent()) / 2f
            drawContext.canvas.nativeCanvas.drawText(
                cell.adjacentMines.toString(),
                cx,
                baselineY,
                textPaint
            )
        }
        return
    }

    // Unrevealed tile (HIDDEN, FLAGGED, QUESTION)
    val sunken = (isDirectPress && cell.state != CellState.FLAGGED) || isChordHighlight

    if (sunken) {
        drawRect(
            color = palette.tilePressedFace,
            topLeft = Offset(left, top),
            size = Size(tileSize, tileSize)
        )
        drawRect(
            color = palette.tileGridLine,
            topLeft = Offset(left, top),
            size = Size(tileSize, tileSize),
            style = Stroke(width = maxOf(1f, tileSize * 0.03f))
        )
        if (isChordHighlight) {
            drawRect(
                color = palette.chordPreviewOverlay,
                topLeft = Offset(left, top),
                size = Size(tileSize, tileSize)
            )
        }
    } else if (isRetro) {
        val bevel = maxOf(2f, tileSize * 0.11f)
        drawRect(
            color = palette.tileHiddenFace,
            topLeft = Offset(left, top),
            size = Size(tileSize, tileSize)
        )
        // Top & left highlight
        drawLine(
            color = palette.tileHiddenHighlight,
            start = Offset(left + bevel * 0.5f, top + bevel * 0.5f),
            end = Offset(left + tileSize - bevel * 0.5f, top + bevel * 0.5f),
            strokeWidth = bevel
        )
        drawLine(
            color = palette.tileHiddenHighlight,
            start = Offset(left + bevel * 0.5f, top + bevel * 0.5f),
            end = Offset(left + bevel * 0.5f, top + tileSize - bevel * 0.5f),
            strokeWidth = bevel
        )
        // Bottom & right shadow
        drawLine(
            color = palette.tileHiddenShadow,
            start = Offset(left + bevel * 0.5f, top + tileSize - bevel * 0.5f),
            end = Offset(left + tileSize, top + tileSize - bevel * 0.5f),
            strokeWidth = bevel
        )
        drawLine(
            color = palette.tileHiddenShadow,
            start = Offset(left + tileSize - bevel * 0.5f, top + bevel * 0.5f),
            end = Offset(left + tileSize - bevel * 0.5f, top + tileSize),
            strokeWidth = bevel
        )
    } else {
        // Modern tactile keycap bevel
        val gap = maxOf(0.8f, tileSize * 0.036f)
        val innerSize = tileSize - gap * 2f
        val radius = CornerRadius(maxOf(2f, tileSize * 0.15f))
        val depth = maxOf(1.5f, tileSize * 0.08f)

        drawRoundRect(
            color = palette.tileHiddenShadow,
            topLeft = Offset(left + gap, top + gap + depth * 0.35f),
            size = Size(innerSize, innerSize - depth * 0.35f),
            cornerRadius = radius
        )
        drawRoundRect(
            color = palette.tileHiddenFace,
            topLeft = Offset(left + gap, top + gap),
            size = Size(innerSize, innerSize - depth * 0.45f),
            cornerRadius = radius
        )
        drawLine(
            color = palette.tileHiddenHighlight.copy(alpha = 0.65f),
            start = Offset(left + gap + innerSize * 0.16f, top + gap + depth * 0.28f),
            end = Offset(left + gap + innerSize * 0.84f, top + gap + depth * 0.28f),
            strokeWidth = maxOf(1f, tileSize * 0.045f),
            cap = StrokeCap.Round
        )
    }

    when (cell.state) {
        CellState.FLAGGED -> drawFlagSymbol(left, top, tileSize, palette.flagColor, palette.flagPoleColor, flagPath)
        CellState.QUESTION -> {
            textPaint.color = palette.questionColor.toArgb()
            textPaint.textSize = tileSize * 0.56f
            val cx = left + tileSize * 0.5f
            val baselineY = top + tileSize * 0.5f - (textPaint.ascent() + textPaint.descent()) / 2f
            drawContext.canvas.nativeCanvas.drawText("?", cx, baselineY, textPaint)
        }
        else -> Unit
    }
}

private fun DrawScope.drawFlagSymbol(
    left: Float,
    top: Float,
    tileSize: Float,
    flagColor: Color,
    poleColor: Color,
    flagPath: Path
) {
    val cx = left + tileSize * 0.48f
    val topY = top + tileSize * 0.20f
    val bottomY = top + tileSize * 0.76f
    val poleStroke = maxOf(1.6f, tileSize * 0.07f)

    // Base pedestal
    drawLine(
        color = poleColor,
        start = Offset(left + tileSize * 0.30f, top + tileSize * 0.78f),
        end = Offset(left + tileSize * 0.70f, top + tileSize * 0.78f),
        strokeWidth = poleStroke * 1.15f,
        cap = StrokeCap.Round
    )
    // Pole
    drawLine(
        color = poleColor,
        start = Offset(cx, topY),
        end = Offset(cx, bottomY),
        strokeWidth = poleStroke,
        cap = StrokeCap.Round
    )
    // Triangular red pennant
    flagPath.reset()
    flagPath.moveTo(cx, topY)
    flagPath.lineTo(left + tileSize * 0.78f, top + tileSize * 0.35f)
    flagPath.lineTo(cx, top + tileSize * 0.52f)
    flagPath.close()
    drawPath(path = flagPath, color = flagColor)
}

private fun DrawScope.drawMineSymbol(
    left: Float,
    top: Float,
    tileSize: Float,
    bodyColor: Color,
    spikeColor: Color
) {
    val cx = left + tileSize * 0.5f
    val cy = top + tileSize * 0.5f
    val bodyRadius = tileSize * 0.22f
    val spikeOuter = tileSize * 0.34f
    val spikeStroke = maxOf(1.5f, tileSize * 0.068f)

    for (i in 0 until 4) {
        val angle = i * (PI / 4.0)
        val dx = cos(angle).toFloat() * spikeOuter
        val dy = sin(angle).toFloat() * spikeOuter
        drawLine(
            color = spikeColor,
            start = Offset(cx - dx, cy - dy),
            end = Offset(cx + dx, cy + dy),
            strokeWidth = spikeStroke,
            cap = StrokeCap.Round
        )
    }
    drawCircle(
        color = bodyColor,
        radius = bodyRadius,
        center = Offset(cx, cy)
    )
    // Specular glint
    drawCircle(
        color = Color.White.copy(alpha = 0.85f),
        radius = bodyRadius * 0.28f,
        center = Offset(cx - bodyRadius * 0.32f, cy - bodyRadius * 0.32f)
    )
}
