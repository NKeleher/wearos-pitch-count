package com.dugoutrelief.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.min

/** Asked over the count. [button] is what it does; swiping right means "not yet". */
enum class Prompt(
    val title: String,
    val button: String,
) {
    /** Not over the count: the In play corner turns into Out for a moment. */
    OUT("Out?", "Out"),
    INNING("Three outs", "We're batting"),
    NEW_GAME("New game?", "Start"),
    ENDED("Game ended?", "Close"),
}

/** WARN: two pitches or fewer from a rest day or the limit. LIMIT: at it, and nothing else. */
enum class Tone { GO, WARN, LIMIT }

data class Sentence(
    val first: String,
    val second: String = "",
)

/** What the screen shows. Where there are several wordings, the first that fits is the one. */
data class Shown(
    val name: String,
    val number: String,
    val ballsStrikes: String,
    val outs: Int,
    /** How much of the ring is filled, 0 to 1. */
    val fill: Float,
    /** Where the rest days are on it. */
    val notches: List<Float>,
    /** Of the ring and the sentence. */
    val tone: Tone,
    val atLimit: Boolean,
    /** Under the number: "of 85", and what hasn't been sent. */
    val under: List<String>,
    /** What comes next. */
    val sentences: List<Sentence>,
    val inning: String,
    val status: String,
    val noSignal: Boolean,
    val batting: Boolean,
    val prompt: Prompt?,
    val notice: String?,
    /** The corner just counted. */
    val lit: Pitch?,
)

/**
 * The Mound: one huge number, the pitcher's count (innings in softball), the
 * limit as a ring the count fills, and one plain sentence about what comes
 * next. This decides what it says and buzzes; the app draws [shown] and passes
 * on what the coach touches.
 *
 * From pebble-pitch-count's src/embeddedjs/mound.js.
 */
