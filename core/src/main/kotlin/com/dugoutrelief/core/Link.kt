package com.dugoutrelief.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import kotlin.math.max
import kotlin.math.min

/**
 * The watch's link to Dugout Relief: the relay on dugoutrelief.com. The page
 * and the watch can't reach each other, so both post there and long-poll for
 * the other.
 *
 * Linking: the watch asks the relay for a link and shows its eight-digit code;
 * the coach types it into Dugout Relief (Settings, Game day). Then each side
 * has its own token. No account.
 *
 * Every change on the watch (a pitch, an undo, a new pitcher) gets the next
 * number (seq). The watch sends its latest state with that number, one request
 * at a time, and keeps it until the relay has it, so a dropped request or a
 * closed app loses nothing: the next send carries the latest state again.
 * Numbers make resends safe.
 *
 * The message says "pitcher number P's count is now N". Either side may move
 * to a new pitcher; the higher number wins. A pick made here goes in every
 * message until Dugout Relief has it; if both changed at once, its own stands.
 *
 * Our side, the inning, the batter's count, outs, who's up and the score go
 * both ways too. Dugout Relief's are taken once it has all of ours; set aside,
 * they aren't heard, and it says them again.
 *
 * Everything here and in [Game] runs on [scope]'s one thread: the rules above
 * hold only because nothing changes between two waits.
 *
 * A port of pebble-pitch-count's src/embeddedjs/link.js, name for name, with
 * the one rule its phone half keeps (src/pkjs/index.js, fit).
 */
