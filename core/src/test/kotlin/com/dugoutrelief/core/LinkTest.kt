package com.dugoutrelief.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.job
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** The link test of pebble-pitch-count's tests/watch.test.js, by behavior, and what only Wear OS needs. */
@OptIn(ExperimentalCoroutinesApi::class)
class LinkTest {
    private val store = MapStore()
    private val relay = FakeRelay()
    private val news = mutableListOf<News>()
    private var game = Game(store) { 1 }
    private lateinit var link: Link
    private var app: Job? = null

    /** Open the app; again, and the first was killed. */
    private fun TestScope.open() {
        app?.cancel()
        val scope = backgroundScope + Job(backgroundScope.coroutineContext.job).also { app = it }
        game = Game(store) { 1 }
        link = Link(store, game, relay, scope, { testScheduler.currentTime + 1 }) { if (it != News.NONE) news += it }
        link.listen(true)
        settle()
    }

    /** Long enough for any answer, too short for a retry. */
    private fun TestScope.settle() = advanceTimeBy(300)

    private fun TestScope.linked() {
        game.newGame(true)
        open()
        relay.claim()
        settle()
        assertTrue(link.linked)
    }

    private fun TestScope.says(vararg bodies: String) {
        relay.page(*bodies)
        settle()
    }

    private fun TestScope.did() {
        link.changed()
        settle()
    }

    private fun TestScope.pitch(type: Pitch = Pitch.BALL) {
        game.pitch(type)
        did()
    }

    private fun TestScope.offline() {
        relay.online = false
        settle()
    }

    private fun TestScope.online() {
        relay.online = true
        link.sendLatest()
        advanceTimeBy(3300)
    }

    private fun no() = game.pitcher.number

    private fun last() = relay.posts.last()