class Mound(
    store: Store,
    relay: Relay,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    vibrate: (List<Long>) -> Unit,
) {
    private val game = Game(store, now)
    private val haptics = Haptics(scope, vibrate)
    private val link = Link(store, game, relay, scope, now, ::refresh)

    private var prompt: Prompt? = null
    private var notice: String? = null
    private var lit: Pitch? = null
    private val timers = mutableMapOf<String, Job>()
    private var limited = game.atLimit() // at the limit when last drawn

    private val state = MutableStateFlow(look())
    val shown: StateFlow<Shown> = state.asStateFlow()

    private fun redraw() {
        limited = game.atLimit()
        state.value = look()
    }

    // ── What to say ─────────────────────────────────────────────────────────

    private fun plural(
        v: Int,
        one: String,
        many: String,
    ) = "$v ${if (v == 1) one else many}"

    private fun restWords(days: Int) = if (days == 0) "no rest day" else plural(days, "rest day", "rest days")

    /** The pitcher's name, or "#12"; "" for one with neither. */
    private fun pitcherName() = link.nameOf(game.pitcher.name.drop(1), 0).ifEmpty { game.pitcher.name }

    /** Longest first, and the color that goes with them. */
    private fun sentence(): Pair<List<Sentence>, Tone> {
        val p = game.play
        val pr = game.pitcher

        fun say(
            first: String,
            second: String = "",
            tone: Tone = Tone.GO,
        ) = listOf(Sentence(first, second)) to tone

        fun finish(
            tone: Tone,
            words: (String) -> Sentence,
        ) = listOf("Finish the batter", "Finish batter").map(words) to tone

        return when {
            p.batting -> say("We're batting")
            link.code.isNotEmpty() -> {
                val code = "${link.code.take(4)} ${link.code.drop(4)}"
                listOf(Sentence(code, "in Dugout Relief Settings"), Sentence(code, "in Dugout Settings")) to Tone.GO
            }
            !link.linked -> say("Getting a code")
            !link.live -> say("Start the game", "in Dugout Relief")
            pr.limit == 0 -> say("Open Dugout Relief", "for limits")
            pr.sport == Sport.SOFTBALL -> {
                val left = pr.limit - p.inningsPitched
                if (left <= 0) {
                    say("At the limit", "Finish the inning", Tone.LIMIT)
                } else {
                    say(plural(left, "inning left", "innings left"), tone = if (left == 1) Tone.WARN else Tone.GO)
                }
            }
            p.count >= pr.limit ->
                if (p.batterOpen) {
                    finish(Tone.LIMIT) { Sentence("At the limit", it) }
                } else {
                    say("At the limit", "Change pitchers", Tone.LIMIT)
                }
            // Little League: the batter can be finished, and rest goes by the count
            // when they came up.
            game.bandCrossedMidBatter() ->
                finish(Tone.WARN) { Sentence(it, "Still ${restWords(game.restDays(p.batterFirst))}") }
            else -> {
                val toLimit = pr.limit - p.count
                val band = game.nextBand(p.count)?.takeIf { it.pitch - p.count < toLimit }
                val to = if (band == null) toLimit else band.pitch - p.count
                say(
                    if (band == null) "$to to the limit" else "$to to ${restWords(band.days)}",
                    tone = if (to <= 2) Tone.WARN else Tone.GO,
                )
            }
        }
    }

    // The link to Dugout Relief, in a word or two. Not "sync": in Dugout Relief
    // that's the account feature.
    private fun status() =
        when {
            link.state == Link.State.OFFLINE -> "No signal" // how many wait shows under the count
            link.code.isNotEmpty() -> "Watch code" // as Dugout Relief calls it
            link.state == Link.State.WAITING && game.pitcher.limit == 0 -> "Not linked"
            link.state == Link.State.WAITING -> "Connecting"
            link.waiting > 0 -> "Sending"
            else -> "Up to date"
        }

    // What hasn't reached Dugout Relief, longest first: "3 waiting, last sent
    // 4m ago". Said when the link is down, or a change has been on its way for a
    // minute.
    private fun waiting(): List<String> {
        if (link.waiting == 0 || !link.linked) return emptyList()
        val age = if (link.appTime > 0) (now() - link.appTime) / 1000 else -1
        if (link.state != Link.State.OFFLINE && age < 60) return emptyList()
        val behind = game.play.count - link.appCount
        val short = if (behind > 0) "$behind waiting" else "Changes waiting" // an undo, an inning
        if (age < 60) return listOf(short)
        val ago = if (age < 3600) "${age / 60}m ago" else "${age / 3600}h ago"
        return listOf("$short, last sent $ago", "$short, $ago", short)
    }

    // "of 85", and what Dugout Relief has when it's behind: how old that is
    // matters more than "of 85", which the ring also shows.
    private fun under(): List<String> {
        val limit = game.pitcher.limit
        val of =
            when {
                limit == 0 -> ""
                game.pitcher.sport == Sport.SOFTBALL -> "of $limit innings"
                else -> "of $limit"
            }
        val late = waiting()
        return when {
            late.isEmpty() -> listOf(of)
            of.isEmpty() -> late
            else -> listOf("$of · ${late.first()}") + late.dropLast(1) + "$of · ${late.last()}" + late.last()
        }
    }

    private fun look(): Shown {
        val p = game.play
        val pr = game.pitcher
        val (sentences, tone) = sentence()
        val atLimit = game.atLimit()
        return Shown(
            name = pitcherName().ifEmpty { if (pr.number > 0) "New pitcher" else "Pitcher" },
            number = "${game.headline()}",
            ballsStrikes = "${p.balls}-${p.strikes}",
            outs = p.outs,
            fill = if (pr.limit == 0) 0f else min(game.headline(), pr.limit).toFloat() / pr.limit,
            notches =
                if (pr.sport == Sport.SOFTBALL) {
                    emptyList()
                } else {
                    game.bands.filter { it.pitch < pr.limit }.map { it.pitch.toFloat() / pr.limit }
                },
            tone = if (atLimit) Tone.LIMIT else tone, // red whatever the sentence is about
            atLimit = atLimit,
            under = under(),
            sentences = sentences,
            inning = "Inn ${game.inning()}",
            status = status(),
            noSignal = link.state == Link.State.OFFLINE,
            batting = p.batting,
            prompt = prompt,
            notice = notice,
            lit = lit,
        )
    }

    // ── Prompts, notices and lit corners ────────────────────────────────────

    /** Run [clear] after [ms], unless [name] is set again before. */
    private fun later(
        name: String,
        ms: Long,
        clear: () -> Unit,
    ) {
        timers[name]?.cancel()
        timers[name] =
            scope.launch {
                delay(ms)
                clear()
                redraw()
            }
    }

    private fun ask(p: Prompt?) {
        prompt = p
        timers["prompt"]?.cancel()
        // No answer to Out? in time: not an out.
        if (p == Prompt.OUT) later("prompt", OUT_MS) { prompt = null }
        redraw()
    }

    private fun say(words: String) {
        notice = words
        later("notice", 2000) { notice = null }
        redraw()
    }

    // ── Actions ─────────────────────────────────────────────────────────────

    /** Every change: clear any prompt, tell Dugout Relief, then show it. */
    private fun finish(ev: Event = Event.NONE) {
        link.changed()
        ask(
            when (ev) {
                Event.THREE_OUTS -> Prompt.INNING
                Event.ASK_OUT -> Prompt.OUT
                Event.NONE -> null
            },
        )
    }

    private fun pitch(type: Pitch) {
        val limit = game.pitcher.limit
        val soft = game.pitcher.sport == Sport.SOFTBALL
        val before = game.headline()
        val ev = game.pitch(type)
        val count = game.headline()
        val more = limit > 0 && count > before
        when {
            // Softball alarms again at each inning past the limit.
            more && count >= limit && (soft || before < limit) -> haptics.limit()
            more && game.bands.any { it.pitch in before + 1..count } -> haptics.buzz(Haptics.BAND)
            more && min(game.nextBand(count)?.pitch ?: limit, limit) - count == (if (soft) 1 else 2) ->
                haptics.buzz(Haptics.NEAR)
            else -> haptics.tick(type)
        }
        finish(ev)
    }

    private fun out() {
        haptics.tick(Pitch.FOUL)
        finish(game.out())
    }

    /** Our half to theirs, or back. */
    private fun turn() {
        if (game.play.batting) game.takeField() else game.endFielding()
        haptics.acknowledge()
        finish()
    }

    /** A corner. In play, then the same corner again while it says Out: an out. */
    fun corner(type: Pitch) {
        haptics.acknowledge()
        if (game.play.batting || (prompt != null && prompt != Prompt.OUT)) return
        lit = type
        later("lit", LIT_MS) { lit = null }
        if (prompt == Prompt.OUT && type == Pitch.IN_PLAY) out() else pitch(type)
    }

    /** Nothing to take back is said, not felt. */
    fun undo() {
        haptics.acknowledge()
        if (!game.undo()) return say("Nothing to undo")
        haptics.buzz(Haptics.UNDO)
        finish()
    }

    fun takeField() {
        if (game.play.batting) turn()
    }

    /** The prompt's button. */
    fun accept() {
        haptics.acknowledge()
        when (prompt) {
            null -> return
            Prompt.OUT -> out()
            Prompt.INNING -> turn()
            Prompt.NEW_GAME -> {
                game.newGame(!link.linked)
                link.newGame()
                finish()
            }
            Prompt.ENDED -> {
                game.resetGame(true)
                link.discard(rewind = false)
                haptics.buzz(Haptics.UNDO)
                ask(null)
                say("Game closed")
            }
        }
    }

    /** "Not yet". */
    fun dismiss() {
        haptics.acknowledge()
        ask(null)
    }

    /** The app is in front ([on]) or not. Sends go on either way. */
    fun front(on: Boolean) {
        link.listen(on)
        timers["minute"]?.cancel()
        if (!on) return
        link.sendLatest()
        // "4m ago" gets older.
        timers["minute"] =
            scope.launch {
                while (true) {
                    delay(60_000)
                    redraw()
                }
            }
        val stale = game.inProgress() && game.changedAt > 0 && now() - game.changedAt > STALE_GAME_MS
        if (stale && prompt == null) ask(Prompt.NEW_GAME) else redraw()
    }

    /** The link heard something: say what Dugout Relief changed, once. */
    private fun refresh(news: News) {
        if (news == News.NONE) return redraw()
        val hit = game.atLimit() && !limited
        // A pitch on the phone is seen, not felt, unless it reaches the limit.
        if (news == News.BATTER) {
            if (hit) {
                haptics.limit()
            } else if (!game.atLimit()) {
                haptics.acknowledge()
            }
            val asked = prompt?.takeIf { it > Prompt.INNING }
            return ask(asked ?: if (game.play.outs > 2 && !game.play.batting) Prompt.INNING else null)
        }
        haptics.acknowledge()
        if (news == News.ENDED) {
            haptics.buzz(Haptics.BAND)
            return ask(Prompt.ENDED)
        }
        // A new pitcher may come in at theirs: not news to buzz for.
        if (hit && news != News.PITCHER) haptics.limit() else haptics.tick(Pitch.IN_PLAY)
        if (news != News.COUNT) ask(null)
        say(
            when (news) {
                News.INNING -> "Inning ${game.inning()}"
                News.SIDE -> if (game.play.batting) "Batting" else "In the field"
                News.COUNT -> "New count"
                News.EXTRA -> "Extras on phone"
                else -> "New pitcher"
            },
        )
    }

    companion object {
        /** How long Out? waits. */
        const val OUT_MS = 2500L

        /** How long a corner stays lit. */
        const val LIT_MS = 120L
        private const val STALE_GAME_MS = 6 * 60 * 60 * 1000L // probably over
    }
}
