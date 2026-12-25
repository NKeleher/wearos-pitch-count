package com.dugoutrelief.wear

import android.graphics.Paint
import android.graphics.PaintFlagsDrawFilter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.TimeTextDefaults
import com.dugoutrelief.core.Shown

/** Clear of the edge: the watch shifts a dimmed screen a few pixels each minute, so none wear out. */
private val DIM_INSET = 6.dp

/**
 * While the watch is dimmed: the count, a thin arc, the inning, and the time.
 * Outlines on black, so few pixels are lit. No corners: a tap only wakes the
 * watch. Some screens have only a few colors when dimmed: plain white on those,
 * with hard edges.
 */
@Composable
fun DimmedScreen(
    shown: Shown,
    dimmed: AmbientMode.Ambient,
) {
    val fewColors = dimmed.isLowBitAmbientSupported
    val words = if (fewColors) Color.White else MaterialTheme.colorScheme.muted
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).then(if (fewColors) Modifier.hardEdges() else Modifier)) {
        val unit = maxWidth / 192
        val top = Modifier.align(Alignment.TopCenter)
        if (!shown.batting) {
            Canvas(Modifier.fillMaxSize()) {
                arc(words, ARC_START, ARC_SWEEP * shown.fill, 2.dp.toPx(), DIM_INSET)
            }
        }
        val up = shown.atBat
        val outline = Stroke(with(LocalDensity.current) { 1.5.dp.toPx() })
        Line(listOf(up?.name ?: shown.name), unit * 100, type.dimmed, words, top.offset(y = unit * 14))
        BigNumber(up?.number ?: shown.number, unit * 80, Color.White, top.offset(y = unit * 33), outline)
        Line(
            when {
                shown.batting -> listOf(listOfNotNull("Batting", shown.time).joinToString(" · "), shown.time ?: "Batting")
                shown.atLimit -> listOf("At the limit", "Limit").map { listOfNotNull(it, shown.timeShort).joinToString(" · ") }
                else -> shown.under.takeLast(1)
            },
            unit * 130,
            type.dimmed,
            words,
            top.offset(y = unit * 116),
        )
        Line(
            listOf(
                listOfNotNull(shown.inning, if (shown.noSignal) shown.status else shown.score).joinToString(" · "),
                if (shown.noSignal) shown.status else shown.inning,
            ),
            unit * 120,
            type.status,
            words,
            top.offset(y = unit * 136),
        )
        // This covers the watch face, so it has to tell the time too.
        val time = TimeTextDefaults.rememberTimeSource(TimeTextDefaults.timeFormat()).currentTime()
        Line(listOf(time), unit * 80, type.dimmed, words, top.offset(y = unit * 157))
    }
}

/** No smoothing: the grays it draws with aren't there on a screen of few colors. */
private fun Modifier.hardEdges() =
    drawWithContent {
        drawIntoCanvas { it.nativeCanvas.drawFilter = PaintFlagsDrawFilter(Paint.ANTI_ALIAS_FLAG, 0) }
        drawContent()
        drawIntoCanvas { it.nativeCanvas.drawFilter = null }
    }
