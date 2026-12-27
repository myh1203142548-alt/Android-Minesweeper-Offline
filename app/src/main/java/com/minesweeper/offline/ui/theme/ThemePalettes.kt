package com.minesweeper.offline.ui.theme

import androidx.compose.ui.graphics.Color
import com.minesweeper.offline.model.BoardTheme

data class MinesweeperPalette(
    val theme: BoardTheme,
    val isDark: Boolean,
    val background: Color,
    val surfacePanel: Color,
    val surfaceCard: Color,
    val surfaceVariant: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val divider: Color,
    val accent: Color,
    val onAccent: Color,
    val ledBackground: Color,
    val ledBorder: Color,
    val ledDigit: Color,
    val ledLabel: Color,
    val boardFrameBg: Color,
    val boardFrameBorder: Color,
    val tileHiddenFace: Color,
    val tileHiddenHighlight: Color,
    val tileHiddenShadow: Color,
    val tilePressedFace: Color,
    val tileRevealedEven: Color,
    val tileRevealedOdd: Color,
    val tileGridLine: Color,
    val numberColors: List<Color>,
    val flagColor: Color,
    val flagPoleColor: Color,
    val questionColor: Color,
    val mineColor: Color,
    val mineSpikeColor: Color,
    val mineExplodedBg: Color,
    val wrongFlagBg: Color,
    val wrongFlagCross: Color,
    val hintSafeRing: Color,
    val hintMineRing: Color,
    val chordPreviewOverlay: Color,
    val faceCircleBg: Color,
    val faceBorder: Color,
    val faceFeature: Color
)

object ThemePalettes {

