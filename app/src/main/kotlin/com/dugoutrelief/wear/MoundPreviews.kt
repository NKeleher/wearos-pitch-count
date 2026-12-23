package com.dugoutrelief.wear

import androidx.compose.runtime.Composable
import com.dugoutrelief.core.Pitch
import com.dugoutrelief.core.Prompt
import com.dugoutrelief.core.Sentence
import com.dugoutrelief.core.Shown
import com.dugoutrelief.core.Tone

// Every state of the Mound: `just shots` draws them all.

internal val playing =
    Shown(
        name = "#12",
        number = "18",
        ballsStrikes = "1-2",
        outs = 1,
        fill = 18f / 85,
        notches = listOf(21f, 36f, 51f, 66f).map { it / 85 },
        tone = Tone.GO,
        atLimit = false,
        under = listOf("of 85"),
        sentences = listOf(Sentence("3 to 1 rest day")),
        inning = "Inn 3",
        status = "Up to date",
        noSignal = false,
        batting = false,
        prompt = null,
        notice = null,
        lit = null,
    )

private val limit =
    playing.copy(
        number = "85",
        fill = 1f,
        tone = Tone.LIMIT,
        atLimit = true,
        sentences = listOf(Sentence("At the limit", "Finish the batter"), Sentence("At the limit", "Finish batter")),
    )

@Composable
private fun Show(shown: Shown) = Theme { MoundScreen(shown, MoundActions()) }

@WatchPreviews
@Composable
private fun Playing() = Show(playing)

@WatchPreviews
@Composable
private fun CodeToLink() =
    Show(
        playing.copy(
            name = "Pitcher",
            number = "0",
            ballsStrikes = "0-0",
            outs = 0,
            fill = 0f,
            notches = emptyList(),
            under = listOf(""),
            sentences = listOf(Sentence("1234 5678", "in Dugout Relief Settings"), Sentence("1234 5678", "in Dugout Settings")),
            inning = "Inn 1",
            status = "Watch code",
        ),
    )

@WatchPreviews
@Composable
private fun FinishTheBatter() =
    Show(
        playing.copy(
            name = "Sam H.",
            number = "37",
            fill = 37f / 85,
            tone = Tone.WARN,
            sentences = listOf(Sentence("Finish the batter", "Still 1 rest day"), Sentence("Finish batter", "Still 1 rest day")),
        ),
    )

@WatchPreviews
@Composable
private fun AtTheLimit() = Show(limit)

@WatchPreviews
@Composable
private fun NoSignal() =
    Show(
        limit.copy(
            number = "104",
            status = "No signal",
            noSignal = true,
            under = listOf("of 85 · 12 waiting, last sent 14m ago", "12 waiting, 14m ago", "of 85 · 12 waiting", "12 waiting"),
        ),
    )

@WatchPreviews
@Composable
private fun StrikeCounted() = Show(playing.copy(lit = Pitch.STRIKE))

@WatchPreviews
@Composable
private fun OutOnThePlay() = Show(playing.copy(prompt = Prompt.OUT))

@WatchPreviews
@Composable
private fun ThreeOuts() = Show(playing.copy(prompt = Prompt.INNING, outs = 3, ballsStrikes = "0-0"))

@WatchPreviews
@Composable
private fun NewGame() = Show(playing.copy(prompt = Prompt.NEW_GAME))

@WatchPreviews
@Composable
private fun GameEnded() = Show(limit.copy(prompt = Prompt.ENDED))

@WatchPreviews
@Composable
private fun Batting() = Show(playing.copy(batting = true, outs = 0, ballsStrikes = "0-0"))

@WatchPreviews
@Composable
private fun Notice() = Show(playing.copy(notice = "Nothing to undo"))

@WatchPreviews
@Composable
private fun Softball() =
    Show(
        playing.copy(
            number = "4",
            fill = 4f / 6,
            notches = emptyList(),
            under = listOf("of 6 innings"),
            sentences = listOf(Sentence("2 innings left")),
        ),
    )
