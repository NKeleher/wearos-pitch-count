package com.dugoutrelief.wear

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dugoutrelief.core.Pitch
import kotlin.math.abs

/** What a tap on the Mound can land on. */
enum class Target(
    val pitch: Pitch?,
) {
    BALL(Pitch.BALL),
    STRIKE(Pitch.STRIKE),
    FOUL(Pitch.FOUL),
    IN_PLAY(Pitch.IN_PLAY),
    UNDO(null),
}

// A tap counts when it is deliberate: held this long, and barely moved.
private const val TAP_MIN_MS = 30 // a quick tap is 50 to 120 ms; shorter is a brush
private const val TAP_MAX_MS = 800
private val TAP_SLOP = 12.dp

/** Where the four corners meet, nothing counts: this far from the middle. */
private val DEAD = 12.dp

val UNDO_WIDTH = 72.dp
val UNDO_HEIGHT = 48.dp

/** The quarter of the screen [at] is in, or Undo at the bottom edge. */
fun targetAt(
    at: Offset,
    screen: Size,
    dp: (Dp) -> Float,
): Target? {
    val x = at.x - screen.width / 2
    val y = at.y - screen.height / 2
    return when {
        abs(x) <= dp(UNDO_WIDTH) / 2 && at.y >= screen.height - dp(UNDO_HEIGHT) -> Target.UNDO
        Offset(x, y).getDistance() < dp(DEAD) -> null
        y < 0 -> if (x < 0) Target.BALL else Target.STRIKE
        else -> if (x < 0) Target.FOUL else Target.IN_PLAY
    }
}

/** One finger, down and up again in place: [onTap] gets where it started. */
@Composable
fun Modifier.taps(onTap: (Target) -> Unit): Modifier {
    val tap by rememberUpdatedState(onTap)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            while (true) {
                val event = awaitPointerEvent()
                val finger = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                val moved = (finger.position - down.position).getDistance() > TAP_SLOP.toPx()
                // A second finger, a drag, or a swipe that something else took.
                if (event.changes.size > 1 || moved || finger.isConsumed) return@awaitEachGesture
                if (finger.changedToUp()) {
                    val held = finger.uptimeMillis - down.uptimeMillis
                    if (held in TAP_MIN_MS..TAP_MAX_MS) targetAt(down.position, size.toSize(), { it.toPx() })?.let(tap)
                    return@awaitEachGesture
                }
            }
        }
    }
}

private fun androidx.compose.ui.unit.IntSize.toSize() = Size(width.toFloat(), height.toFloat())
