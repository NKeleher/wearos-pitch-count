package com.dugoutrelief.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules tests of pebble-pitch-count's tests/watch.test.js. */
class GameTest {
    private val store = MapStore()
    private var game = Game(store) { 1 }

    private fun restart() {
        game = Game(store) { 1 }
    }

    private fun up() = game.batters[game.play.up]

    private fun now() = game.atBat() to game.inning()

    @Test
    fun `a run alone is a game under way, and theirs says we fielded`() {
        game.newGame(true)
        assertFalse(game.inProgress())
        game.run()
        assertTrue(game.inProgress())
        game.endFielding()
        game.takeField()
        assertEquals(2, game.play.inning)

        // Taken back, we're batting first: inning 1 is next.
        game.newGame(true)
        game.run()
        game.undo()
        game.endFielding()
        game.takeField()
        assertEquals(1, game.play.inning)
    }

    @Test
    fun `runs for whoever is at bat, undone, kept through a pick, and from Dugout Relief`() {
        game.newGame(true)
        assertEquals("0-0", game.score())
        game.run()
        assertEquals("in the field: theirs", "0-1", game.score())
        game.pitch(Pitch.BALL)
        game.endFielding()
        game.run()
        assertEquals("at bat: ours", "1-1", game.score())
        game.undo()
        assertEquals("0-1", game.score())

        // A run since a pick stays when the pick is taken back.
        game.pickPitcher("7/85/0/21:1,36:2")
        game.adoptScore("0-1") // our own, back again: the pick can still be taken back
        assertTrue(game.takeBackPick())
        assertEquals("0-1", game.score())
        restart()
        assertEquals("0-1", game.score())

        // Dugout Relief's: ours from before can't be undone back over it.
        game.run()
        game.adoptScore("12-10")
        assertEquals("12-10", game.score())
        assertFalse(game.undo())
        game.adoptScore("99-10")
        game.takeField()
        game.endFielding()
        game.run()
        assertEquals("two digits, as the relay takes", "99-10", game.score())
        game.newGame(true)
        assertEquals("0-0", game.score())
    }

    @Test
    fun `a game saved before there was a score still opens`() {
        game.newGame(true)
        repeat(3) { game.pitch(Pitch.BALL) }
        store["game"] = store["game"]!!.replace(Regex(",\"us\":0,\"them\":0"), "")
        assertFalse("them" in store["game"]!!)
        restart()
        assertEquals(3 to "0-0", game.play.count to game.score())
    }

    // The same cases as Pebble's, and as Dugout Relief's scripts/check-game-clock.mjs.
    @Test
    fun `one time limit at a time, each warning once`() {
        val start = 1_800_000_000L

        fun at(min: Int) = (start + min * 60) * 1000

        fun limits(
            noNew: Int?,
            stop: Int?,
            vararg warn: Int,
        ) = "${noNew?.let { start + it * 60 } ?: ""},${stop?.let { start + it * 60 } ?: ""},${warn.joinToString(",")}"

        fun said(l: String) = (1..130).mapNotNull { m -> timeLeft(l, at(m - 1), at(m))?.due?.firstOrNull()?.let { "$m: $it" } }
        val both = limits(105, 120, 30, 15, 5)
        assertEquals(
            listOf(
                "75: No new inning in 30 min",
                "90: No new inning in 15 min",
                "100: No new inning in 5 min",
                "105: No new inning",
                "115: Hard stop in 5 min",
                "120: Time's up",
            ),
            said(both),
        )
        assertEquals(listOf("50: Hard stop in 10 min", "60: Time's up"), said(limits(null, 60, 10)))
        assertEquals("no warnings ticked", listOf("20: No new inning"), said(limits(20, null)))
        assertEquals(emptyList<String>(), said(""))
        assertEquals("two missed: said as of now", "No new inning in 12 min", timeLeft(both, at(70), at(93))?.due?.first())
        assertEquals("No new inning", timeLeft(both, at(70), at(107))?.due?.first())

        fun shows(
            l: String,
            m: Int,
        ) = timeLeft(l, at(m), at(m))?.show
        assertEquals("105 min", shows(both, 0))
        assertEquals("Last inning · 15 min", shows(both, 105))
        assertEquals("Stop 15 min", shows(limits(null, 60), 45))
        assertEquals("Time's up", shows(both, 121))
        assertEquals("Last inning", shows(limits(1, null), 9))
        assertEquals(null, shows("", 0))
    }

