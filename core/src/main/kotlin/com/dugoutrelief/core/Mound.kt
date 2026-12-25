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
    RESET("Reset game?", "Reset"),
    ENDED("Game ended?", "Close"),
    PITCHER("New pitcher?", "Start"),
    UNLINK("Unlink phone?", "Unlink"),
}

/** What a line of the menu does. */
enum class Act { TURN, RUN, UNDO, HIT_BY_PITCH, OUT, MINUS, PITCHER, PHONE, NEW, RESET, UNLINK, PICK }

/** [arm]: for [Act.PICK], who comes in, as Dugout Relief said it. */
data class Row(
    val act: Act,
    val label: String,
    val arm: String = "",
)

/** Opens with the row [at] in the middle. */
data class Menu(
    val title: String,
    val rows: List<Row>,
    val at: Int = 0,
)

/** Our half, with the order from Dugout Relief: who's up, not the count. */
data class AtBat(
    val name: String,
    val number: String,
    /** [number] is on their back, not their spot in the order. */
    val uniform: Boolean,
    /** On deck and in the hole. */
    val next: List<Sentence>,
)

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
    /** Under the number: "of 85", and what hasn't been sent, or else the time left. */
    val under: List<String>,
    /** What comes next. */
    val sentences: List<Sentence>,
    val inning: String,
    val status: String,
    val noSignal: Boolean,
    /** Dugout Relief has claimed the code. */
    val linked: Boolean,
    val batting: Boolean,
    val atBat: AtBat?,
    val menu: Menu?,
    val prompt: Prompt?,
    val notice: String?,
    /** The corner just counted. */
    val lit: Pitch?,
    /** Keep the screen on: on a dimmed one the first tap may only wake it, and a pitch be lost. */
    val awake: Boolean,
    /** For the watch face, "#12: 18 of 85", so a number and never a name. null with no game under way. */
    val glance: String?,
    /** When the game last changed, in ms. */
    val changedAt: Long,
    /** How long Out? waits. */
    val outMs: Long = Mound.OUT_MS,
    /** [under] says what hasn't been sent. */
    val late: Boolean = false,
    /** "Us 3-5"; null until someone scores. */
    val score: String? = null,
    /** "22 min", when this game has a time limit. */
    val time: String? = null,
    /** [notice] in fewer words, where it doesn't fit. */
    val noticeShort: String? = null,
) {
    /** [time] in fewer words. */
    val timeShort: String? get() = time?.replace("Last inning ·", "Last ·")

    /** The score and the time on one line, longest first. Empty with neither. */
    val game: List<String>
        get() = listOf(time, timeShort).map { listOfNotNull(score, it).joinToString(" · ") }.filter { it.isNotEmpty() }.distinct()

    /** A time limit's warning in the fewest words, "15 min left"; null for any other notice. */
    val noticeLeast: String? get() = noticeShort?.let { "${it.substringAfter(" in ")} left" }
}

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
    /** How long to leave up what takes itself away after this many ms: longer for a coach using TalkBack. */
    private val patience: (Long) -> Long = { it },
    vibrate: (List<Long>) -> Unit,
) {
    private val game = Game(store, now)
    private val haptics = Haptics(scope, vibrate)
    private val link = Link(store, game, relay, scope, now, ::refresh)

    private var menu: Menu? = null
    private var prompt: Prompt? = null
    private var outMs = OUT_MS
    private var notice: String? = null
    private var noticeShort: String? = null
    private var lit: Pitch? = null
    private var awake = false
    private var inFront = false
    private var dim = false
    private var muted = false
    private val timers = mutableMapOf<String, Job>()
    private var limited = game.atLimit() // at the limit when last drawn
    private var looked = now() // when the time limits were last checked: what was due by then isn't news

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

    private fun atBat(): AtBat? {
        val p = game.play
        val order = game.batters
        if (!p.batting || order.isEmpty()) return null

        // The batter this many after the one up: their name, "#7", or "batter 3".
        fun batter(by: Int): String {
            val i = (p.up + by) % order.size
            return link.nameOf(order[i], i + 1).ifEmpty { if (order[i].isEmpty()) "batter ${i + 1}" else "#${order[i]}" }
        }
        val no = order[p.up]
        val onDeck = "On deck ${batter(1)}"
        return AtBat(
            name = link.nameOf(no, p.up + 1).ifEmpty { if (no.isEmpty()) "Batter ${p.up + 1}" else "At bat" },
            number = no.ifEmpty { "${p.up + 1}" },
            uniform = no.isNotEmpty(),
            next =
                if (order.size > 2) {
                    listOf("In the hole", "Then").map { Sentence(onDeck, "$it ${batter(2)}") }
                } else {
                    listOf(Sentence(onDeck))
                },
        )
    }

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
            muted -> "Vibration off"
            else -> score() ?: "Up to date"
        }

    private fun score() = game.score().takeIf { it != "0-0" }?.let { "Us $it" }

    private fun time() = timeLeft(link.limits, 0, now())?.show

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
    // matters more than "of 85", which the ring also shows. All well, the time left.
    private fun under(): List<String> {
        val limit = game.pitcher.limit
        val of =
            when {
                limit == 0 -> ""
                game.pitcher.sport == Sport.SOFTBALL -> "of $limit innings"
                else -> "of $limit"
            }
        val more = waiting().ifEmpty { listOfNotNull(time()) }
        return when {
            more.isEmpty() -> listOf(of)
            of.isEmpty() -> more
            else -> listOf("$of · ${more.first()}") + more.dropLast(1) + "$of · ${more.last()}" + more.last()
        }
    }

    private fun glance(): String? {
        val pr = game.pitcher
        return when {
            !game.inProgress() -> null
            pr.limit == 0 -> plural(game.play.count, "pitch", "pitches")
            else -> "${pr.name.ifEmpty {
                "Pitcher"
            }}: ${game.headline()} of ${pr.limit}${if (pr.sport == Sport.SOFTBALL) " innings" else ""}"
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
            linked = link.linked,
            batting = p.batting,
            atBat = atBat(),
            // Names may be turned off while the list is open.
            menu = menu?.let { m -> m.copy(rows = m.rows.map { if (it.act == Act.PICK) it.copy(label = armLabel(it.arm)) else it }) },
            prompt = prompt,
            notice = notice,
            lit = lit,
            awake = awake && !p.batting,
            glance = glance(),
            changedAt = game.changedAt,
            outMs = outMs,
            late = waiting().isNotEmpty(),
            score = score(),
            time = time(),
            noticeShort = noticeShort.takeIf { notice != null },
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
        if (p == Prompt.OUT) {
            outMs = patience(OUT_MS)
            later("prompt", outMs) { prompt = null }
        }
        redraw()
    }

    private fun say(
        words: String,
        short: String? = null,
    ) {
        notice = words
        noticeShort = short
        later("notice", patience(NOTICE_MS)) { notice = null }
        redraw()
    }

    // ── Actions ─────────────────────────────────────────────────────────────

    private fun wake() {
        awake = true
        later("awake", AWAKE_MS) { awake = false }
    }

    /** The coach did something: they've felt the alarm, and may be about to count. */
    private fun touched() {
        haptics.acknowledge()
        wake()
    }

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

    /** Said, not felt: a buzz means a pitch or a warning. */
    private fun run() {
        game.run()
        finish()
        say("Us ${game.score()}")
    }

    /** Undo and Take off 1 pitch: nothing to take back is said, not felt. */
    private fun takeBack(
        ok: Boolean,
        none: String,
    ) {
        if (!ok) return say(none)
        haptics.buzz(Haptics.UNDO)
        finish()
    }

    /** Our half to theirs, or back. */
    private fun turn() {
        if (game.play.batting) game.takeField() else game.endFielding()
        touched()
        finish()
    }

    /** A corner. In play, then the same corner again while it says Out: an out. */
    fun corner(type: Pitch) {
        touched()
        if (game.play.batting || menu != null || (prompt != null && prompt != Prompt.OUT)) return
        lit = type
        later("lit", LIT_MS) { lit = null }
        if (prompt == Prompt.OUT && type == Pitch.IN_PLAY) out() else pitch(type)
    }

    fun undo() {
        touched()
        if (!change()) takeBack(game.undo(), "Nothing to undo")
    }

    /** At bat, the next batter (1) or the one before (-1). No buzz: one would feel like a pitch counted. */
    fun step(by: Int) {
        touched()
        if (!game.play.batting || game.batters.isEmpty()) return
        game.step(by)
        link.changed()
        redraw()
    }

    fun takeField() {
        if (game.play.batting) turn()
    }

    /** The prompt's button. */
    fun accept() {
        touched()
        when (prompt) {
            null -> return
            Prompt.OUT -> out()
            Prompt.INNING -> turn()
            Prompt.NEW_GAME -> {
                game.newGame(!link.linked)
                link.newGame()
                finish()
            }
            Prompt.PITCHER -> {
                game.newPitcher()
                finish()
            }
            Prompt.UNLINK -> {
                ask(null)
                link.forget()
            }
            Prompt.RESET, Prompt.ENDED -> {
                val ended = prompt == Prompt.ENDED
                game.resetGame(ended || !link.linked)
                val unsent = link.discard(rewind = !ended)
                haptics.buzz(Haptics.UNDO)
                ask(null)
                say(
                    if (ended) {
                        "Game closed"
                    } else if (unsent) {
                        "Nothing sent"
                    } else {
                        "Game reset"
                    },
                )
            }
        }
    }

    /** Out of the menu, or "not yet" to a prompt. */
    fun dismiss() {
        touched()
        if (menu == null) return ask(null)
        menu = null
        redraw()
    }

    // ── The menu ────────────────────────────────────────────────────────────

    fun openMenu() {
        touched()
        val p = game.play
        val rows = mutableListOf<Row>()

        fun row(
            act: Act,
            label: String,
        ) = rows.add(Row(act, label))
        if (p.batting) {
            row(Act.TURN, "Take the field")
            row(Act.RUN, "We scored")
            row(Act.UNDO, "Undo") // in the field it's on the Mound
        } else {
            row(Act.TURN, "We're batting")
            row(Act.RUN, "They scored")
            row(Act.HIT_BY_PITCH, "Hit by pitch")
            row(Act.OUT, "Out, no pitch")
        }
        // Softball counts innings: Undo takes one back.
        if (game.pitcher.sport == Sport.BASEBALL) row(Act.MINUS, "Take off 1 pitch")
        // Linked, Dugout Relief says who can come in. Until it has, changes are made
        // there; the line stays, so the coach knows where it went.
        val pitcherRow = rows.size
        if (!link.linked || link.canPick) row(Act.PITCHER, "New pitcher") else row(Act.PHONE, "Change pitcher on phone")
        // Reset game in place of New game while counts haven't reached Dugout Relief.
        if (if (link.linked) link.waiting > 0 else game.inProgress()) row(Act.RESET, "Reset game") else row(Act.NEW, "New game")
        if (link.linked) row(Act.UNLINK, "Unlink phone")
        // The sentence says "Change pitchers": start there.
        val change = game.atLimit() && game.pitcher.sport == Sport.BASEBALL && !p.batterOpen && !p.batting
        menu = Menu("Menu", rows, if (change) pitcherRow else 0)
        redraw()
    }

    /** One who can come in, with what they have left. */
    private fun armLabel(arm: String): String {
        val a = arm.split("/")
        val limit = a[1].toInt()
        val left = limit - a[2].toInt()
        val who = link.nameOf(a[0]).ifEmpty { "#${a[0]}" }
        return when {
            limit == 0 -> who
            game.pitcher.sport == Sport.SOFTBALL -> "$who · ${plural(left, "inning", "innings")}"
            else -> "$who · $left left"
        }
    }

    /** Who can come in, best first. */
    private fun openPicker() {
        menu = Menu("New pitcher", arms().map { Row(Act.PICK, "", it) } + Row(Act.PHONE, "Others on phone"))
        redraw()
    }

    private fun arms() = link.arms.split(";").filter(String::isNotEmpty)

    /** Brings in [arm]; without one, takes a pick back: false when there's none. */
    private fun change(arm: String = ""): Boolean {
        val was = game.play.count
        val inning = game.lastInning()
        if (arm.isNotEmpty()) {
            game.pickPitcher(arm)
        } else if (!game.takeBackPick()) {
            return false
        }
        link.picked((if (arm.isEmpty()) "-" else "") + game.pitcher.name.drop(1), was, inning)
        val name = pitcherName()
        haptics.tick(Pitch.IN_PLAY)
        finish()
        say(if (arm.isEmpty()) "Back to ${name.ifEmpty { "pitcher" }}" else "$name pitching")
        return true
    }

    /** A line of the menu. */
    fun choose(row: Row) {
        touched()
        if (menu == null) return // two taps at once
        menu = null
        when (row.act) {
            Act.TURN -> turn()
            Act.RUN -> run()
            Act.UNDO -> undo()
            Act.HIT_BY_PITCH -> pitch(Pitch.HIT_BY_PITCH)
            Act.OUT -> out()
            Act.MINUS -> takeBack(game.minusOne(), "Count is 0")
            Act.NEW -> ask(Prompt.NEW_GAME)
            Act.RESET -> ask(Prompt.RESET)
            Act.UNLINK -> ask(Prompt.UNLINK)
            Act.PITCHER ->
                when {
                    !link.linked -> ask(Prompt.PITCHER)
                    link.canPick -> openPicker()
                    else -> say("Change on phone")
                }
            // Dugout Relief may have changed the list while it was open.
            Act.PICK ->
                when {
                    row.arm in arms() -> change(row.arm)
                    link.canPick -> openPicker()
                    else -> say("Change on phone")
                }
            Act.PHONE -> say("Change on phone")
        }
    }

    /** The app is in front ([on]) or not. Sends go on either way. */
    fun front(on: Boolean) {
        inFront = on
        link.listen(on && !dim)
        timers["minute"]?.cancel()
        if (!on) {
            menu = null // the count, next time
            return redraw()
        }
        wake()
        link.sendLatest()
        looked = now()
        // "4m ago" gets older, and the time left shorter.
        timers["minute"] =
            scope.launch {
                while (true) {
                    delay(60_000)
                    checkTime()
                }
            }
        val stale = game.inProgress() && game.changedAt > 0 && now() - game.changedAt > STALE_GAME_MS
        if (stale && prompt == null) ask(Prompt.NEW_GAME) else redraw()
    }

    /** A time limit that came near, or was reached, is said once. On this watch's clock, so with no signal too. */
    private fun checkTime() {
        val was = looked
        looked = now()
        val due = timeLeft(link.limits, was, looked)?.due.orEmpty()
        if (due.isEmpty()) return redraw()
        wake()
        haptics.buzz(Haptics.TIME)
        say(due.first(), due.last())
    }

    /** The watch dimmed the screen, or woke it. Dimmed, [tick] asks for news instead. */
    fun dimmed(on: Boolean) {
        if (on == dim) return
        dim = on
        link.listen(inFront && !on)
        if (on) menu = null else wake()
        redraw()
    }

    /** About once a minute while dimmed. Returns once it has heard and sent: the watch may sleep then. */
    suspend fun tick() {
        checkTime()
        if (dim) link.check()
    }

    /** Changes Dugout Relief doesn't have yet. */
    val unsent get() = link.linked && link.waiting > 0

    /** Send them, with the app closed. False: try again later. */
    suspend fun sendAll() = link.sendAll()

    /** The watch's settings keep this from buzzing, or let it again. */
    fun muted(on: Boolean) {
        muted = on
        redraw()
    }

    /** The link heard something: say what Dugout Relief changed, once. */
    private fun refresh(news: News) {
        if (news == News.NONE) return redraw()
        wake()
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
        if (news != News.COUNT) menu = null // what's in it goes by the side and the pitcher, and it would hide the prompt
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

        private const val NOTICE_MS = 2000L

        /** How long a corner stays lit. */
        const val LIT_MS = 120L

        /** Longer than between pitches. A mound visit may dim it. */
        const val AWAKE_MS = 60_000L
        private const val STALE_GAME_MS = 6 * 60 * 60 * 1000L // probably over
    }
}
