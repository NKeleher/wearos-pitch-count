package com.dugoutrelief.wear

import androidx.compose.runtime.Composable
import androidx.wear.compose.foundation.AmbientMode
import com.dugoutrelief.core.Act
import com.dugoutrelief.core.AtBat
import com.dugoutrelief.core.Menu
import com.dugoutrelief.core.Pitch
import com.dugoutrelief.core.Prompt
import com.dugoutrelief.core.Row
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
        linked = true,
        batting = false,
        atBat = null,
        menu = null,
        prompt = null,
        notice = null,
        lit = null,
        awake = true,
        glance = null,
        changedAt = 0,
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
            late = true,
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
private fun ResetGame() = Show(playing.copy(prompt = Prompt.RESET))

@WatchPreviews
@Composable
private fun NewPitcher() = Show(playing.copy(prompt = Prompt.PITCHER))

@WatchPreviews
@Composable
private fun UnlinkPhone() = Show(playing.copy(prompt = Prompt.UNLINK))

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

private val batting =
    playing.copy(
        batting = true,
        outs = 0,
        ballsStrikes = "0-0",
        atBat = AtBat("Sam H.", "24", true, listOf(Sentence("On deck Hank", "In the hole #17"), Sentence("On deck Hank", "Then #17"))),
    )

@WatchPreviews
@Composable
private fun AtBatNow() = Show(batting)

@WatchPreviews
@Composable
private fun AtBatNoSignal() =
    Show(
        batting.copy(
            noSignal = true,
            status = "No signal",
            atBat =
                AtBat(
                    "Batter 11",
                    "11",
                    false,
                    listOf(Sentence("On deck batter 12", "In the hole #17"), Sentence("On deck batter 12", "Then #17")),
                ),
        ),
    )

private val menu =
    Menu(
        "Menu",
        listOf(
            Row(Act.TURN, "We're batting"),
            Row(Act.RUN, "They scored"),
            Row(Act.HIT_BY_PITCH, "Hit by pitch"),
            Row(Act.OUT, "Out, no pitch"),
            Row(Act.MINUS, "Take off 1 pitch"),
            Row(Act.PHONE, "Change pitcher on phone"),
            Row(Act.NEW, "New game"),
            Row(Act.UNLINK, "Unlink phone"),
        ),
    )

@WatchPreviews
@Composable
private fun MenuTop() = Show(playing.copy(menu = menu))

@WatchPreviews
@Composable
private fun MenuAtPitcher() = Show(limit.copy(menu = menu.copy(at = 5)))

@WatchPreviews
@Composable
private fun Pitchers() =
    Show(
        limit.copy(
            menu =
                Menu(
                    "New pitcher",
                    listOf(Row(Act.PICK, "Hank · 65 left"), Row(Act.PICK, "#4 · 63 left"), Row(Act.PHONE, "Others on phone")),
                ),
        ),
    )

// The widest each gets.
private fun Shown.timed(time: String = "105 min") =
    copy(
        status = "Us 12-10",
        score = "Us 12-10",
        time = time,
        under = listOf("${under.first()} · $time", time),
    )

@WatchPreviews
@Composable
private fun ScoreAndTime() = Show(playing.timed())

@WatchPreviews
@Composable
private fun SoftballHardStop() = Show(playing.copy(under = listOf("of 6 innings")).timed("Stop 15 min"))

@WatchPreviews
@Composable
private fun TimeAtTheLimit() = Show(limit.timed())

@WatchPreviews
@Composable
private fun TimeNoSignal() = Show(limit.timed().copy(noSignal = true, status = "No signal"))

@WatchPreviews
@Composable
private fun TimeWarning() = Show(playing.timed("15 min").copy(notice = "No new inning in 15 min", noticeShort = "No new in 15 min"))

@WatchPreviews
@Composable
private fun BattingScoreAndTime() = Show(playing.timed("Last inning · 15 min").copy(batting = true, outs = 0, ballsStrikes = "0-0"))

@WatchPreviews
@Composable
private fun AtBatScoreAndTime() = Show(batting.timed("Last inning · 15 min"))

@WatchPreviews
@Composable
private fun AtBatTimeNoSignal() = Show(batting.timed("Last inning").copy(noSignal = true, status = "No signal"))

@WatchPreviews
@Composable
private fun DimmedScoreAndTime() = Theme { DimmedScreen(playing.timed(), dimmed) }

@WatchPreviews
@Composable
private fun DimmedAtBatScoreAndTime() = Theme { DimmedScreen(batting.timed("Last inning · 15 min"), dimmed) }

@WatchPreviews
@Composable
private fun DimmedTimeAtTheLimit() = Theme { DimmedScreen(limit.timed("Last inning · 15 min"), dimmed) }

private val dimmed = AmbientMode.Ambient(isBurnInProtectionRequired = true, isLowBitAmbientSupported = false)

@WatchPreviews
@Composable
private fun Dimmed() = Theme { DimmedScreen(playing, dimmed) }

@WatchPreviews
@Composable
private fun DimmedAtBat() = Theme { DimmedScreen(batting.copy(noSignal = true, status = "No signal"), dimmed) }

@WatchPreviews
@Composable
private fun DimmedFewColors() =
    Theme {
        DimmedScreen(playing, AmbientMode.Ambient(isBurnInProtectionRequired = false, isLowBitAmbientSupported = true))
    }

@WatchPreviews
@Composable
private fun VibrationOff() = Show(playing.copy(status = "Vibration off"))