    @Test
    fun `our half, who's up through innings, undo and a new order`() {
        game.newGame(true)
        game.setOrder("12,7,,4")
        game.pitch(Pitch.BALL)
        game.endFielding()
        assertEquals("12", up())
        game.step(1)
        assertEquals("7", up())
        game.step(-1)
        game.step(-1)
        assertEquals("wraps round", "4", up())
        game.step(1)
        game.step(1)

        // Field: the last out was #7's, so the batter with no number leads off.
        game.takeField()
        assertEquals(2, game.play.up)
        // Pressed by mistake: #7 is still up.
        game.undo()
        assertTrue(game.play.batting)
        assertEquals("7", up())
        // Batting undone: who's up stays for when we bat again.
        game.undo()
        assertFalse(game.play.batting)
        assertEquals("7", up())

        // So does taking back the pitch before it.
        game.undo()
        assertEquals(0, game.play.count)
        assertEquals("7", up())

        // Whoever is up stays up when the order changes, by number...
        game.setOrder("4,12,7,9")
        assertEquals("7", up())
        // ...and gone, it's whoever has the spot; past the end, the top.
        game.setOrder("4,12,9")
        assertEquals("9", up())
        game.setOrder("4,12")
        assertEquals("4", up())
        // Two with one number: the spot.
        game.step(1)
        game.setOrder("12,12,4")
        assertEquals(1, game.play.up)

        // A pick taken back after our batters went on: they stay where they are.
        game.newGame(false)
        game.setPitcher("#12", 85, "", Sport.BASEBALL)
        game.pickPitcher("7/85/0/")
        game.step(1)
        assertTrue(game.takeBackPick())
        assertEquals(1, game.play.up)

        // Another game starts at the top, whether or not the order changed.
        game.setOrder("4,12,7", true)
        assertEquals("4", up())
        game.step(1)
        game.setOrder("4,12,7", true)
        assertEquals("4", up())
        game.setOrder("12,12,4")
        game.step(1)
        assertEquals("#4 stayed up, then the top", 0, game.play.up)
        game.step(1)

        // Kept through a restart.
        restart()
        assertEquals(1, game.play.up)
        assertEquals(listOf("12", "12", "4"), game.batters)
        game.setOrder("")
        assertTrue(game.batters.isEmpty())
    }

    @Test
    fun `batting first, the inning is the phone's while we bat`() {
        game.newGame(true)
        game.setOrder("12,7,4")
        // Fielding first after all: no one has batted.
        game.endFielding()
        game.takeField()
        assertEquals(0, game.play.up)
        assertEquals(1, game.play.inning)
        game.pitch(Pitch.BALL)

        // Batted around, back to the leadoff batter: they made the last out.
        game.newGame(true)
        game.endFielding()
        repeat(3) { game.step(1) }
        assertEquals(0, game.play.up)
        game.takeField()
        assertEquals(1, game.play.up)
        // A Next taken back: still no one has batted.
        game.newGame(true)
        game.endFielding()
        game.step(1)
        game.step(-1)
        game.takeField()
        assertEquals(0, game.play.up)
        game.pitch(Pitch.BALL)

        // The phone goes to inning 2 first: we're up, and Field makes it inning 2.
        assertTrue(game.adoptInning(2, 1))
        assertTrue(game.play.batting)
        assertEquals(1, game.lastInning())
        assertFalse("already there", game.adoptInning(2, 1))
        game.takeField()
        assertEquals(2, game.play.inning)
        // The phone's inning 2 only now, or again: we're already in the field.
        game.pitch(Pitch.BALL)
        val count = game.play.count
        assertFalse(game.adoptInning(2, 1))
        assertFalse(game.play.batting)
        assertEquals(count, game.play.count)
        game.undo()

        // The watch first: the phone's inning 3 changes nothing.
        game.pitch(Pitch.BALL)
        game.endFielding()
        game.step(1)
        assertFalse(game.adoptInning(3, 1))
        assertTrue(game.play.batting)
        // Next inning undone on the phone: back in the field.
        assertTrue(game.adoptInning(2, -1))
        assertFalse(game.play.batting)
        assertEquals(2, game.play.inning)

        // Home: the phone's next inning takes the field, as Field does.
        game.endFielding()
        val up = game.play.up
        assertTrue(game.adoptInning(3, 0))
        assertFalse(game.play.batting)
        assertEquals((up + 1) % 3, game.play.up)
    }