    private fun page(
        no: Int = no(),
        total: Number? = 20,
        inning: Int = 2,
        uniform: String = "12",
        limit: Int = 85,
        sport: String = "baseball",
        arms: String? = ARMS,
        names: String? = null,
        more: String = "",
    ) = """{"live":true,"pitcherNo":$no,"inning":$inning,"total":$total,"uniform":"$uniform","limit":$limit""" +
        ""","bands":"${if (sport == "softball") "" else "21:1"}","sport":"$sport","arms":${arms?.let { "\"$it\"" }}""" +
        (names?.let { ""","names":"$it"""" } ?: "") + "$more}"

    private fun over(
        no: Int = no(),
        ended: Boolean = true,
    ) = """{"live":false,"pitcherNo":$no${if (ended) ""","ended":true""" else ""}}"""

    private fun at(
        play: String,
        inning: Int,
        total: Number,
        no: Int = no(),
    ) = page(no, total, inning, more = ""","order":"12,7,,4","play":"$play"""")

    private fun TestScope.pick(arm: String) {
        val was = game.play.count
        val inning = game.lastInning()
        game.pickPitcher(arm)
        link.picked(game.pitcher.name.drop(1), was, inning)
        did()
    }

    private fun TestScope.unpick() {
        val was = game.play.count
        assertTrue(game.takeBackPick())
        link.picked("-${game.pitcher.name.drop(1)}", was, 0)
        did()
    }

    @Test
    fun `a code until the page claims it, a fresh one when it runs out, and the pitches made meanwhile`() =
        runTest {
            open()
            assertEquals("12345671", link.code)
            assertFalse(link.linked)
            assertEquals(Link.State.OK, link.state)
            pitch()
            assertEquals("nowhere to send it yet", 0, relay.posts.size)
            relay.claim()
            settle()
            assertEquals("", link.code)
            assertTrue(link.linked)
            assertEquals(1, last().number("count"))
            assertEquals(0, link.waiting)
            // A restart keeps the link.
            open()
            assertTrue(link.linked)
            assertEquals(1, relay.links)
        }

    @Test
    fun `the page's inning, forward and back, and its echo of an old one`() =
        runTest {
            linked()
            says(page(total = 10, inning = 1))
            assertEquals(10, game.play.count)
            says(page(total = 10, inning = 2))
            assertEquals(2, game.play.inning)
            assertEquals(News.INNING, news.last())
            says(page(total = 10, inning = 1))
            assertEquals(1, game.play.inning)

            game.endFielding()
            game.takeField()
            says(page(total = 10, inning = 1))
            assertEquals("the watch went on by itself", 2, game.play.inning)
        }

    @Test
    fun `pitches made offline outlast what the page said before it had them`() =
        runTest {
            linked()
            says(page(total = 10))
            offline()
            pitch()
            pitch()
            assertEquals(Link.State.OFFLINE, link.state)
            assertEquals(2, link.waiting)
            relay.page(page(total = 10, inning = 3))
            online()
            assertEquals(3, game.play.inning)
            assertEquals(12, game.play.count)
            assertEquals(12, last().number("count"))
            assertEquals(Link.State.OK, link.state)
            // Its count changed after it had ours: that one stands.
            says(page(total = 14, inning = 3))
            assertEquals(14, game.play.count)
            assertEquals(14, link.appCount)
        }

    @Test
    fun `sending goes on by itself, less and less often, and a restart picks it up`() =
        runTest {
            linked()
            link.listen(false)
            relay.online = false
            pitch()
            val before = relay.posts.size
            relay.online = true
            advanceTimeBy(1000)
            assertEquals(before + 1, relay.posts.size)

            relay.online = false
            pitch()
            advanceTimeBy(1000 + 2000 + 4000 + 100)
            relay.online = true
            advanceTimeBy(7000)
            assertEquals("eight seconds after the last try", before + 1, relay.posts.size)
            advanceTimeBy(1000)
            assertEquals(before + 2, relay.posts.size)

            relay.online = false
            pitch()
            open()
            assertEquals(1, link.waiting)
            relay.online = true
            link.sendLatest()
            settle()
            assertEquals(3, last().number("count"))
        }

    @Test
    fun `softball innings, whole and partial`() =
        runTest {
            linked()
            says(page(no() + 1, 2.3333, 4, "7", 6, "softball"))
            assertEquals(Sport.SOFTBALL, game.pitcher.sport)
            assertEquals(4, game.play.inning)
            assertEquals(3, game.headline())
            assertTrue(game.play.pitchedThisInning)
            game.pitch(Pitch.STRIKE)
            assertEquals(3, game.headline())
            // Both changed: the inning is what's said.
            says(page(total = 4, inning = 5, uniform = "7", limit = 6, sport = "softball"))
            assertEquals(4, game.headline())
            assertEquals(5, game.play.inning)
            assertEquals(News.INNING, news.last())
            assertFalse(game.play.pitchedThisInning)
        }

    @Test
    fun `Reset game drops what wasn't sent, and says when one had left`() =
        runTest {
            linked()
            says(page())
            offline()
            pitch()
            pitch()
            advanceTimeBy(60_000)
            val posts = relay.posts.size
            game.resetGame(false)
            assertTrue(link.discard())
            assertEquals(0, link.waiting)
            relay.restart()
            online()
            assertEquals(posts, relay.posts.size)
            val said = news.size
            says(over(ended = false))
            assertFalse(link.live)
            assertEquals("nothing to say", said, news.size)
            assertEquals(posts, relay.posts.size)

            pitch()
            assertEquals(1, last().number("count"))
            val answer = CompletableDeferred<Int>()
            relay.hold = answer
            pitch()
            game.resetGame(false)
            assertFalse("on its way", link.discard())
            // Failed after all: only what came since goes.
            game.pitch(Pitch.BALL)
            link.changed()
            relay.hold = null
            answer.completeExceptionally(IOException("lost"))
            settle()
            assertEquals(1, last().number("count"))
            assertEquals(0, link.waiting)
        }

    @Test
    fun `a game that ended is said once, and old messages don't bring it back`() =
        runTest {
            linked()
            says(page(no() + 2, 15))
            assertEquals(15, game.play.count)
            val posts = relay.posts.size
            says(over())
            assertEquals(News.ENDED, news.last())
            val said = news.size
            says(over())
            assertEquals("said once", said, news.size)
            game.resetGame(true)
            link.discard(rewind = false)
            settle()
            assertFalse(game.inProgress())
            assertEquals(posts, relay.posts.size)

            // Ended, and the next one under way, in one reply: a new pitcher.
            says(over(17), page(18, 0, 1, "4"))
            assertEquals(News.PITCHER, news.last())
            assertEquals(18, no())

            // Reset here, then old ones all at once: the newest is what counts.
            game.resetGame(false)
            link.discard()
            settle()
            val ends = news.count { it == News.ENDED }
            says(page(27, 31, 4), over(27), over(27, ended = false))
            assertFalse(game.inProgress())
            assertEquals(ends, news.count { it == News.ENDED })

            // With a game open here, one that ended on the way is still said.
            says(page(28, 5))
            assertEquals(5, game.play.count)
            says(over(28), over(28, ended = false))
            assertEquals(ends + 1, news.count { it == News.ENDED })
        }

    @Test
    fun `short names, only while Dugout Relief sends them`() =
        runTest {
            linked()

            fun called() = listOf(link.nameOf("12", 0), link.nameOf("7"), link.nameOf("4"), link.nameOf("", 3), link.nameOf("", 0))
            says(page(no() + 1))
            assertEquals(listOf("", "", "", "", ""), called())
            says(page(names = "12=Hank;7=Sam H.;@3=Zoë"))
            assertEquals(listOf("Hank", "Sam H.", "", "Zoë", ""), called())
            assertEquals("not 12's", "", link.nameOf("2", 9))
            assertEquals("a shared number: by spot", "Zoë", link.nameOf("5", 3))
            assertEquals("picks still go by number", "#12", game.pitcher.name)
            assertTrue("kept through a restart", "Hank" in store["link"]!!)
            says(page())
            assertEquals(listOf("", "", "", "", ""), called())
            assertFalse("turned off: gone from the watch", "Hank" in store["link"]!!)
        }

    @Test
    fun `a pick goes with every count until Dugout Relief has it`() =
        runTest {
            linked()
            val n = no() + 5
            val names = "@0=Ava;12=Hank"
            says(page(n, names = names))
            assertEquals("Ava", link.nameOf("", 0))
            says(page(n, arms = null, names = names))
            assertFalse("a page that doesn't say who can come in", link.canPick)
            says(page(n, names = names))
            assertTrue(link.canPick)

            pitch(Pitch.STRIKE)
            offline()
            pick("4/75/12/21:1")
            assertEquals(listOf("#4", 75, 12, n + 1), listOf(game.pitcher.name, game.pitcher.limit, game.play.count, no()))
            assertEquals("the batter's count carries over", 1, game.play.strikes)
            assertEquals("not the pitcher before's name", "", link.nameOf("4", 0))
            assertEquals("Hank", link.nameOf("12"))
            assertEquals("not offered again", "7/85/0/21:1,36:2", link.arms)
            pitch()
            assertTrue("a restart keeps it", "${n + 1}/4/21/2" in store["link"]!!)
            online()
            assertEquals(listOf(n + 1, 13), listOf(last().number("pitcherNo"), last().number("count")))
            assertEquals("${n + 1}/4/21/2", last()("changes"))

            // What it says about the pitcher before changes nothing here, and
            // isn't heard, so a tap there stands.
            val heard = last().number("heard")
            says(page(n, 22))
            assertEquals("#4", game.pitcher.name)
            assertEquals("nor who can come in", "7/85/0/21:1,36:2", link.arms)
            pitch()
            assertEquals("${n + 1}/4/21/2", last()("changes"))
            assertEquals(heard, last().number("heard"))
            val said = news.size
            says(page(n + 1, 14, uniform = "4", limit = 75, arms = "7/85/0/21:1,36:2"))
            assertEquals("its own pick isn't news", said, news.size)
            pitch()
            assertNull("confirmed: not said again", last()("changes"))

            // Taken back before a pitch: the pitcher before, with their undo.
            pick("7/85/0/21:1,36:2")
            game.out()
            assertFalse("the out is undone first", game.takeBackPick())
            game.undo()
            unpick()
            assertEquals(listOf("#4", 15, n + 3), listOf(game.pitcher.name, game.play.count, no()))
            assertEquals("${n + 2}/7/15/2;${n + 3}/-4/0/0", last()("changes"))
            assertTrue(game.undo())
        }

    @Test
    fun `both changed pitchers at once, and Dugout Relief's stands`() =
        runTest {
            linked()
            val n = no() + 1
            says(page(n))
            pick("7/85/0/21:1,36:2")
            pitch()
            says(page(n + 1, 3, uniform = "9"))
            assertEquals("#9", game.pitcher.name)
            assertEquals(News.PITCHER, news.last())
            assertEquals(3, game.play.count)
            pitch()
            assertNull(last()("changes"))

            // The same in softball, where the pick has thrown nothing.
            says(page(n + 2, 1, sport = "softball"))
            pick("7/85/0/")
            says(page(n + 3, 3, uniform = "9", sport = "softball"))
            assertEquals("#9", game.pitcher.name)
            assertEquals(3, game.play.inningsPitched)
            assertFalse("nothing left to take back", game.takeBackPick())

            // Taken back after Dugout Relief had the pick: the one now in isn't offered.
            says(page(n + 4))
            pick("4/75/12/21:1")
            says(page(n + 5, 12, uniform = "4", limit = 75, arms = "7/85/0/;12/85/20/"))
            unpick()
            assertEquals("#12", game.pitcher.name)
            assertEquals("7/85/0/", link.arms)

            // New game: the last one's picks and list go with it.
            game.newGame(false)
            link.newGame()
            did()
            assertFalse(link.canPick)
            assertNull(last()("changes"))
        }

    @Test
    fun `a uniform number put right there is no new pitcher`() =
        runTest {
            linked()
            says(page(no() + 1))
            pitch()
            val was = no()
            val said = news.size
            says(page(total = 21, uniform = "21"))
            assertEquals("#21", game.pitcher.name)
            assertEquals(was, no())
            assertEquals(said, news.size)
            assertTrue("and Undo is kept", game.undo())
        }

    @Test
    fun `a count from there waits until ours has gone`() =
        runTest {
            linked()
            says(page(no() + 1))
            // Our send failed, and the next try is a second away.
            var answer = CompletableDeferred<Int>()
            relay.hold = answer
            pitch()
            relay.hold = null
            answer.completeExceptionally(IOException("lost"))
            advanceTimeBy(10)
            relay.page(page(total = 20))
            advanceTimeBy(5)
            assertEquals(21, game.play.count)
            advanceTimeBy(2000)
            assertEquals(21, last().number("count"))

            // A send that had left when the game was reset may still land.
            answer = CompletableDeferred()
            relay.hold = answer
            pitch()
            game.resetGame(false)
            link.discard()
            says(page(0, 20))
            assertEquals(0, game.play.count)
            relay.hold = null
            answer.complete(++relay.seq)
            settle()
            says(page(0, 20))
            assertEquals(20, game.play.count)
        }

    @Test
    fun `four picks it hasn't confirmed, and one can still be taken back`() =
        runTest {
            linked()
            says(page(no() + 1))
            offline()
            for (uniform in listOf(1, 2, 3, 5)) {
                assertTrue(link.canPick)
                pick("$uniform/85/0/")
            }
            assertFalse(link.canPick)
            unpick()
            online()
            assertEquals(5, last()("changes")!!.split(";").size)
        }

    @Test
    fun `unlinked, the old link's answers change nothing, and a new code shows at once`() =
        runTest {
            linked()
            val m = no() + 1
            says(page(m, more = ""","order":"12,7,,4""""))
            assertEquals(4, game.batters.size)
            val answer = CompletableDeferred<Int>()
            relay.hold = answer
            pitch()
            link.forget()
            settle()
            assertEquals(listOf("N1"), relay.deleted)
            assertEquals("12345672", link.code)
            assertEquals("", link.arms)
            assertTrue("no order", game.batters.isEmpty())
            relay.hold = null
            answer.complete(300)
            settle()
            // The new link numbers its messages from 1: the old one's 300 would set this aside.
            relay.claim()
            settle()
            says(page(m, 40))
            assertEquals(40, game.play.count)

            // The old link refused, late: the new one stays.
            val refused = CompletableDeferred<Int>()
            relay.hold = refused
            pitch()
            link.forget()
            settle()
            relay.hold = null
            refused.completeExceptionally(RelayError(401))
            settle()
            assertEquals("12345673", link.code)
            assertEquals(3, relay.links)
            relay.claim()
            settle()

            // Forgotten by the page: a new code too.
            relay.deleted += "N3"
            pitch()
            advanceTimeBy(30_000)
            assertEquals("12345674", link.code)
            assertEquals(4, relay.links)
        }

    @Test
    fun `the next game is away, and opens at bat once`() =
        runTest {
            linked()
            says(page(no() + 1), over(no() + 1))
            game.resetGame(false)
            link.discard(rewind = false)
            val away = ""","batsFirst":true,"order":"12,7,,4""""
            says(page(5, 0, 1, more = away))
            assertTrue(game.play.batting)
            assertEquals(listOf("12", "7", "", "4"), game.batters)
            game.takeField()
            did()
            says(page(5, 0, 1, limit = 75, more = away))
            assertEquals(75, game.pitcher.limit)
            assertFalse("in the field: it stays there", game.play.batting)
            says(page(5, 0, 2, more = away))
            assertTrue(game.play.batting)
        }

    @Test
    fun `the next game opens in its own inning, though the last one ended in the same`() =
        runTest {
            linked()
            says(page(no() + 1, inning = 3), over(no() + 1))
            says(page(no() + 1, inning = 3))
            says(over())
            game.resetGame(false)
            link.discard(rewind = false)
            assertEquals(1, game.play.inning)
            says(page(9, 0, 3))
            assertEquals(3, game.play.inning)
        }

    @Test
    fun `an older page is told once, unasked, that the watch keeps the at-bat`() =
        runTest {
            linked()
            says(page(no() + 1))
            assertEquals(1, relay.posts.size)
            assertEquals("0/0/0/0/99", last()("play"))
            says(page())
            assertEquals(1, relay.posts.size)
        }

    @Test
    fun `the at-bat there, with the count its pitches made`() =
        runTest {
            linked()
            says(at("0/0/0/0/0", 3, 30, no() + 1))
            assertEquals(3, game.inning())
            pitch()
            assertEquals(listOf("0/1/0/0/0", "3", "31"), listOf(last()("play"), last()("inning"), last()("count")))
            news.clear()
            says(at("0/1/1/0/0", 3, 32))
            assertEquals(32, game.play.count)
            assertEquals("one piece of news", listOf(News.BATTER), news)
            // +1 there leaves the batter's count, as a foul with two strikes does.
            // A typed count is a correction, and said.
            says(at("0/1/1/0/0", 3, 33))
            assertEquals(listOf(News.BATTER, News.BATTER), news)
            says(at("0/1/1/0/0", 3, 38))
            assertEquals(News.COUNT, news.last())
            says(at("0/1/1/0/0", 3, 33))

            // Its switch of sides reaches us with a pitch of ours on the way: set
            // aside, not heard, and no pitch lost. Said again, it's taken.
            val answer = CompletableDeferred<Int>()
            relay.hold = answer
            pitch(Pitch.FOUL)
            says(at("1/0/0/0/0", 3, 33))
            assertFalse(game.play.batting)
            relay.hold = null
            answer.complete(++relay.seq)
            settle()
            val heard = last().number("heard")
            pitch()
            assertEquals(listOf(heard, 35), listOf(last().number("heard"), last().number("count")))
            says(at("1/0/0/0/0", 3, 35))
            assertTrue(game.play.batting)
            assertEquals(News.SIDE, news.last())
            assertEquals(35, game.play.count)
            did()
            assertTrue("taken, so heard", last().number("heard") > heard)

            // The next inning, which it may not have: it says where it stayed.
            game.step(1)
            did()
            assertEquals("1/0/0/0/1", last()("play"))
            game.takeField()
            did()
            assertEquals(listOf("0/0/0/0/2", "4"), listOf(last()("play"), last()("inning")))
            says(at("1/0/0/0/1", 3, 35))
            assertEquals(News.EXTRA, news.last())
            assertEquals("1/0/0/0/1", game.atBat())
            // Taken, then taken back there: only a change of sides.
            game.takeField()
            did()
            says(at("0/0/0/0/2", 4, 35))
            says(at("1/0/0/0/1", 3, 35))
            assertEquals(News.SIDE, news.last())
        }

    @Test
    fun `runs go both ways, quietly, and the time limits come from the phone`() =
        runTest {
            linked()

            fun score(
                score: String,
                more: String = "",
            ) = page(1, 20, more = ""","play":"1/0/0/0/0","score":"$score"$more""")
            says(score("0-0"))
            game.run()
            did()
            assertEquals("1-0", last()("score"))
            news.clear()
            says(score("1-2", ""","noNew":1800000000,"warnAt":"30,15,5""""))
            assertEquals("1-2", game.score())
            assertEquals("seen, not said", emptyList<News>(), news)
            assertEquals("1800000000,,30,15,5", link.limits)
            open()
            assertEquals("kept through a restart", "1800000000,,30,15,5", link.limits)
            says(page(1, 20, more = ""","play":"1/0/0/0/0","stop":1800000900,"warnAt":"""""))
            assertEquals(",1800000900,", link.limits)
            assertEquals("a page that sends no score changes nothing", "1-2", game.score())

            // A run with no signal outlasts what the page said before it had it.
            offline()
            game.run()
            link.changed()
            relay.page(score("1-2"))
            online()
            assertEquals("2-2", game.score())
            assertEquals("2-2", last()("score"))

            says(score("2-2"))
            assertEquals("", link.limits)
            says(score("2-2", ""","stop":1800000900"""))
            says(over(1))
            assertEquals("", link.limits)

            // Sent before a new game here: the last one's limits stay gone.
            says(score("2-2", ""","stop":1800000900"""))
            game.newGame(false)
            link.newGame()
            says(score("2-2", ""","stop":1800000900"""))
            assertEquals("", link.limits)
        }

    @Test
    fun `softball, an inning begun there with an out in it is the one we're in`() =
        runTest {
            linked()
            val n = no() + 1

            fun soft(
                inning: Int,
                total: Number,
            ) = page(n, total, inning, sport = "softball", more = ""","play":"0/0/0/1/0"""")
            says(soft(1, 1))
            says(soft(2, 4 / 3.0))
            assertEquals(2, game.play.inning)
            assertEquals(2, game.play.inningsPitched)
            assertTrue(game.play.pitchedThisInning)
            pitch()
            assertEquals("the same inning, once", 2, game.play.inningsPitched)
            says(soft(3, 4 / 3.0))
            assertEquals(3, game.play.inning)
            assertEquals(2, game.play.inningsPitched)
        }

    @Test
    fun `it waits for the page only while listening, and a dimmed screen asks once`() =
        runTest {
            linked()
            advanceTimeBy(100_000)
            assertTrue("one request a wait, not one a second", relay.asked.size in 4..7)
            link.listen(false)
            settle()
            val asked = relay.asked.size
            says(page(no() + 1))
            advanceTimeBy(100_000)
            assertEquals(asked, relay.asked.size)
            assertEquals(0, game.play.count)
            link.check()
            settle()
            assertEquals(20, game.play.count)
            assertTrue(relay.asked.last().endsWith("wait=0"))
            assertEquals(asked + 1, relay.asked.size)
            advanceTimeBy(100_000)
            assertEquals(asked + 1, relay.asked.size)
            link.listen(true)
            says(page(total = 21))
            assertEquals(21, game.play.count)
        }

    @Test
    fun `a relay that restarted, refuses, or is a Wi-Fi sign-in page`() =
        runTest {
            linked()
            says(page(no() + 1), page(no() + 1), page(no() + 1))
            relay.restart()
            link.listen(true)
            settle()
            says(page(total = 25))
            assertEquals("its numbers began again", 25, game.play.count)

            // Too many tries: a minute.
            relay.refuse = 429
            link.listen(true)
            settle()
            assertEquals(Link.State.OFFLINE, link.state)
            relay.refuse = 0
            relay.page(page(total = 26))
            advanceTimeBy(59_000)
            assertEquals(25, game.play.count)
            advanceTimeBy(2000)
            assertEquals(26, game.play.count)

            // Not JSON: no signal, and the link stays.
            var replies = 0
            val wifi =
                Relay { _, _, _, _ ->
                    replies++
                    "<html>Sign in</html>"
                }
            val behindWifi = Link(store, game, wifi, backgroundScope, { 1 }) {}
            behindWifi.listen(true)
            behindWifi.changed()
            advanceTimeBy(5000)
            assertEquals(Link.State.OFFLINE, behindWifi.state)
            assertTrue(behindWifi.linked)
            assertTrue("$replies", replies in 2..6)
        }

    @Test
    fun `a relay without links isn't asked over and over`() =
        runTest {
            relay.refuse = 404
            var tries = 0
            val counted =
                Relay { method, path, token, body ->
                    tries++
                    relay.call(method, path, token, body)
                }
            Link(store, game, counted, backgroundScope, { 1 }) {}.listen(true)
            advanceTimeBy(9500)
            assertEquals(4, tries)
        }

    private companion object {
        const val ARMS = "7/85/0/21:1,36:2;4/75/12/21:1"
    }

    @Test
    fun `with the app closed, it sends until the relay has everything`() =
        runTest {
            linked()
            offline()
            link.listen(false)
            repeat(3) { pitch() }
            assertFalse("no signal: try again later", link.sendAll())
            assertEquals(3, link.waiting)
            relay.online = true
            val asked = relay.asked.size
            val done = async { link.sendAll() }
            runCurrent()
            game.pitch(Pitch.STRIKE)
            link.changed()
            assertTrue(done.await())
            assertEquals("and what came while it was sending", 0, link.waiting)
            assertTrue("nothing left to send", link.sendAll())
            assertTrue("it only sends", relay.asked.drop(asked).isEmpty())
        }
}
