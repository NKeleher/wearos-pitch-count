package com.dugoutrelief.wear

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import com.dugoutrelief.core.Pitch
import com.dugoutrelief.core.Prompt
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What a finger on the Mound does. The screen is a small round watch: 192 dp, two pixels each. */
@RunWith(RobolectricTestRunner::class)
class TouchTest {
    @get:Rule
    val compose = createComposeRule()

    private val did = mutableListOf<Any>()
    private val shown = mutableStateOf(playing)

    @Before
    fun show() =
        compose.setContent {
            Theme {
                MoundScreen(
                    shown.value,
                    MoundActions(did::add, { did += "undo" }, { did += "accept" }, { did += "not yet" }, {
                        did +=
                            "field"
                    }),
                )
            }
        }

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        compose.onRoot().performTouchInput(block)
        compose.waitForIdle()
    }

    /** At [x], [y] in dp, for [ms]. */
    private fun tap(
        x: Int,
        y: Int,
        ms: Long = 80,
    ) = touch {
        down(Offset(x * 2f, y * 2f))
        advanceEventTime(ms)
        up()
    }

    private fun expect(vararg what: Any) {
        assertEquals(what.toList(), did)
        did.clear()
    }

    @Test
    fun `each corner is its pitch, from the edge to near the middle`() {
        tap(40, 40)
        tap(150, 40)
        tap(30, 130)
        tap(160, 130)
        expect(Pitch.BALL, Pitch.STRIKE, Pitch.FOUL, Pitch.IN_PLAY)
        tap(85, 80)
        tap(107, 80)
        tap(85, 112)
        tap(107, 112)
        expect(Pitch.BALL, Pitch.STRIKE, Pitch.FOUL, Pitch.IN_PLAY)
        tap(97, 97)
        expect()
        tap(96, 180)
        tap(70, 150)
        expect("undo", "undo")
    }

    @Test
    fun `brushes, long presses, drags and two fingers don't count`() {
        tap(40, 40, ms = 10)
        tap(40, 40, ms = 1000)
        touch {
            down(Offset(80f, 80f))
            moveBy(Offset(30f, 0f))
            advanceEventTime(50)
            up()
        }
        touch {
            down(0, Offset(80f, 80f))
            down(1, Offset(300f, 80f))
            advanceEventTime(50)
            up(0)
            up(1)
        }
        expect()
        // A shaky finger is still a tap, and counts where it started.
        touch {
            down(Offset(186f, 80f))
            moveBy(Offset(12f, 0f))
            advanceEventTime(50)
            up()
        }
        expect(Pitch.BALL)
        // The next one counts as usual.
        tap(150, 40)
        expect(Pitch.STRIKE)
    }

    @Test
    fun `fast taps all count`() {
        repeat(5) { tap(40, 40, ms = 35) }
        expect(Pitch.BALL, Pitch.BALL, Pitch.BALL, Pitch.BALL, Pitch.BALL)
    }

    @Test
    fun `under a prompt only its button works, and a swipe right is not yet`() {
        shown.value = playing.copy(prompt = Prompt.INNING)
        tap(40, 40)
        expect()
        compose.onNodeWithText("We're batting").performClick()
        expect("accept")
        touch {
            down(Offset(20f, 100f))
            repeat(10) { moveBy(Offset(34f, 0f)) }
            up()
        }
        expect("not yet")
    }

    @Test
    fun `while Out waits, every corner still counts`() {
        shown.value = playing.copy(prompt = Prompt.OUT)
        tap(160, 130)
        tap(40, 40)
        expect(Pitch.IN_PLAY, Pitch.BALL)
    }

    @Test
    fun `at bat no corner counts`() {
        shown.value = playing.copy(batting = true)
        tap(40, 40)
        tap(150, 40)
        expect()
        compose.onNodeWithText("Take the field").performClick()
        expect("field")
    }

    @Test
    fun `TalkBack can press each corner and Undo`() {
        for (label in listOf("Ball", "Strike", "Foul", "In play", "Undo")) {
            compose.onNodeWithContentDescription(label).performSemanticsAction(SemanticsActions.OnClick)
        }
        expect(Pitch.BALL, Pitch.STRIKE, Pitch.FOUL, Pitch.IN_PLAY, "undo")
        shown.value = playing.copy(prompt = Prompt.OUT)
        compose.onNodeWithContentDescription("Out").performSemanticsAction(SemanticsActions.OnClick)
        expect(Pitch.IN_PLAY)
    }

    @Test
    fun `the corners grow with the screen`() {
        fun at(
            x: Float,
            y: Float,
        ) = targetAt(Offset(x, y), Size(454f, 454f)) { it.value * 2 }
        assertEquals(
            listOf(Target.BALL, Target.IN_PLAY, Target.UNDO, null),
            listOf(at(200f, 200f), at(260f, 260f), at(227f, 400f), at(230f, 230f)),
        )
    }
}
