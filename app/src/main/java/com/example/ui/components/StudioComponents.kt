package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.model.SubtitleStyle
import com.example.ui.strings.UiStrings

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Keeps the device screen permanently awake while [enabled] is true
 * (e.g., during Studio video playback or active Web Browser watching),
 * cleanly clearing the flag on dispose or disable.
 */
@Composable
fun KeepScreenOnEffect(enabled: Boolean) {
    val context = LocalContext.current
    DisposableEffect(context, enabled) {
        val window = context.findActivity()?.window
        if (enabled) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}

fun studioGlassBorder(): BorderStroke = BorderStroke(
    width = 1.dp,
    brush = Brush.linearGradient(
        listOf(
            Color(0xFFF59E0B).copy(alpha = 0.35f),
            Color(0xFF334155).copy(alpha = 0.55f),
            Color(0xFF22D3EE).copy(alpha = 0.35f)
        )
    )
)

/**
 * Computes the clamped [0.05f .. 0.92f] vertical fraction when a user long-presses
 * and drags live subtitles up or down inside a video or browser viewport.
 */
fun computeSubtitleDragFraction(
    currentFraction: Float,
    positionTop: Boolean,
    dragDeltaY: Float,
    containerHeightPx: Float
): Float {
    val safeHeight = containerHeightPx.coerceAtLeast(180f)
    val startFraction = if (currentFraction in 0.04f..0.94f) {
        currentFraction
    } else if (positionTop) {
        0.10f
    } else {
        0.84f
    }
    return (startFraction + dragDeltaY / safeHeight).coerceIn(0.05f, 0.92f)
}

@Composable
fun SubtitlePresetChips(
    style: SubtitleStyle,
    strings: UiStrings,
    onStyleChange: (SubtitleStyle) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val cinemaYellow = Color(0xFFFDE047).toArgb()
        val cyan = Color(0xFF22D3EE).toArgb()
        val white = Color.White.toArgb()

        FilterChip(
            selected = style.textColorArgb == cinemaYellow && style.backgroundAlpha >= 0.7f,
            onClick = {
                onStyleChange(
                    style.copy(
                        textColorArgb = cinemaYellow,
                        backgroundColorArgb = Color.Black.toArgb(),
                        backgroundAlpha = 0.78f,
                        boldShadow = true
                    )
                )
            },
            label = { Text(strings.presetCinemaGold, maxLines = 1) }
        )

        FilterChip(
            selected = style.textColorArgb == white && style.backgroundAlpha >= 0.7f,
            onClick = {
                onStyleChange(
                    style.copy(
                        textColorArgb = white,
                        backgroundColorArgb = Color.Black.toArgb(),
                        backgroundAlpha = 0.80f,
                        boldShadow = true
                    )
                )
            },
            label = { Text(strings.presetNetflix, maxLines = 1) }
        )

        FilterChip(
            selected = style.textColorArgb == cyan,
            onClick = {
                onStyleChange(
                    style.copy(
                        textColorArgb = cyan,
                        backgroundColorArgb = Color(0xFF061322).toArgb(),
                        backgroundAlpha = 0.76f,
                        boldShadow = true
                    )
                )
            },
            label = { Text(strings.presetNeon, maxLines = 1) }
        )

        FilterChip(
            selected = style.backgroundAlpha < 0.35f,
            onClick = {
                onStyleChange(
                    style.copy(
                        textColorArgb = white,
                        backgroundColorArgb = Color.Black.toArgb(),
                        backgroundAlpha = 0.25f,
                        boldShadow = true
                    )
                )
            },
            label = { Text(strings.presetMinimal, maxLines = 1) }
        )
    }
}
