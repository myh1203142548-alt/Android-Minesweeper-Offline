package com.minesweeper.offline

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.viewmodel.compose.viewModel
import com.minesweeper.offline.ui.MinesweeperScreen
import com.minesweeper.offline.ui.theme.MinesweeperPalette
import com.minesweeper.offline.ui.theme.ThemePalettes
import com.minesweeper.offline.viewmodel.MinesweeperViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            var activePalette by remember { mutableStateOf(ThemePalettes.ClassicSlate) }
            val colorScheme = if (activePalette.isDark) {
                darkColorScheme(
                    primary = activePalette.accent,
                    background = activePalette.background,
                    surface = activePalette.surfaceCard,
                    onBackground = activePalette.textPrimary,
                    onSurface = activePalette.textPrimary
                )
            } else {
                lightColorScheme(
                    primary = activePalette.accent,
                    background = activePalette.background,
                    surface = activePalette.surfaceCard,
                    onBackground = activePalette.textPrimary,
                    onSurface = activePalette.textPrimary
                )
            }

            MaterialTheme(colorScheme = colorScheme) {
                val vm: MinesweeperViewModel = viewModel()
                MinesweeperScreen(
                    viewModel = vm,
                    onPaletteChanged = { palette ->
                        activePalette = palette
                        applySystemBars(palette)
                    }
                )
            }
        }
    }

    private fun applySystemBars(palette: MinesweeperPalette) {
        val bgArgb = palette.background.toArgb()
        val style = if (palette.isDark) {
            SystemBarStyle.dark(bgArgb)
        } else {
            SystemBarStyle.light(bgArgb, Color.DKGRAY)
        }
        enableEdgeToEdge(
            statusBarStyle = style,
            navigationBarStyle = style
        )
    }
}
