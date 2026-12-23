package com.dugoutrelief.wear

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dugoutrelief.core.Shown

/**
 * While the watch is dimmed: the count, a thin arc, and the inning. White on
 * black in outline, so few pixels are lit and none wear out. No corners: a tap
 * only wakes the watch.
 */
@Composable
fun DimmedScreen(shown: Shown) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val unit = maxWidth / 192
        val top = Modifier.align(Alignment.TopCenter)
        if (!shown.batting) {
            Canvas(Modifier.fillMaxSize()) {
                arc(Color.White, ARC_START, ARC_SWEEP * shown.fill, 2.dp.toPx())
            }
        }
        val up = shown.atBat
        Line(listOf(up?.name ?: shown.name), unit * 100, 14.sp, Color.White, top.offset(y = unit * 14))
        BigNumber(up?.number ?: shown.number, unit * 80, Color.White, top.offset(y = unit * 33), Stroke(3f))
        Line(
            when {
                shown.batting -> listOf("Batting")
                shown.atLimit -> listOf("At the limit")
                else -> shown.under.takeLast(1)
            },
            unit * 130,
            14.sp,
            Color.White,
            top.offset(y = unit * 116),
        )
        Line(
            listOf(if (shown.noSignal) "${shown.inning} · ${shown.status}" else shown.inning, shown.status),
            unit * 120,
            12.sp,
            Color.White,
            top.offset(
                y =
                    unit * 138,
            ),
        )
    }
}