    @Test
    fun `40-pitch game, walks, Ks, fouls, in play, 3 outs, Little League rest threshold`() {
        game.newGame(true)
        game.setPitcher("#12", 85, "21:1,36:2,51:3,66:4", Sport.BASEBALL)
        val writes = store.writes
        game.setPitcher("#12", 85, "21:1,36:2,51:3,66:4", Sport.BASEBALL)
        assertEquals("nothing new, nothing written", writes, store.writes)

        // 4 balls: a walk, and the next batter.
        repeat(4) { assertEquals(Event.NONE, game.pitch(Pitch.BALL)) }
        assertEquals(4, game.play.count)
        assertEquals(0, game.play.balls)
        assertFalse(game.play.batterOpen)

        // 2 strikes and 2 fouls stay at 2 strikes; the third strike is an out.
        repeat(2) { game.pitch(Pitch.STRIKE) }
        repeat(2) { game.pitch(Pitch.FOUL) }
        assertEquals(2, game.play.strikes)
        assertEquals(Event.NONE, game.pitch(Pitch.STRIKE))
        assertEquals(1, game.play.outs)

        assertEquals(Event.ASK_OUT, game.pitch(Pitch.IN_PLAY))
        assertEquals(Event.NONE, game.out())
        assertEquals(2, game.play.outs)

        repeat(2) { game.pitch(Pitch.STRIKE) }
        assertEquals(Event.THREE_OUTS, game.pitch(Pitch.STRIKE))
        game.endFielding()
        assertTrue(game.play.batting)
        assertEquals("ignored while batting", Event.NONE, game.pitch(Pitch.BALL))
        game.takeField()
        assertEquals(2, game.play.inning)

        // The batter starts at 20; pitch 21 crosses the band in the middle of them.
        while (game.play.count < 19) game.pitch(Pitch.IN_PLAY)
        game.pitch(Pitch.BALL)
        assertFalse(game.bandCrossedMidBatter())
        game.pitch(Pitch.BALL)
        assertTrue(game.bandCrossedMidBatter())
        assertEquals(0, game.restDays(game.play.batterFirst))
        assertFalse(game.atLimit())

        while (game.play.count < 40) game.pitch(Pitch.BALL)
        assertEquals(2, game.restDays(40))
        assertEquals(51, game.nextBand(40)?.pitch)
        game.adoptCount(85.0)
        assertTrue(game.atLimit())
        game.newGame(true)
        assertFalse("no limit, none reached", game.atLimit())
    }

    @Test
    fun `batting first keeps inning 1, undo and take off 1, a new game clears limits`() {
        game.newGame(true)
        game.setPitcher("#7", 6, "", Sport.SOFTBALL)
        game.endFielding()
        game.takeField()
        assertEquals(1, game.play.inning)

        game.pitch(Pitch.STRIKE)
        assertEquals("one inning pitched", 1, game.headline())
        assertTrue(game.minusOne())
        assertEquals(0, game.play.count)
        assertFalse(game.minusOne())
        assertTrue(game.undo())
        assertEquals(1, game.play.count)

        game.newGame(true)
        assertEquals(0, game.pitcher.limit)
        assertEquals(emptyList<Band>(), game.bands)
        assertEquals(Sport.BASEBALL, game.pitcher.sport)
    }

    @Test
    fun `counts from the phone are clamped, and a restart writes nothing`() {
        game.newGame(true)
        game.setPitcher("#12", 85, "21:1,36:2", Sport.BASEBALL)
        game.pitch(Pitch.BALL)
        assertTrue(game.adoptCount(-5.0))
        assertEquals(0, game.play.count)
        assertTrue(game.adoptCount(14.9))
        assertEquals(14, game.play.count)
        assertTrue(game.adoptPitcher(game.pitcher.number + 1, -3.0))
        assertEquals(0, game.play.count)

        repeat(3) { game.pitch(Pitch.BALL) }
        val writes = store.writes
        restart()
        assertEquals(writes, store.writes)
        assertEquals(3, game.play.count)
        assertTrue("undo is kept too", game.undo())
        assertEquals(2, game.play.count)
    }

    @Test
    fun `a saved game that can't be read starts fresh`() {
        for (bad in listOf("", "nonsense", "[]", """{"play":{"count":"x"}}""")) {
            store["game"] = bad
            restart()
            assertFalse(bad, game.inProgress())
        }
        game.setPitcher("#12", 85, "21:1", Sport.BASEBALL)
        game.pitch(Pitch.BALL)
        store["game"] = store["game"]!!.replace("21:1", "not a band")
        restart()
        assertEquals(0 to "", game.play.count to game.pitcher.name)
        game.pitch(Pitch.BALL)
        restart()
        assertEquals(1, game.play.count)
    }

