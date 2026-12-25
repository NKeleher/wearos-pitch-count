package com.dugoutrelief.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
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

    private fun said(field: String) =
        relay.posts
            .last()[field]!!
            .jsonPrimitive.content

    private fun rows() = shown.menu!!.rows.map(Row::label)

    private fun TestScope.choose(label: String) {
        if (shown.menu == null) mound.openMenu()
        mound.choose(shown.menu!!.rows.single { it.label == label })
        settle()
    }

    private val order = ""","play":"1/0/0/0/0","order":"7,,4""""

    @Test
    fun `at bat, who's up and who's next`() =
        runTest {
            linked()
            says(1, 10, more = order)
            advanceTimeBy(2001)
            val felt = buzzes.size
            assertEquals(
                AtBat("At bat", "7", true, listOf(Sentence("On deck batter 2", "In the hole #4"), Sentence("On deck batter 2", "Then #4"))),
                shown.atBat,
            )
            mound.step(1)
            assertEquals(listOf("Batter 2", "2", false), shown.atBat!!.let { listOf(it.name, it.number, it.uniform) })
            mound.step(-1)
            mound.step(-1)
            assertEquals("4", shown.atBat!!.number)
            assertEquals("no buzz: it would feel like a pitch", felt, buzzes.size)
            settle()
            assertTrue(said("play"), said("play").startsWith("1/0/0/0/2"))
            mound.takeField()
            assertNull(shown.atBat)
            mound.step(1)
            assertEquals("10", shown.number)
        }

    @Test
    fun `names at bat, and an order of two`() =
        runTest {
            linked()
            says(1, 10, more = ""","play":"1/0/0/0/0","order":"7,","names":"7=Hank;@2=Ava"""")
            assertEquals(AtBat("Hank", "7", true, listOf(Sentence("On deck Ava"))), shown.atBat)
        }

    @Test
    fun `the menu with no link`() =
        runTest {
            open()
            mound.openMenu()
            assertEquals(
                listOf("We're batting", "They scored", "Hit by pitch", "Out, no pitch", "Take off 1 pitch", "New pitcher", "New game"),
                rows(),
            )
            taps(Pitch.BALL)
            assertEquals("the corners are under it", "0", shown.number)
            choose("Take off 1 pitch")
            assertEquals("Count is 0", shown.notice)
            assertNull(shown.menu)
            choose("Hit by pitch")
            assertEquals(listOf(120L), buzzes.last())
            assertEquals("1", shown.number)
            choose("Out, no pitch")
            assertEquals(listOf("1", 1), listOf(shown.number, shown.outs))
            choose("Take off 1 pitch")
            assertEquals("0", shown.number)
            taps(Pitch.BALL)
            choose("New pitcher")
            assertEquals(Prompt.PITCHER, shown.prompt)
            assertEquals("asked first", "1", shown.number)
            mound.accept()
            assertEquals(listOf("0", "New pitcher"), listOf(shown.number, shown.name))
            choose("Reset game")
            mound.accept()
            assertEquals(0, shown.outs)
            assertEquals("Nothing sent", shown.notice)
            choose("New game")
            assertEquals(Prompt.NEW_GAME, shown.prompt)
        }

    @Test
    fun `runs from the menu, said and not felt`() =
        runTest {
            linked()
            says(1, 10)
            assertNull(shown.score)
            buzzes.clear()
            choose("They scored")
            assertEquals(listOf("Us 0-1", "Us 0-1"), listOf(shown.notice, shown.status))
            choose("We're batting")
            choose("We scored")
            assertEquals("Us 1-1", shown.score)
            assertTrue(buzzes.isEmpty())
            choose("Undo")
            assertEquals("Us 0-1", shown.score)
            assertEquals("0-1", relay.posts.last()("score"))
            relay.online = false
            settle()
            assertEquals("trouble comes first", "No signal", shown.status)
        }

    @Test
    fun `the time left, and a buzz as a limit comes near, with no signal too`() =
        runTest {
            linked()
            // No new inning in 20 minutes, the hard stop in 35.
            says(1, 10, more = ""","noNew":1200,"stop":2100,"warnAt":"15,5"""")
            assertEquals("20 min", shown.time)
            assertEquals("of 85 · 20 min", shown.under.first())
            assertEquals("20 min", shown.under.last())
            assertFalse(shown.late)
            relay.online = false
            buzzes.clear()

            // What it says at each buzz.
            fun TestScope.said(minutes: Int): List<String> {
                val out = mutableListOf<String>()
                repeat(minutes * 60) {
                    val felt = buzzes.size
                    advanceTimeBy(1000)
                    if (buzzes.size > felt) out += "${shown.notice}"
                }
                return out
            }
            assertEquals(listOf("No new inning in 15 min"), said(8))
            assertEquals(listOf(Haptics.TIME), buzzes)
            assertTrue(shown.noSignal)
            assertNull("gone with the notice", shown.noticeShort)
            assertFalse("nothing waits to be sent", shown.late)
            taps(Pitch.BALL)
            assertTrue(shown.late)
            assertTrue("what waits comes before the time", shown.under.none { "min" in it })

            // Closed, it doesn't look, and what passed isn't news.
            buzzes.clear()
            mound.front(false)
            assertEquals(emptyList<String>(), said(8))
            mound.front(true)
            assertEquals(emptyList<String>(), said(2))
            assertEquals(listOf("No new inning"), said(3))
            assertEquals("Last inning · 15 min", shown.time)
            assertEquals(listOf("Last inning · 15 min", "Last · 15 min"), shown.game)
        }

    @Test
    fun `dimmed, a time limit still buzzes, once`() =
        runTest {
            // The app asleep between the watch's ticks: only they look.
            var time = 0L
            mound = Mound(store, relay, backgroundScope, { time }) { buzzes += it }
            mound.front(true)
            settle()
            relay.claim()
            settle()
            says(1, 10, more = ""","noNew":1200,"warnAt":"15"""")
            mound.dimmed(true)
            buzzes.clear()
            time = 4 * 60_000L
            mound.tick()
            assertTrue(buzzes.isEmpty())
            assertEquals("16 min", shown.time)
            time += 61_000
            repeat(2) { mound.tick() }
            assertEquals(listOf(Haptics.TIME), buzzes)
            assertEquals("15 min", shown.time)
        }

    @Test
    fun `batting by mistake is undone from the menu`() =
        runTest {
            open()
            taps(Pitch.BALL)
            choose("Out, no pitch")
            choose("We're batting")
            assertTrue(shown.batting)
            mound.openMenu()
            assertEquals(listOf("Take the field", "We scored", "Undo"), rows().take(3))
            choose("Undo")
            assertFalse(shown.batting)
            assertEquals(listOf("Inn 1", 1, "1"), listOf(shown.inning, shown.outs, shown.number))
        }

    @Test
    fun `picking a pitcher, and taking the pick back`() =
        runTest {
            linked()
            says(1, 84, more = ""","arms":"7/85/20/21:1,36:2;4/75/12/","names":"4=Ava"""")
            taps(Pitch.IN_PLAY)
            mound.dismiss()
            assertEquals("At the limit / Change pitchers", words())
            mound.openMenu()
            assertEquals("New pitcher", shown.menu!!.let { it.rows[it.at].label })
            choose("New pitcher")
            assertEquals("New pitcher", shown.menu!!.title)
            assertEquals(listOf("#7 · 65 left", "Ava · 63 left", "Others on phone"), rows())
            choose("Ava · 63 left")
            assertEquals("Ava pitching", shown.notice)
            assertEquals(listOf("12", "Ava"), listOf(shown.number, shown.name))
            assertEquals("2/4/85/1", said("changes"))
            mound.undo()
            settle()
            assertEquals("Back to #12", shown.notice)
            assertEquals("85", shown.number)
            // The rest come in on the phone.
            mound.openMenu()
            choose("New pitcher")
            choose("Others on phone")
            assertEquals("Change on phone", shown.notice)
        }

    @Test
    fun `a list that changed while it was open picks no one`() =
        runTest {
            linked()
            says(1, 10, more = ""","arms":"7/85/20/;4/75/12/"""")
            choose("New pitcher")
            val row = shown.menu!!.rows.first()
            says(1, 10, more = ""","arms":"4/75/12/"""")
            mound.choose(row)
            assertEquals(listOf("#4 · 63 left", "Others on phone"), rows())
            assertEquals("10", shown.number)
            says(1, 10)
            mound.choose(shown.menu!!.rows.first())
            assertNull(shown.menu)
            assertEquals("Change on phone", shown.notice)
        }

    @Test
    fun `no one to pick is the phone's to change`() =
        runTest {
            linked()
            says(1, 10)
            mound.openMenu()
            assertEquals(listOf("Change pitcher on phone", "New game", "Unlink phone"), rows().takeLast(3))
            choose("Change pitcher on phone")
            assertEquals("Change on phone", shown.notice)
        }

    @Test
    fun `reset with no signal sends nothing, and unlinking asks first`() =
        runTest {
            linked()
            says(1, 10)
            relay.online = false
            taps(Pitch.BALL)
            advanceTimeBy(11_000)
            mound.openMenu()
            assertTrue("Reset game" in rows())
            choose("Reset game")
            assertEquals(Prompt.RESET, shown.prompt)
            mound.accept()
            assertEquals("0", shown.number)
            relay.online = true
            advanceTimeBy(31_000)
            choose("Unlink phone")
            assertEquals(Prompt.UNLINK, shown.prompt)
            mound.dismiss()
            choose("Unlink phone")
            mound.accept()
            settle()
            assertEquals("Watch code", shown.status)
        }

    @Test
    fun `softball has no pitch to take off, and innings to give`() =
        runTest {
            linked()
            says(1, 1, limit = 3, bands = "", more = ""","arms":"7/3/2/;4/3/1/;9/0/0/"""")
            mound.openMenu()
            assertFalse("Take off 1 pitch" in rows())
            choose("New pitcher")
            assertEquals(listOf("#7 · 1 inning", "#4 · 2 innings", "#9"), rows().dropLast(1))
        }

    @Test
    fun `the phone's news closes the menu, but not for a pitch`() =
        runTest {
            linked()
            says(1, 10, more = ""","play":"0/0/0/2/0"""")
            mound.openMenu()
            says(1, 11, more = ""","play":"0/1/0/2/0"""")
            assertEquals("Menu", shown.menu?.title)
            says(1, 11, more = ""","play":"1/0/0/0/0"""")
            assertNull(shown.menu)
            mound.openMenu()
            relay.page("""{"live":false,"pitcherNo":1,"ended":true}""")
            settle()
            assertNull(shown.menu)
            assertEquals(Prompt.ENDED, shown.prompt)
            mound.dismiss()
            // Nor is it there on coming back.
            mound.openMenu()
            mound.front(false)
            assertNull(shown.menu)
        }

    @Test
    fun `the screen stays on while fielding, for a minute`() =
        runTest {
            open()
            assertTrue(shown.awake)
            advanceTimeBy(40_000)
            taps(Pitch.BALL)
            advanceTimeBy(40_000)
            assertTrue("since the last pitch", shown.awake)
            advanceTimeBy(21_000)
            assertFalse(shown.awake)
            taps(Pitch.BALL)
            assertTrue(shown.awake)
            choose("We're batting")
            assertFalse(shown.awake)
            mound.takeField()
            assertTrue(shown.awake)
        }

    @Test
    fun `dimmed, it asks once a minute, and still sends`() =
        runTest {
            linked()
            says(1, 10)
            mound.openMenu()
            mound.dimmed(true)
            assertNull(shown.menu)
            settle()
            val asked = relay.asked.size
            advanceTimeBy(5 * 60_000)
            assertEquals("no waiting on the relay", asked, relay.asked.size)
            says(1, 20)
            assertEquals("10", shown.number)
            mound.tick()
            settle()
            assertEquals("20", shown.number)
            assertEquals(asked + 1, relay.asked.size)
            mound.dimmed(false)
            assertTrue(shown.awake)
            settle()
            says(1, 30)
            assertEquals("30", shown.number)
        }

    @Test
    fun `the watch face gets numbers, never names`() =
        runTest {
            linked()
            assertNull(shown.glance)
            taps(Pitch.BALL)
            assertEquals("1 pitch", shown.glance)
            says(1, 18, more = ""","names":"12=Hank"""")
            assertEquals("#12: 18 of 85", shown.glance)
            choose("New game")
            mound.accept()
            assertNull(shown.glance)
            says(2, 2, limit = 6, bands = "")
            assertEquals("#12: 2 of 6 innings", shown.glance)
        }

    @Test
    fun `opened 6 hours after the last pitch, it asks for a new game`() =
        runTest {
            var time = 1L
            mound = Mound(store, relay, backgroundScope, { time }) {}
            mound.front(true)
            taps(Pitch.BALL)
            mound.front(false)
            time += 6 * 60 * 60 * 1000L
            mound.front(true)
            assertNull(shown.prompt)
            mound.front(false)
            time += 1
            mound.front(true)
            assertEquals(Prompt.NEW_GAME, shown.prompt)
            mound.accept()
            assertEquals("0", shown.number)
        }

    @Test
    fun `no vibration is said, unless there's trouble`() =
        runTest {
            linked()
            says(1, 10)
            mound.muted(true)
            assertEquals("Vibration off", shown.status)
            relay.online = false
            settle()
            assertEquals("No signal", shown.status)
            mound.muted(false)
            relay.online = true
            advanceTimeBy(31_000)
            assertEquals("Up to date", shown.status)
        }

    @Test
    fun `Out and notices wait longer for a coach who needs it`() =
        runTest {
            mound = Mound(store, relay, backgroundScope, { 1 }, { it * 4 }) {}
            mound.front(true)
            taps(Pitch.IN_PLAY)
            assertEquals(10_000L, shown.outMs)
            advanceTimeBy(9_000)
            assertEquals(Prompt.OUT, shown.prompt)
            advanceTimeBy(1_000)
            assertNull(shown.prompt)
            repeat(2) { mound.undo() }
            assertEquals("Nothing to undo", shown.notice)
            advanceTimeBy(7_900)
            assertEquals("Nothing to undo", shown.notice)
            advanceTimeBy(200)
            assertNull(shown.notice)
        }
}