    val ClassicSlate = MinesweeperPalette(
        theme = BoardTheme.CLASSIC_SLATE,
        isDark = false,
        background = Color(0xFFEEF2F6),
        surfacePanel = Color(0xFFE2E8F0),
        surfaceCard = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFF1F5F9),
        textPrimary = Color(0xFF0F172A),
        textSecondary = Color(0xFF475569),
        divider = Color(0xFFCBD5E1),
        accent = Color(0xFF2563EB),
        onAccent = Color(0xFFFFFFFF),
        ledBackground = Color(0xFF0F172A),
        ledBorder = Color(0xFF334155),
        ledDigit = Color(0xFFFB7185),
        ledLabel = Color(0xFF94A3B8),
        boardFrameBg = Color(0xFFD5DEE8),
        boardFrameBorder = Color(0xFF94A3B8),
        tileHiddenFace = Color(0xFFCBD5E1),
        tileHiddenHighlight = Color(0xFFF8FAFC),
        tileHiddenShadow = Color(0xFF94A3B8),
        tilePressedFace = Color(0xFFE2E8F0),
        tileRevealedEven = Color(0xFFF8FAFC),
        tileRevealedOdd = Color(0xFFF1F5F9),
        tileGridLine = Color(0xFFCBD5E1),
        numberColors = listOf(
            Color.Transparent,
            Color(0xFF2563EB), // 1
            Color(0xFF15803D), // 2
            Color(0xFFDC2626), // 3
            Color(0xFF4338CA), // 4
            Color(0xFF991B1B), // 5
            Color(0xFF0F766E), // 6
            Color(0xFF1E293B), // 7
            Color(0xFF64748B)  // 8
        ),
        flagColor = Color(0xFFEF4444),
        flagPoleColor = Color(0xFF1E293B),
        questionColor = Color(0xFF475569),
        mineColor = Color(0xFF0F172A),
        mineSpikeColor = Color(0xFF1E293B),
        mineExplodedBg = Color(0xFFFCA5A5),
        wrongFlagBg = Color(0xFFFEE2E2),
        wrongFlagCross = Color(0xFFDC2626),
        hintSafeRing = Color(0xFF10B981),
        hintMineRing = Color(0xFFF97316),
        chordPreviewOverlay = Color(0x382563EB),
        faceCircleBg = Color(0xFFFACC15),
        faceBorder = Color(0xFF92400E),
        faceFeature = Color(0xFF1E293B)
    )

    val Retro95 = MinesweeperPalette(
        theme = BoardTheme.RETRO_95,
        isDark = false,
        background = Color(0xFFC0C0C0),
        surfacePanel = Color(0xFFC6C6C6),
        surfaceCard = Color(0xFFD9D9D9),
        surfaceVariant = Color(0xFFB3B3B3),
        textPrimary = Color(0xFF111111),
        textSecondary = Color(0xFF444444),
        divider = Color(0xFF808080),
        accent = Color(0xFF000080),
        onAccent = Color(0xFFFFFFFF),
        ledBackground = Color(0xFF050505),
        ledBorder = Color(0xFF7B7B7B),
        ledDigit = Color(0xFFFF2424),
        ledLabel = Color(0xFFA3A3A3),
        boardFrameBg = Color(0xFFB0B0B0),
        boardFrameBorder = Color(0xFF7B7B7B),
        tileHiddenFace = Color(0xFFC0C0C0),
        tileHiddenHighlight = Color(0xFFFFFFFF),
        tileHiddenShadow = Color(0xFF7B7B7B),
        tilePressedFace = Color(0xFFD4D4D4),
        tileRevealedEven = Color(0xFFD8D8D8),
        tileRevealedOdd = Color(0xFFD2D2D2),
        tileGridLine = Color(0xFF9A9A9A),
        numberColors = listOf(
            Color.Transparent,
            Color(0xFF0000FF), // 1
            Color(0xFF007B00), // 2
            Color(0xFFFF0000), // 3
            Color(0xFF00007B), // 4
            Color(0xFF7B0000), // 5
            Color(0xFF007B7B), // 6
            Color(0xFF000000), // 7
            Color(0xFF7B7B7B)  // 8
        ),
        flagColor = Color(0xFFE60000),
        flagPoleColor = Color(0xFF000000),
        questionColor = Color(0xFF111111),
        mineColor = Color(0xFF000000),
        mineSpikeColor = Color(0xFF1A1A1A),
        mineExplodedBg = Color(0xFFFF4D4D),
        wrongFlagBg = Color(0xFFFFCCCC),
        wrongFlagCross = Color(0xFFCC0000),
        hintSafeRing = Color(0xFF00A859),
        hintMineRing = Color(0xFFFF6600),
        chordPreviewOverlay = Color(0x38000080),
        faceCircleBg = Color(0xFFFFEB3B),
        faceBorder = Color(0xFF212121),
        faceFeature = Color(0xFF000000)
    )

    val MidnightDark = MinesweeperPalette(
        theme = BoardTheme.MIDNIGHT_DARK,
        isDark = true,
        background = Color(0xFF0B1120),
        surfacePanel = Color(0xFF162032),
        surfaceCard = Color(0xFF1E293B),
        surfaceVariant = Color(0xFF263349),
        textPrimary = Color(0xFFF1F5F9),
        textSecondary = Color(0xFF94A3B8),
        divider = Color(0xFF334155),
        accent = Color(0xFF38BDF8),
        onAccent = Color(0xFF082F49),
        ledBackground = Color(0xFF020617),
        ledBorder = Color(0xFF334155),
        ledDigit = Color(0xFFF43F5E),
        ledLabel = Color(0xFF64748B),
        boardFrameBg = Color(0xFF0F172A),
        boardFrameBorder = Color(0xFF334155),
        tileHiddenFace = Color(0xFF334155),
        tileHiddenHighlight = Color(0xFF475569),
        tileHiddenShadow = Color(0xFF1E293B),
        tilePressedFace = Color(0xFF243146),
        tileRevealedEven = Color(0xFF172133),
        tileRevealedOdd = Color(0xFF121A2A),
        tileGridLine = Color(0xFF263349),
        numberColors = listOf(
            Color.Transparent,
            Color(0xFF60A5FA), // 1
            Color(0xFF4ADE80), // 2
            Color(0xFFF87171), // 3
            Color(0xFFA78BFA), // 4
            Color(0xFFFB923C), // 5
            Color(0xFF2DD4BF), // 6
            Color(0xFFE2E8F0), // 7
            Color(0xFF94A3B8)  // 8
        ),
        flagColor = Color(0xFFF43F5E),
        flagPoleColor = Color(0xFFE2E8F0),
        questionColor = Color(0xFFCBD5E1),
        mineColor = Color(0xFFE2E8F0),
        mineSpikeColor = Color(0xFFCBD5E1),
        mineExplodedBg = Color(0xFF7F1D1D),
        wrongFlagBg = Color(0xFF450A0A),
        wrongFlagCross = Color(0xFFF87171),
        hintSafeRing = Color(0xFF34D399),
        hintMineRing = Color(0xFFFB923C),
        chordPreviewOverlay = Color(0x4038BDF8),
        faceCircleBg = Color(0xFFFACC15),
        faceBorder = Color(0xFF78350F),
        faceFeature = Color(0xFF0F172A)
    )

    fun fromTheme(theme: BoardTheme): MinesweeperPalette = when (theme) {
        BoardTheme.CLASSIC_SLATE -> ClassicSlate
        BoardTheme.RETRO_95 -> Retro95
        BoardTheme.MIDNIGHT_DARK -> MidnightDark
    }
}