    @Test
    fun `the at-bat goes to Dugout Relief and comes back, home and away`() {
        game.newGame(true)
        assertEquals("no order: no one it knows", "0/0/0/0/99" to 1, now())
        game.setOrder("12,7,,4")
        game.adoptCount(10.0)
        // Home: we field first. Its pitches move ours, and Undo stops there.
        game.pitch(Pitch.BALL)
        assertEquals("our own come back: nothing new", News.NONE, game.adoptPlay("0/1/0/0/0", 1))
        assertTrue("and Undo is kept", game.undo())
        assertEquals(News.BATTER, game.adoptPlay("0/2/1/0/0", 1))
        assertFalse(game.undo())
        game.adoptCount(13.0)
        assertEquals(News.BATTER, game.adoptPlay("0/2/2/0/0", 1))
        assertEquals("the same batter keeps their first pitch", 8, game.play.batterFirst)
        game.adoptCount(14.0)
        assertEquals(News.BATTER, game.adoptPlay("0/0/0/1/0", 1))
        assertFalse(game.play.batterOpen)
        game.adoptCount(16.0)
        assertEquals(News.BATTER, game.adoptPlay("0/1/1/1/0", 1))
        assertEquals("another batter came up two pitches ago", 15, game.play.batterFirst)
        // Its sides: we bat, in the same inning; then take the field in the next.
        assertEquals(News.SIDE, game.adoptPlay("1/0/0/0/0", 1))
        assertEquals("1/0/0/0/0" to 1, now())
        game.step(1)
        assertEquals("1/0/0/0/1", game.atBat())
        assertEquals("who's up alone", News.BATTER, game.adoptPlay("1/0/0/0/3", 1))
        game.takeField()
        assertEquals("the next one leads off", "0/0/0/0/0" to 2, now())
        assertEquals("the inning alone", News.INNING, game.adoptPlay("0/0/0/0/0", 4))
        assertEquals("and back", News.SIDE, game.adoptPlay("1/0/0/0/0", 3))
        assertEquals("1/0/0/0/0" to 3, now())

        // Away: batting starts the inning.
        game.newGame(true)
        game.adoptPlay("1/0/0/0/0", 1, true)
        assertEquals("1/0/0/0/0" to 1, now())
        game.takeField()
        assertEquals("no one batted: the top still leads off", "0/0/0/0/0" to 1, now())
        game.pitch(Pitch.STRIKE)
        game.endFielding()
        assertEquals("1/0/0/0/0" to 2, now())
        assertEquals(1, game.lastInning())
        game.takeField()
        assertEquals("0/0/0/0/1" to 2, now())
        assertEquals(News.SIDE, game.adoptPlay("1/0/0/0/2", 5, true))
        assertEquals("the last one we fielded", 4, game.play.inning)
        assertEquals(News.SIDE, game.adoptPlay("0/0/0/0/3", 5, true))
        assertEquals(5, game.play.inning)
        restart()
        game.endFielding()
        assertEquals("a restart keeps that we bat first", 6, game.inning())

        // Batting first after all, chosen here before a pitch.
        game.newGame(true)
        game.endFielding()
        assertEquals(1, game.inning())
        game.takeField()
        game.pitch(Pitch.BALL)
        game.endFielding()
        assertEquals(2, game.inning())
    }

