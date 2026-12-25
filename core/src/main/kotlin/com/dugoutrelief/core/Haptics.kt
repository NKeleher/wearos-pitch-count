package com.dugoutrelief.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Every pitch is felt, so the coach needn't look; warnings are longer and
 * replace any tick still playing. At the limit the pattern comes back once
 * after 20 s, until any touch says the coach has seen it.
 *
 * A pattern is in ms: on, off, on. [vibrate] stops the one before it.
 */
class Haptics(
    private val scope: CoroutineScope,
    private val vibrate: (List<Long>) -> Unit,
) {
    private var again: Job? = null

    fun buzz(pattern: List<Long>) = vibrate(pattern)

    fun tick(type: Pitch) =
        buzz(
            when (type) {
                Pitch.BALL -> listOf(30)
                Pitch.STRIKE -> listOf(30, 90, 30)
                Pitch.FOUL -> listOf(60)
                Pitch.IN_PLAY, Pitch.HIT_BY_PITCH -> listOf(120)
            },
        )

    fun limit() {
        buzz(LIMIT)
        acknowledge()
        again =
            scope.launch {
                delay(20_000)
                buzz(LIMIT)
            }
    }

    fun acknowledge() {
        again?.cancel()
    }

    companion object {
        val UNDO = listOf<Long>(30, 60, 30, 60, 30)
        val NEAR = listOf<Long>(80, 120, 80)
        val BAND = listOf<Long>(300, 150, 300)
        val TIME = listOf<Long>(100, 100, 100, 100, 400)
        val LIMIT = listOf<Long>(500, 200, 500, 200, 500)
    }
}