class Link(
    private val store: Store,
    private val game: Game,
    private val relay: Relay,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val onChange: (News) -> Unit,
) {
    enum class State { WAITING, OK, OFFLINE }

    /** What a restart must not lose. */
    @Serializable
    private data class Kept(
        var seq: Int = 0,
        var acked: Int = 0,
        /** The count Dugout Relief last confirmed, and when (ms); 0 nothing yet. */
        var appCount: Int = 0,
        var appTime: Long = 0,
        /** The relay's link, the watch's token for it, and the code until the page claims it. */
        var id: String = "",
        var token: String = "",
        var code: String = "",
        /** The relay's last message number seen. */
        var after: Int = 0,
        /**
         * The relay numbers both directions with one counter. A page message
         * numbered before the watch's last post that got through was written
         * before the page could have seen it: its total is out of date.
         */
        var lastPost: Int = 0,
        /**
         * The newest page message the watch acted on: what it tells the page it
         * has heard. A page count set aside (the watch had its own on the way)
         * isn't, so the page sends it again.
         */
        var applied: Int = 0,
        /** Last inning seen from the page; unchanged echoes don't clobber a local advance. */
        var pageInning: Int = 0,
        /** Last softball innings total seen from the page. */
        var pageSoftball: Double = NO_TOTAL,
        /** We've handled the page's ended flag for this game. */
        var pageEnded: Boolean = false,
        /**
         * Who can come in, from Dugout Relief, best first: "7/85/0/21:1,36:2;4/75/12/"
         * is each one's number, limit, count so far and rest bands.
         */
        var arms: String = "",
        /**
         * Changes made here it hasn't confirmed: "3/7/42/2;4/-12/0/0" is the
         * pitcher number, who came in ("-": the one before taken back), and the
         * pitches and last inning of the one who came out.
         */
        var changes: String = "",
        /**
         * Short names, when the team's owner agreed to send them: "12=Hank;@3=Ava"
         * is by number, or by spot in the order for one with none of their own;
         * "@0" is such a pitcher.
         */
        var names: String = "",
        /** The game's time limits, as [timeLeft] reads them; "" without any. */
        var limits: String = "",
    )

    @Serializable
    private data class NewLink(
        val id: String,
        val token: String,
        val code: String,
    )

    @Serializable
    private data class FromWatch(
        val op: String,
        val seq: Int,
        val count: Int,
        val batterFirst: Int,
        val pitcherNo: Int,
        /** The page's last message read, so it can tell a count made before a change on the phone (which wins) from one made after. */
        val heard: Int,
        val play: String,
        val inning: Int,
        val score: String,
        val changes: String = "", // left out when empty
    )

    @Serializable
    private data class Posted(
        val seq: Int,
    )

    @Serializable
    private data class Messages(
        val latest: Int,
        val paired: Boolean,
        val code: String = "",
        val messages: List<Message> = emptyList(),
    )

    @Serializable
    private data class Message(
        val seq: Int,
        val body: FromPage,
    )

    @Serializable
    private data class FromPage(
        val live: Boolean = true,
        val pitcherNo: Int? = null,
        val ended: Boolean = false,
        val inning: Int? = null,
        val total: Double? = null,
        val uniform: String = "",
        val limit: Int? = null,
        val bands: String = "",
        val sport: String = "",
        val arms: String = "",
        val order: String = "",
        val batsFirst: Boolean = false,
        val play: String = "",
        val names: String = "",
        val score: String = "",
        val noNew: Long? = null,
        val stop: Long? = null,
        val warnAt: String = "",
    )

    private var kept = load()
    private var inFlight = false
    private var sending: Job? = null
    private var retryMs = RETRY_FIRST_MS
    private var retryTimer: Job? = null
    private var listening: Job? = null
    private var saidPlay = false // told a page that sends no at-bat that we keep one

    var state = State.WAITING
        private set

    /** false: the page has no game under way. */
    var live = true
        private set

    val code get() = kept.code
    val arms get() = kept.arms
    val limits get() = kept.limits
    val appCount get() = kept.appCount
    val appTime get() = kept.appTime

    /** Linked to a page that claimed the code. */
    val linked get() = kept.id.isNotEmpty() && kept.code.isEmpty()

    /** Changes the relay doesn't have yet. */
    val waiting get() = kept.seq - kept.acked

    /** Dugout Relief said who can come in, and can take another change. */
    val canPick get() = arms.isNotEmpty() && kept.changes.split(";").size < CHANGES_MAX

    private fun load(): Kept =
        try {
            store[KEY]?.let { json.decodeFromString<Kept>(it) }
        } catch (_: IllegalArgumentException) {
            null // not one of ours: link again
        }?.apply { acked = min(acked, seq) } ?: Kept()

    private fun save() {
        store[KEY] = json.encodeToString(kept)
    }

    private fun confirmed(count: Int) {
        kept.appCount = count
        kept.appTime = now()
        save()
    }

    private fun become(s: State) {
        if (state == s) return
        state = s
        onChange(News.NONE)
    }

    private fun scheduleRetry() {
        if (retryTimer != null) return
        val wait = retryMs
        retryTimer =
            scope.launch {
                delay(wait)
                retryTimer = null
                sendLatest()
            }
        retryMs = min(retryMs * 2, RETRY_MAX_MS)
    }

    private suspend inline fun <reified T> request(
        method: String,
        path: String,
        token: String,
        timeoutMs: Long,
        body: String? = null,
    ): T {
        val text = withTimeoutOrNull(timeoutMs) { relay.call(method, path, token, body) } ?: throw IOException("timeout")
        try {
            return json.decodeFromString<T>(text)
        } catch (e: SerializationException) {
            throw IOException("not the relay", e) // a Wi-Fi sign-in page, say
        }
    }

    // The page forgot the watch (or the relay did, after months unused): start
    // over with a new code.
    private fun gone(e: IOException) = e is RelayError && (e.status == 401 || e.status == 404)

    private fun unlink() {
        discard()
        kept.id = ""
        kept.token = ""
        kept.code = ""
        inFlight = false
        saidPlay = false
        game.setOrder("")
        save()
        onChange(News.NONE)
    }

    /** Send the latest state if the relay doesn't have it and nothing is on its way. */
    fun sendLatest() {
        if (inFlight || waiting <= 0 || !linked) return
        val to = kept.id
        val token = kept.token
        val p = game.play
        val sent =
            FromWatch(
                op = "count",
                seq = kept.seq,
                count = p.count,
                batterFirst = p.batterFirst,
                pitcherNo = game.pitcher.number,
                heard = kept.applied,
                play = game.atBat(),
                inning = game.inning(),
                score = game.score(),
                changes = kept.changes,
            )
        inFlight = true
        sending =
            scope.launch {
                try {
                    val posted = request<Posted>("POST", "links/$to/messages", token, SEND_MS, json.encodeToString(sent))
                    if (kept.id != to) return@launch // unlinked since: this was the old link's
                    inFlight = false
                    kept.lastPost = max(kept.lastPost, posted.seq)
                    if (sent.seq > kept.acked && sent.seq <= kept.seq) {
                        kept.acked = sent.seq
                        confirmed(sent.count)
                    }
                    retryMs = RETRY_FIRST_MS
                    state = State.OK
                    onChange(News.NONE)
                    sendLatest() // anything newer that came while this was on its way
                } catch (e: IOException) {
                    if (kept.id != to) return@launch
                    inFlight = false
                    when {
                        sent.seq <= kept.acked -> sendLatest() // discarded: only what came since
                        gone(e) -> unlink()
                        else -> {
                            become(State.OFFLINE)
                            scheduleRetry()
                        }
                    }
                }
            }
    }

    /** Send until the relay has everything: true. Or until a try fails: false. */
    suspend fun sendAll(): Boolean {
        while (linked && waiting > 0) {
            val had = kept.acked
            sendLatest()
            sending?.join()
            if (kept.acked == had && !inFlight) return false
        }
        return true
    }

    // What Dugout Relief says about the pitcher. It numbers pitchers as the watch
    // does: a higher number is a change made on the phone; a lower one means it
    // hasn't seen the watch's change yet, so what it says is about the pitcher
    // before. Returns what changed, for the screen to say.
    private fun received(
        b: FromPage,
        relaySeq: Int,
    ): News {
        var news = News.NONE
        live = b.live
        kept.names = if (live) b.names else ""
        val mine = game.pitcher.number
        val theirs = b.pitcherNo ?: mine
        // From before a new game here, the last one's limits: the next message has this one's.
        if (!live || theirs >= mine) {
            kept.limits =
                if (live && (b.noNew != null || b.stop != null)) "${b.noNew ?: ""},${b.stop ?: ""},${b.warnAt}" else ""
        }
        val sport = if (b.sport == "softball") Sport.SOFTBALL else Sport.BASEBALL
        val softball = sport == Sport.SOFTBALL
        val total = b.total
        val name = if (b.uniform.isEmpty()) "" else "#${b.uniform}"
        if (theirs < mine) unnamePitcher()
        var settled = kept.acked == kept.seq && !inFlight && relaySeq > kept.lastPost
        if (live) {
            game.setOrder(b.order, kept.pageEnded)
            if (kept.pageEnded) {
                kept.pageEnded = false
                kept.pageInning = 0
            }
            // The same number for someone else: both changed at once, and its own stands.
            if (theirs > mine || (theirs == mine && kept.changes.isNotEmpty() && name != game.pitcher.name)) {
                val count = total ?: 0.0
                game.adoptPitcher(theirs, count, sport)
                kept.pageSoftball = if (softball && total != null) total else NO_TOTAL
                // The watch's unsent changes were about the pitcher before.
                kept.acked = kept.seq
                confirmed(if (softball) 0 else count.toInt())
                news = News.PITCHER
                settled = true
            }
            // What it has by now needn't be said again.
            kept.changes =
                kept.changes
                    .split(";")
                    .filter { (it.substringBefore("/").toIntOrNull() ?: 0) > theirs }
                    .joinToString(";")
            if (theirs >= mine) kept.arms = b.arms
        } else {
            if (b.ended) {
                if (!kept.pageEnded && game.inProgress()) news = News.ENDED
                kept.pageEnded = true
            }
            kept.arms = ""
        }
        if (b.limit != null && theirs >= mine) game.setPitcher(name, b.limit, b.bands, sport)
        var inningChanged = false
        if (b.play.isEmpty() && b.inning != null && theirs >= mine && b.inning != kept.pageInning) {
            val turn = if (b.batsFirst && kept.pageInning != 0) b.inning - kept.pageInning else 0
            if (game.adoptInning(b.inning, turn)) {
                inningChanged = true
                if (news == News.NONE) news = News.INNING
            } else if (b.batsFirst && b.inning == 1 && (total ?: 0.0) == 0.0 && !game.inProgress()) {
                game.endFielding()
            }
            kept.pageInning = b.inning
        }
        // Baseball counts follow the page once settled.
        val count = game.play.count
        val inning = game.play.inning
        if (!softball && total != null && theirs >= mine && settled) {
            if (game.adoptCount(total) && news == News.NONE) news = News.COUNT
            confirmed(total.toInt())
        }
        // The at-bat, after the count its pitches made.
        if (b.play.isNotEmpty() && b.inning != null && theirs >= mine && settled) {
            // Past its last inning, it stays where it was: extra innings start there.
            val extra = b.inning == kept.pageInning && game.inning() > b.inning
            val did = game.adoptPlay(b.play, b.inning, b.batsFirst, game.play.count - count)
            if (did != News.NONE && news < News.PITCHER) news = if (extra) News.EXTRA else did
            kept.pageInning = b.inning
            inningChanged = game.play.inning != inning
        }
        if (b.score.isNotEmpty() && theirs >= mine && settled) game.adoptScore(b.score) // seen, not said
        // Softball innings follow the page, once we're in the inning they're for.
        if (softball && total != null && theirs >= mine && (total != kept.pageSoftball || inningChanged)) {
            kept.pageSoftball = total
            if (game.adoptCount(total) && news == News.NONE) news = News.COUNT
        }
        // It keeps sides once it hears that the watch does: said once, unasked.
        if (live && b.play.isEmpty() && settled && !saidPlay) {
            saidPlay = true
            kept.seq++
        }
        // A count for the pitcher before a pick isn't taken here, so isn't heard.
        val pickUnheard = theirs < mine && kept.changes.isNotEmpty()
        val nothingToSettle = (softball || total == null) && b.play.isEmpty()
        if (!pickUnheard && (nothingToSettle || theirs < mine || settled)) kept.applied = max(kept.applied, relaySeq)
        return news
    }

    /**
     * Hear what the page says, for as long as it's [on]: in front with the
     * screen on. The relay holds each request up to 25 s, so this costs one
     * request a wait, not one a second. Off, sends still go.
     */
    fun listen(on: Boolean) {
        listening?.cancel()
        listening = if (on) scope.launch { while (true) delay(poll(POLL_WAIT_S)) } else null
    }

    /** Ask once, without waiting, and send: for a dimmed screen, about once a minute. Returns when that's done. */
    suspend fun check() {
        if (listening?.isActive == true || kept.id.isEmpty()) return
        listening = scope.launch { poll(0) }
        listening?.join()
        sendAll()
    }

    /** One request. Returns how long to leave it before the next, in ms. */
    private suspend fun poll(waitS: Int): Long {
        try {
            if (kept.id.isEmpty()) {
                // Not linked: ask for a link and its code.
                val made = request<NewLink>("POST", "links", "", SEND_MS)
                kept.id = made.id
                kept.token = made.token
                kept.code = made.code
                rewind()
                save()
                state = State.OK // the relay answered: not "No signal" beside the code
                onChange(News.NONE)
            }
            val to = kept.id
            val data = request<Messages>("GET", "links/$to/messages?after=${kept.after}&wait=$waitS", kept.token, (waitS + 10) * 1000L)
            if (kept.id != to) return 0 // unlinked while it waited
            become(State.OK) // a poll answered: the relay is there
            val shown = kept.code
            kept.code = if (data.paired) "" else data.code
            if (kept.code != shown) {
                save()
                onChange(News.NONE)
                sendLatest()
            }
            if (data.latest < kept.after) {
                rewind() // the relay restarted: its numbers began again
                return 0
            }
            // Each says where the page stands now, so only the newest counts: an
            // older one could bring back a game reset here. A game that ended
            // before it still ended, unless the next one is under way.
            val last = data.messages.lastOrNull()
            if (last != null) {
                kept.after = max(kept.after, last.seq)
                val ended = !last.body.live && data.messages.any { it.body.ended }
                val news = received(if (ended) last.body.copy(ended = true) else last.body, last.seq)
                save()
                onChange(news)
            }
            sendLatest()
            return if (last != null) 0 else 250 // never 0 ms on an empty answer: it would spin
        } catch (e: IOException) {
            if (gone(e) && kept.id.isNotEmpty()) {
                unlink()
                return 0
            }
            become(State.OFFLINE)
            return if (e is RelayError && e.status == 429) 60_000 else 3000 // too many tries: a minute
        }
    }

    private fun rewind() {
        kept.after = 0
        kept.lastPost = 0
        kept.applied = 0
    }

    /** The game changed on the watch: send it. Caller redraws. */
    fun changed() {
        kept.seq++
        save()
        sendLatest()
    }

    /**
     * A change just made in [Game]: [to] came in ("-12": came back) for one with
     * [was] pitches, last seen in [inning]. [changed] sends it.
     */
    fun picked(
        to: String,
        was: Int,
        inning: Int,
    ) {
        kept.changes += "${if (kept.changes.isEmpty()) "" else ";"}${game.pitcher.number}/$to/$was/$inning"
        // Their count goes on here: not offered again until Dugout Relief has it.
        val no = to.removePrefix("-")
        kept.arms = arms.split(";").filterNot { it.startsWith("$no/") }.joinToString(";")
        kept.pageSoftball = game.play.inningsPitched.toDouble() // said already: not news
        unnamePitcher()
    }

    // "@0" was the pitcher before.
    private fun unnamePitcher() {
        kept.names =
            kept.names
                .split(";")
                .filterNot { it.startsWith("@0=") }
                .joinToString(";")
    }

    /** The short name for number [no], or else for that [spot]; "" without one. */
    fun nameOf(
        no: String,
        spot: Int = NO_SPOT,
    ): String {
        val names = kept.names.split(";")
        val said = names.find { no.isNotEmpty() && it.startsWith("$no=") } ?: names.find { it.startsWith("@$spot=") }
        return said?.substringAfter("=") ?: ""
    }

    /** A new game here: the last one's picks and list go with it. [changed] sends it. */
    fun newGame() {
        kept.arms = ""
        kept.changes = ""
        kept.names = ""
        kept.limits = ""
    }

    /**
     * Drop unsent changes without telling the relay. Caller redraws. False when
     * one had already left: that can't be called back.
     *
     * [rewind], for Reset game: also start the relay's numbers over, so the next
     * poll catches up fresh. Not for a game that ended, which would ask again.
     */
    fun discard(rewind: Boolean = true): Boolean {
        retryTimer?.cancel()
        retryTimer = null
        retryMs = RETRY_FIRST_MS
        kept.acked = kept.seq
        kept.appCount = 0
        kept.appTime = 0
        newGame()
        if (rewind) {
            rewind()
            kept.pageInning = 0
            kept.pageEnded = false
            kept.pageSoftball = NO_TOTAL
        }
        save()
        return !inFlight
    }

    /** The menu's Unlink: here at once, and on the relay when it can be reached. */
    fun forget() {
        if (linked) {
            val path = "links/${kept.id}"
            val token = kept.token
            scope.launch {
                try {
                    withTimeoutOrNull(SEND_MS) { relay.call("DELETE", path, token, null) }
                } catch (_: IOException) {
                    // It goes by itself once the page stops using it.
                }
            }
        }
        val on = listening?.isActive == true
        unlink()
        listen(on) // a new code now, not when the old link's poll gives up
    }

    private companion object {
        const val KEY = "link"
        const val RETRY_FIRST_MS = 1000L
        const val RETRY_MAX_MS = 30_000L

        // A send gives up soon, so a relay that's gone shows as No signal; a poll
        // waits out the relay's hold.
        const val SEND_MS = 10_000L
        const val POLL_WAIT_S = 25
        const val CHANGES_MAX = 4 // the relay takes one more, for a pick taken back
        const val NO_TOTAL = -1.0
        const val NO_SPOT = -1
        val json =
            Json {
                ignoreUnknownKeys = true
                coerceInputValues = true // null is the same as not said
            }
    }
}