    @Test
    fun `the batter's first pitch, when more than one came at once`() {
        fun heard(
            count: Int,
            play: String,
        ): News {
            val added = count - game.play.count
            game.adoptCount(count.toDouble())
            return game.adoptPlay(play, 1, false, added)
        }
        game.setOrder("12,7,,4")
        game.newGame(true)
        // A walk, then two balls: another batter, though neither number went down.
        heard(20, "0/1/0/0/0")
        assertEquals(20, game.play.batterFirst)
        assertEquals(News.BATTER, heard(25, "0/2/0/0/0"))
        assertEquals(24, game.play.batterFirst)
        heard(29, "0/2/0/0/0")
        assertEquals("the same count again, on another batter", 28, game.play.batterFirst)
        // Fouls with two strikes, one at a time: the same batter, and quiet.
        heard(31, "0/2/2/0/0")
        assertEquals(News.BATTER, heard(32, "0/2/2/0/0"))
        assertEquals(News.BATTER, heard(33, "0/2/2/0/0"))
        assertEquals(28, game.play.batterFirst)
        heard(34, "0/3/2/0/0")
        heard(33, "0/2/2/0/0")
        assertEquals("a ball undone there keeps it", 28, game.play.batterFirst)
        assertEquals("a typed count is a correction, not a pitch", News.NONE, heard(40, "0/2/2/0/0"))
        heard(41, "0/0/0/1/0")
        val first = game.play.batterFirst
        heard(41, "1/1/1/0/0")
        assertEquals("a count at our bat isn't our pitcher's", first, game.play.batterFirst)

        // We bat first, said with an at-bat that's no news: kept through a restart.
        game.newGame(true)
        game.pitch(Pitch.BALL)
        assertEquals(News.NONE, game.adoptPlay(game.atBat(), 1, true))
        restart()
        game.endFielding()
        assertEquals(2, game.inning())

        // A place past our order is left alone.
        game.newGame(true)
        game.setOrder("")
        assertEquals(News.BATTER, game.adoptPlay("0/1/0/0/0", 1))
        game.pitch(Pitch.BALL)
        assertEquals("without an order too, our own is no news", News.NONE, game.adoptPlay("0/2/0/0/0", 1))
        assertTrue(game.undo())
        game.adoptPlay("1/0/0/0/6", 1)
        assertEquals(0, game.play.up)
    }

    @Test
    fun `the phone's inning, forward, backward and the same`() {
        game.newGame(true)
        game.setPitcher("#12", 85, "21:1,36:2", Sport.BASEBALL)
        game.pitch(Pitch.BALL)
        game.pitch(Pitch.STRIKE)
        assertFalse(game.adoptInning(1))
        assertEquals("0/1/1/0/99", game.atBat())

        game.endFielding()
        assertTrue(game.adoptInning(3))
        assertEquals("0/0/0/0/99" to 3, now())

        assertTrue(game.adoptInning(2))
        assertEquals(2, game.play.inning)
        assertTrue(game.adoptInning(0))
        assertEquals("clamped", 1, game.play.inning)
    }

    @Test
    fun `softball innings from the phone, whole and partial`() {
        game.newGame(true)
        game.setPitcher("#7", 6, "", Sport.SOFTBALL)
        assertFalse(game.inProgress())
        assertTrue(game.adoptCount(2.0))
        assertEquals(2, game.headline())
        assertTrue(game.inProgress())
        assertTrue(game.play.fieldedYet)
        assertFalse(game.play.pitchedThisInning)

        // Part of an inning: the next pitch doesn't count it twice.
        assertTrue(game.adoptCount(2.3333))
        assertEquals(3, game.headline())
        game.pitch(Pitch.STRIKE)
        assertEquals(3, game.headline())

        // The same total after a new inning puts that right again.
        assertTrue(game.adoptInning(3))
        assertFalse(game.play.pitchedThisInning)
        assertFalse(game.adoptCount(2.3333))
        assertTrue(game.play.pitchedThisInning)
        game.pitch(Pitch.BALL)
        assertEquals(3, game.headline())

        assertTrue(game.adoptCount(1.0))
        assertEquals(1, game.headline())
        assertFalse(game.play.pitchedThisInning)

        // A pitching change with part of an inning thrown.
        game.newGame(true)
        game.setPitcher("#8", 6, "", Sport.SOFTBALL)
        assertTrue(game.adoptPitcher(game.pitcher.number + 1, 2.3333, Sport.SOFTBALL))
        assertEquals(3, game.headline())
        assertTrue(game.play.fieldedYet)
        assertTrue(game.play.pitchedThisInning)
        assertEquals(0, game.play.count)
        game.pitch(Pitch.STRIKE)
        assertEquals(3, game.headline())
        game.endFielding()
        game.takeField()
        assertEquals(2, game.play.inning)

        // Reset clears the game, its undo, and the pitcher's number; the limit only if asked.
        game.resetGame(false)
        assertFalse(game.inProgress())
        assertEquals(0L, game.changedAt)
        assertEquals(0, game.pitcher.number)
        assertEquals(6, game.pitcher.limit)
        assertFalse(game.undo())
        game.resetGame(true)
        assertEquals(0, game.pitcher.limit)
        assertEquals(Sport.BASEBALL, game.pitcher.sport)
    }
}
