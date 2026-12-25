package com.dugoutrelief.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import java.io.IOException
import java.util.concurrent.Executors

/**
 * The link against the relay's own code on a local Dugout Relief, with the page
 * played by the test: `just test-relay`. Skipped without a RELAY address.
 */
class RealRelayTest {
    private val base = System.getenv("RELAY")
    private var signal = true

    @Test
    fun `an inning, a pitcher from each side, and five pitches with no signal`() {
        assumeNotNull(base)
        val http = HttpRelay(base)
        val radio =
            Relay { method, path, token, body ->
                if (!signal) throw IOException("airplane mode")
                http.call(method, path, token, body)
            }
        val thread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val scope = CoroutineScope(thread + Job())
        val store = MapStore()
        try {
            runBlocking {
                withContext(thread) {
                    val game = Game(store, System::currentTimeMillis)
                    val news = mutableListOf<News>()
                    val link = Link(store, game, radio, scope, System::currentTimeMillis) { news += it }

                    suspend fun until(
                        what: String,
                        met: () -> Boolean,
                    ) = try {
                        withTimeout(8000) { while (!met()) delay(20) }
                    } catch (e: Exception) {
                        throw AssertionError("never: $what (${link.state}, ${game.play}, ${game.pitcher})", e)
                    }

                    fun pitch(type: Pitch) {
                        game.pitch(type)
                        link.changed()
                    }

                    game.newGame(true)
                    link.listen(true)
                    until("a code") { link.code.length == 8 }
                    val claimed = Json.parseToJsonElement(http.call("POST", "claim", "", """{"code":"${link.code}"}""")).jsonObject
                    val id = claimed("id")!!
                    val token = claimed("token")!!
                    until("linked") { link.linked }

                    suspend fun says(
                        no: Int,
                        uniform: String,
                        total: Int,
                        inning: Int,
                        play: String,
                        score: String = "0-0",
                    ) = http.call(
                        "POST",
                        "links/$id/messages",
                        token,
                        """{"live":true,"pitcherNo":$no,"inning":$inning,"total":$total,"uniform":"$uniform","limit":85,""" +
                            """"bands":"21:1,36:2","sport":"baseball","arms":"7/85/0/21:1,36:2;4/75/12/21:1",""" +
                            """"order":"12,7,,4","batsFirst":false,"play":"$play","names":"12=Hank;7=Sam H.",""" +
                            """"score":"$score","noNew":1800000000,"stop":1800000900,"warnAt":"30,15,5"}""",
                    )

                    suspend fun heard(): JsonObject {
                        val reply = Json.parseToJsonElement(http.call("GET", "links/$id/messages?after=0&wait=0", token, null)).jsonObject
                        return reply
                            .getValue("messages")
                            .jsonArray
                            .last()
                            .jsonObject
                            .getValue("body")
                            .jsonObject
                    }

                    val first = game.pitcher.number + 1
                    says(first, "12", 0, 1, "0/0/0/0/0")
                    until("the pitcher") { game.pitcher.name == "#12" }
                    assertEquals("Hank", link.nameOf("12"))

                    repeat(9) { pitch(Pitch.STRIKE) }
                    assertEquals(3, game.play.outs)
                    until("sent") { link.waiting == 0 }
                    assertEquals(listOf(9, "0/0/0/3/0"), listOf(heard().number("count"), heard()("play")))
                    game.endFielding()
                    link.changed()
                    until("at bat") { link.waiting == 0 }
                    assertEquals("1/0/0/0/0", heard()("play"))
                    assertEquals("1800000000,1800000900,30,15,5", link.limits)
                    game.run()
                    link.changed()
                    until("a run") { link.waiting == 0 }
                    assertEquals("1-0", heard()("score"))

                    // A pitcher from the phone, then one from the watch.
                    says(first + 1, "4", 12, 2, "0/0/0/0/1", "1-2")
                    until("#4") { game.pitcher.name == "#4" && game.inning() == 2 }
                    assertEquals("1-2", game.score())
                    assertEquals(12, game.play.count)
                    val was = game.play.count
                    val inning = game.lastInning()
                    game.pickPitcher("7/85/0/21:1,36:2")
                    link.picked("7", was, inning)
                    link.changed()
                    until("the pick") { link.waiting == 0 }
                    assertEquals("${first + 2}/7/12/1", heard()("changes"))

                    // Five pitches with no signal, and the page moves on meanwhile.
                    signal = false
                    link.listen(true)
                    repeat(5) { pitch(Pitch.FOUL) }
                    until("no signal") { link.state == Link.State.OFFLINE }
                    assertEquals(5, link.waiting)
                    says(first + 2, "7", 0, 2, "0/0/0/0/1", "1-2")
                    signal = true
                    until("caught up") { link.waiting == 0 && link.state == Link.State.OK }
                    assertEquals(listOf(5, first + 2), listOf(heard().number("count"), heard().number("pitcherNo")))
                    assertEquals(5, game.play.count)

                    http.call("POST", "links/$id/messages", token, """{"live":false,"pitcherNo":${first + 2},"ended":true}""")
                    until("ended") { News.ENDED in news }
                    game.resetGame(true)
                    assertTrue(link.discard(rewind = false))

                    // Unlinked here: gone there, and a new code.
                    link.forget()
                    until("another code") { link.code.length == 8 }
                    val status = runCatching { heard() }.exceptionOrNull() as RelayError
                    assertEquals(404, status.status)
                }
            }
        } finally {
            scope.cancel()
            thread.close()
        }
    }
}
