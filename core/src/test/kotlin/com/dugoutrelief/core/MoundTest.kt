package com.dugoutrelief.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MoundTest {
    private val relay = FakeRelay()
    private val store = MapStore()
    private val buzzes = mutableListOf<List<Long>>()
    private lateinit var mound: Mound
    private var later = 1L
    private val shown get() = mound.shown.value

    private fun TestScope.open() {
        mound = Mound(store, relay, backgroundScope, { testScheduler.currentTime + later }) { buzzes += it }
        mound.front(true)
        settle()
    }

    private fun TestScope.settle() = advanceTimeBy(300)

    private fun TestScope.linked() {
        open()
        relay.claim()
        settle()
    }

    private fun TestScope.says(
        no: Int,
        total: Number,
        limit: Int = 85,
        bands: String = "21:1,36:2,51:3,66:4",
        more: String = "",
    ) {
        val sport = if (bands.isEmpty()) "softball" else "baseball"
        relay.page(
            """{"live":true,"pitcherNo":$no,"inning":1,"total":$total,"uniform":"12","limit":$limit,"bands":"$bands","sport":"$sport"$more}""",
        )
        settle()
    }

    private fun TestScope.taps(vararg types: Pitch) {
        for (type in types) {
            mound.corner(type)
            settle()
        }
    }

    private fun words() = shown.sentences.first().let { listOf(it.first, it.second).filter(String::isNotEmpty).joinToString(" / ") }

    @Test
    fun `from no link to a limit, in words`() =
        runTest {
            mound = Mound(store, relay, backgroundScope, { 1 }) {}
            assertEquals("Getting a code", words())
            mound.front(true)
            settle()
            assertEquals("1234 5671 / in Dugout Relief Settings", words())
            assertEquals("Watch code", shown.status)
            assertEquals("Pitcher", shown.name)
            // It counts without a link.
            taps(Pitch.BALL)
            assertEquals("1", shown.number)
            relay.claim()
            settle()
            assertEquals("Open Dugout Relief / for limits", words())
            says(1, 18)
            assertEquals("3 to 1 rest day", words())
            assertEquals(listOf("18", "#12", "Up to date", "Inn 1"), listOf(shown.number, shown.name, shown.status, shown.inning))
            assertEquals(listOf("of 85"), shown.under)
            assertEquals(4, shown.notches.size)
            assertEquals(Tone.GO, shown.tone)
            relay.page("""{"live":false,"pitcherNo":1}""")
            settle()
            assertEquals("Start the game / in Dugout Relief", words())
        }

    @Test
    fun `every pitch is felt, and a rest day and the limit more`() =
        runTest {
            linked()
            says(1, 17)
            buzzes.clear()
            taps(Pitch.BALL)
            assertEquals(listOf(30L), buzzes.last())
            taps(Pitch.STRIKE)
            assertEquals("two to a rest day", Haptics.NEAR, buzzes.last())
            assertEquals(Tone.WARN, shown.tone)
            assertEquals("2 to 1 rest day", words())
            taps(Pitch.FOUL)
            assertEquals(listOf(60L), buzzes.last())
            taps(Pitch.BALL)
            assertEquals(Haptics.BAND, buzzes.last())
            assertEquals("Finish the batter / Still no rest day", words())
            assertEquals("Finish batter", shown.sentences.last().first)
            assertEquals(5, buzzes.size + 1)

            says(1, 82)
            taps(Pitch.STRIKE)
            assertEquals(Haptics.NEAR, buzzes.last())
            assertEquals("2 to the limit", words())
            taps(Pitch.BALL)
            assertFalse(shown.atLimit)
            taps(Pitch.BALL)
            assertEquals(Haptics.LIMIT, buzzes.last())
            assertTrue(shown.atLimit)
            assertEquals(Tone.LIMIT, shown.tone)
            assertEquals(1f, shown.fill)
            assertEquals("At the limit / Finish the batter", words())
            // Once more after 20 s, and no more.
            val felt = buzzes.size
            advanceTimeBy(19_000)
            assertEquals(felt, buzzes.size)
            advanceTimeBy(60_000)
            assertEquals(felt + 1, buzzes.size)
            assertEquals(Haptics.LIMIT, buzzes.last())
            // Past it, a tick: the alarm has been said.
            taps(Pitch.BALL)
            assertEquals(listOf(30L), buzzes.last())
            taps(Pitch.IN_PLAY)
            mound.dismiss()
            assertEquals("At the limit / Change pitchers", words())
        }

    @Test
    fun `a touch or an undo ends the limit's repeat`() =
        runTest {
            linked()
            says(1, 84)
            taps(Pitch.BALL)
            assertEquals(Haptics.LIMIT, buzzes.last())
            mound.undo()
            assertEquals(Haptics.UNDO, buzzes.last())
            assertFalse(shown.atLimit)
            val felt = buzzes.size
            advanceTimeBy(60_000)
            assertEquals(felt, buzzes.size)
        }

    @Test
    fun `softball innings`() =
        runTest {
            linked()
            says(1, 1, limit = 3, bands = "")
            assertEquals("2 innings left", words())
            assertEquals(listOf("of 3 innings"), shown.under)
            taps(Pitch.BALL)
            assertEquals("one inning from the limit", Haptics.NEAR, buzzes.last())
            assertEquals("1 inning left", words())
            taps(Pitch.BALL)
            assertEquals("the same inning", listOf(30L), buzzes.last())
            says(1, 2.3333, limit = 3, bands = "")
            assertEquals("At the limit / Finish the inning", words())
            assertTrue(shown.notches.isEmpty())
        }

    @Test
    fun `in play, then the same corner is an out, for a moment`() =
        runTest {
            open()
            taps(Pitch.IN_PLAY)
            assertEquals(Prompt.OUT, shown.prompt)
            taps(Pitch.IN_PLAY)
            assertEquals(1, shown.outs)
            assertEquals("the out isn't a pitch", "1", shown.number)
            assertNull(shown.prompt)
            // Another corner is the next pitch: safe.
            taps(Pitch.IN_PLAY, Pitch.BALL)
            assertEquals(listOf("3", 1, "1-0"), listOf(shown.number, shown.outs, shown.ballsStrikes))
            assertNull(shown.prompt)
            // No answer: safe, and the corner is In play again.
            taps(Pitch.IN_PLAY)
            advanceTimeBy(Mound.OUT_MS)
            assertNull(shown.prompt)
            taps(Pitch.IN_PLAY)
            assertEquals("5", shown.number)
            assertEquals(1, shown.outs)
        }

    @Test
    fun `three outs, our half, and back in the field`() =
        runTest {
            open()
            repeat(3) { taps(Pitch.STRIKE, Pitch.STRIKE, Pitch.STRIKE) }
            assertEquals(Prompt.INNING, shown.prompt)
            taps(Pitch.BALL)
            assertEquals("the corners wait for an answer", "9", shown.number)
            mound.dismiss()
            assertNull(shown.prompt)
            taps(Pitch.STRIKE, Pitch.STRIKE, Pitch.STRIKE)
            mound.accept()
            assertTrue(shown.batting)
            assertEquals("We're batting", words())
            taps(Pitch.BALL)
            assertEquals("12", shown.number)
            mound.takeField()
            assertFalse(shown.batting)
            assertEquals("Inn 2", shown.inning)
            assertEquals(0, shown.outs)
        }

    @Test
    fun `a corner lights for a moment`() =
        runTest {
            open()
            mound.corner(Pitch.FOUL)
            assertEquals(Pitch.FOUL, shown.lit)
            advanceTimeBy(Mound.LIT_MS + 1)
            assertNull(shown.lit)
        }

    @Test
    fun `undo to the start, then says so without a buzz`() =
        runTest {
            open()
            taps(Pitch.BALL)
            mound.undo()
            assertEquals("0", shown.number)
            val felt = buzzes.size
            mound.undo()
            assertEquals("Nothing to undo", shown.notice)
            assertEquals(felt, buzzes.size)
            advanceTimeBy(2001)
            assertNull(shown.notice)
        }

    @Test
    fun `no signal, how many wait, and for how long`() =
        runTest {
            linked()
            says(1, 10)
            taps(Pitch.BALL)
            relay.online = false
            settle()
            taps(Pitch.BALL, Pitch.BALL)
            assertEquals("No signal", shown.status)
            assertTrue(shown.noSignal)
            assertEquals(listOf("of 85 · 2 waiting", "of 85 · 2 waiting", "2 waiting"), shown.under)
            advanceTimeBy(5 * 60_000)
            assertEquals("of 85 · 2 waiting, last sent 4m ago", shown.under.first())
            assertEquals("2 waiting", shown.under.last())
            relay.online = true
            advanceTimeBy(31_000)
            assertEquals("Up to date", shown.status)
            assertEquals(listOf("of 85"), shown.under)
        }

    @Test
    fun `what the phone changed is said once`() =
        runTest {
            linked()
            says(1, 10)
            assertEquals("New pitcher", shown.notice)
            advanceTimeBy(2001)
            says(1, 20)
            assertEquals("New count", shown.notice)
            assertEquals(listOf(120L), buzzes.last())
            says(1, 85)
            assertEquals("a count that reaches the limit alarms", Haptics.LIMIT, buzzes.last())
            says(1, 20)
            // A pitch there is seen, not felt.
            advanceTimeBy(2001)
            says(1, 20, more = ""","play":"0/0/0/2/0"""")
            val felt = buzzes.size
            says(1, 21, more = ""","play":"0/1/0/2/0"""")
            assertEquals(felt, buzzes.size)
            assertNull(shown.notice)
            assertEquals("1-0", shown.ballsStrikes)
            says(1, 22, more = ""","play":"0/0/0/3/0"""")
            assertEquals("the third out there", Prompt.INNING, shown.prompt)
            says(1, 22, more = ""","play":"1/0/0/0/0"""")
            assertNull(shown.prompt)
            assertEquals("Batting", shown.notice)
            assertTrue(shown.batting)
        }

    @Test
    fun `a game that ended there closes here`() =
        runTest {
            linked()
            says(1, 10)
            relay.page("""{"live":false,"pitcherNo":1,"ended":true}""")
            settle()
            assertEquals(Prompt.ENDED, shown.prompt)
            assertEquals(Haptics.BAND, buzzes.last())
            mound.accept()
            assertEquals("Game closed", shown.notice)
            assertEquals("0", shown.number)
            assertNull(shown.prompt)
        }

    @Test
    fun `a game left for six hours asks about a new one`() =
        runTest {
            open()
            taps(Pitch.BALL)
            later += 5 * 3_600_000L
            mound.front(true)
            assertNull(shown.prompt)
            later += 3_600_000L
            open()
            assertEquals(Prompt.NEW_GAME, shown.prompt)
            mound.dismiss()
            assertEquals("1", shown.number)
            mound.front(true)
            mound.accept()
            assertEquals("0", shown.number)
            assertNull(shown.prompt)
        }

    @Test
    fun `short names, when Dugout Relief sends them`() =
        runTest {
            linked()
            says(1, 10, more = ""","names":"12=Hank"""")
            assertEquals("Hank", shown.name)
            says(1, 10)
            assertEquals("#12", shown.name)
        }
}
