package com.dugoutrelief.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

enum class Pitch { BALL, STRIKE, FOUL, IN_PLAY, HIT_BY_PITCH }

/** What a change led to, for the screen to ask about. ASK_OUT: a ball in play, was it an out? */
enum class Event { NONE, ASK_OUT, THREE_OUTS }

enum class Sport { BASEBALL, SOFTBALL }

/** What Dugout Relief changed, for the screen to say once. Later ones matter more. */
enum class News { NONE, BATTER, INNING, SIDE, COUNT, EXTRA, PITCHER, ENDED }

/** The pitch where rest goes up, and to how many days. */
data class Band(
    val pitch: Int,
    val days: Int,
)

@Serializable
data class Play(
    /** Pitches by the current pitcher, this game. */
    var count: Int = 0,
    /** The pitch number of the current (or last) batter's first pitch. */
    var batterFirst: Int = 0,
    var balls: Int = 0,
    var strikes: Int = 0,
    var outs: Int = 0,
    /** The innings we field, from 1. */
    var inning: Int = 1,
    /** Softball: innings this pitcher threw in. */
    var inningsPitched: Int = 0,
    /** A batter has seen a pitch and is still up. */
    var batterOpen: Boolean = false,
    var pitchedThisInning: Boolean = false,
    /** Our half at the plate: pitches don't count. */
    var batting: Boolean = false,
    /** The first Take the field keeps inning 1. */
    var fieldedYet: Boolean = false,
    /** Who's at bat, from 0, or who leads off while we field. */
    var up: Int = 0,
    /** How far [up] has gone from the leadoff batter; 0, no one has batted. */
    var batted: Int = 0,
    /** Runs, ours and theirs. */
    var us: Int = 0,
    var them: Int = 0,
)

/** What Dugout Relief says about the pitcher. */
@Serializable
data class Pitcher(
    /** "#12", or "" for one with no number. */
    var name: String = "",
    /** 0: not heard yet. */
    var limit: Int = 0,
    /** "21:1,36:2,51:3,66:4": see [Band]. */
    var bandsRaw: String = "",
    var sport: Sport = Sport.BASEBALL,
    /** Counts pitching changes, so the phone and the watch know who's meant. */
    var number: Int = 0,
)

/**
 * [show]: what the screen says of a time limit. [due]: what came near or was
 * reached since the last look, and in fewer words for a small watch.
 */
data class TimeLeft(
    val show: String,
    val due: List<String>,
)

/**
 * Time left, from Dugout Relief's [limits]: "1800000000,1800000900,30,15,5" is
 * no new inning after, the hard stop (seconds since 1970, "" for none; the stop
 * is always the later), and the minutes to warn at. Only the next limit counts.
 * [was] and [now] are in ms. null without limits. The same rules as Dugout
 * Relief's gameClock.ts.
 */
fun timeLeft(
    limits: String,
    was: Long,
    now: Long,
): TimeLeft? {
    if (limits.isEmpty()) return null
    val a = limits.split(",")
    val stop = a[1].toLongOrNull()?.times(1000)
    var at = a[0].toLongOrNull()?.times(1000)
    var words = "No new inning"
    var past = 0L
    var due = emptyList<String>()
    if (stop != null && (at == null || now >= at)) {
        if (at != null && at > was) due = listOf(words)
        past = at ?: 0
        at = stop
        words = "Hard stop"
    }
    if (at == null) return null
    val on = at > now
    val left = "${ceil((at - now) / 60_000.0).toInt()} min"
    val all =
        when {
            on -> listOf("$words in $left", if (at == stop) "Stop in $left" else "No new in $left")
            stop != null -> listOf("Time's up")
            else -> listOf(words)
        }
    for (min in listOf(0) + a.drop(2).mapNotNull(String::toIntOrNull)) {
        val t = at - min * 60_000L
        if (t > was && t <= now && t > past) due = all
    }
    return TimeLeft(
        when {
            !on -> if (stop != null) all.first() else "Last inning"
            past > 0 -> "Last inning · $left" // and says so until the stop
            at == stop -> "Stop $left"
            else -> left
        },
        due,
    )
}

/**
 * The game as the watch keeps it: the current pitcher's count, the batter at
 * the plate, outs and inning. Every pitch adds one to the count Dugout Relief
 * sees; what kind of pitch it was stays here, where it marks where each batter
 * started (Little League sets rest by the first pitch to the last batter).
 *
 * Pitches count only while we field. Three outs hands the game to our batters,
 * and nothing counts until the coach takes the field again.
 *
 * A port of pebble-pitch-count's src/embeddedjs/game.js, name for name.
 */
class Game(
    private val store: Store,
    private val now: () -> Long,
) {
    var play = Play()
        private set
    val pitcher = Pitcher()
    var bands: List<Band> = emptyList()
        private set

    /** Who bats, from Dugout Relief: uniform numbers in order, "" for none. */
    var batters: List<String> = emptyList()
        private set

    /** In ms; 0 never. */
    var changedAt = 0L
        private set

    // Newest last.
    private var undoStack: List<Play> = emptyList()

    // The game before a pick, until the new pitcher throws.
    private var before: Before? = null

    // We bat first each inning (the away team), so batting starts one.
    private var away = false

    private class Before(
        val play: Play,
        val undoStack: List<Play>,
        val pitcher: Pitcher,
    )

    @Serializable
    private data class Saved(
        val play: Play,
        val undo: List<Play>,
        val pitcher: Pitcher,
        val batters: List<String>,
        val away: Boolean,
        val changedAt: Long,
    )

    init {
        load()
    }

    private fun write(touch: Boolean) {
        if (touch) changedAt = now()
        store[KEY] = json.encodeToString(Saved(play, undoStack, pitcher, batters, away, changedAt))
    }

    private fun load() {
        val saved =
            try {
                json.decodeFromString<Saved>(store[KEY] ?: return).also { parseBands(it.pitcher.bandsRaw) }
            } catch (_: RuntimeException) {
                return // not one of ours: start fresh
            }
        play = saved.play
        undoStack = saved.undo
        changedAt = saved.changedAt
        batters = saved.batters
        away = saved.away
        pitcher.number = saved.pitcher.number
        setPitcher(saved.pitcher.name, saved.pitcher.limit, saved.pitcher.bandsRaw, saved.pitcher.sport, persist = false)
    }

    private fun dropHistory() {
        undoStack = emptyList()
        before = null
    }

    private fun pushUndo() {
        undoStack = undoStack.takeLast(UNDO_MAX - 1) + play.copy()
    }

    private fun endBatter() {
        play.balls = 0
        play.strikes = 0
        play.batterOpen = false // batterFirst keeps the last batter's start
    }

    /** Ignored while we bat: the screen says so before it gets here. */
    fun pitch(type: Pitch): Event {
        if (play.batting) return Event.NONE
        pushUndo()
        before = null
        play.fieldedYet = true
        if (play.count < COUNT_MAX) play.count++
        if (!play.batterOpen) {
            play.batterFirst = play.count
            play.batterOpen = true
        }
        if (!play.pitchedThisInning) {
            play.pitchedThisInning = true
            play.inningsPitched++
        }
        var ev = Event.NONE
        when (type) {
            Pitch.BALL -> if (++play.balls >= 4) endBatter() // a walk

            Pitch.STRIKE ->
                if (++play.strikes >= 3) {
                    endBatter() // a strikeout
                    if (play.outs < 3) play.outs++
                    if (play.outs >= 3) ev = Event.THREE_OUTS
                }

            Pitch.FOUL -> if (play.strikes < 2) play.strikes++

            Pitch.IN_PLAY -> {
                endBatter()
                ev = Event.ASK_OUT
            }

            Pitch.HIT_BY_PITCH -> endBatter()
        }
        write(true)
        return ev
    }

    /** An out with no pitch, or "yes" to Out? */
    fun out(): Event {
        if (play.batting) return Event.NONE
        pushUndo()
        if (play.outs < 3) play.outs++
        write(true)
        return if (play.outs >= 3) Event.THREE_OUTS else Event.NONE
    }

    /** A run for whoever is at bat. */
    fun run() {
        pushUndo()
        if (play.batting) play.us = min(play.us + 1, RUNS_MAX) else play.them = min(play.them + 1, RUNS_MAX)
        write(true)
    }

    /** The runs, ours first: "3-5". */
    fun score() = "${play.us}-${play.them}"

    /** Dugout Relief's runs, as [score] writes them. */
    fun adoptScore(text: String) {
        if (text == score()) return
        val a = text.split("-").map(String::toInt)
        play.us = a[0]
        play.them = a[1]
        dropHistory()
        write(true)
    }

    /** A pitch counted by mistake; false at 0. */
    fun minusOne(): Boolean {
        if (play.count == 0) return false
        pushUndo()
        play.count--
        if (play.batterFirst > play.count) {
            // The pitch taken off was the batter's first: no batter has started.
            play.batterFirst = play.count
            if (play.balls == 0 && play.strikes == 0) play.batterOpen = false
        }
        write(true)
        return true
    }

    /** Three outs: our batters are up. */
    fun endFielding() {
        if (play.batting) return
        pushUndo()
        play.batting = true
        // Batting first, before a pitch, an out or a run of theirs, isn't
        // fielding: inning 1 is next.
        if (play.outs > 0 || play.them > 0) play.fieldedYet = true
        // Softball's page goes by its schedule: it says when we bat first.
        if (!play.fieldedYet && pitcher.sport == Sport.BASEBALL) away = true
        play.outs = 0
        endBatter()
        write(true)
    }

    fun takeField() {
        if (!play.batting) return
        pushUndo()
        leadOff()
        play.batting = false
        // A team that bats first fields inning 1 next; everyone else moves on.
        if (play.fieldedYet) play.inning++
        play.outs = 0
        endBatter()
        play.pitchedThisInning = false
        write(true)
    }

    /** The batter [by] places on (-1: back) is up. Not one to undo: going back is. Needs an order. */
    fun step(by: Int) {
        play.up = (play.up + by).mod(batters.size)
        play.batted += by
        write(true)
    }

    // The last out was most likely the batter's: the next one leads off. Not
    // when we field first after all, and no one has batted.
    private fun leadOff() {
        if (batters.isNotEmpty() && (play.fieldedYet || play.batted != 0)) step(1)
    }

    /**
     * The order from Dugout Relief. Whoever is up stays up, by number; without
     * one, or once they've left, the spot does. [another] game starts at the top.
     */
    fun setOrder(
        raw: String,
        another: Boolean = false,
    ) {
        if (raw == batters.joinToString(",") && !another) return
        val next = if (raw.isEmpty()) emptyList() else raw.split(",")

        fun moved(p: Play): Play {
            if (another) return p.copy(up = 0, batted = 0)
            val no = batters.getOrNull(p.up)
            val at = next.indexOf(no)
            return when {
                !no.isNullOrEmpty() && at >= 0 && at == next.lastIndexOf(no) -> p.copy(up = at)
                next.isNotEmpty() && p.up >= next.size -> p.copy(up = 0)
                else -> p
            }
        }
        play = moved(play)
        undoStack = undoStack.map(::moved)
        batters = next
        write(false)
    }

    // A new pitcher can't be undone: Dugout Relief may already have taken the
    // change, and the two would then disagree about who is pitching.
    private fun resetPitcherPlay() {
        play.count = 0
        play.batterFirst = 0
        play.batterOpen = false
        play.inningsPitched = 0
        play.pitchedThisInning = false
        dropHistory()
    }

    /** Also drops the undo history. The batter's balls and strikes carry over. */
    fun newPitcher() {
        resetPitcherPlay()
        pitcher.number++
        pitcher.name = "" // Dugout Relief names them once it knows
        write(true)
    }

    private fun bringIn(
        name: String,
        limit: Int,
        bands: String,
    ) {
        pitcher.number++
        setPitcher(name, limit, bands, pitcher.sport, persist = false)
        write(true)
    }

    /** Bring in a pitcher Dugout Relief said can come in: "7/85/0/21:1,36:2". */
    fun pickPitcher(arm: String) {
        val a = arm.split("/")
        val was = Before(play, undoStack, pitcher.copy())
        play = play.copy()
        resetPitcherPlay()
        before = was
        if (pitcher.sport == Sport.SOFTBALL) play.inningsPitched = a[2].toInt() else play.count = a[2].toInt()
        bringIn("#${a[0]}", a[1].toInt(), a[3])
    }

    /**
     * Take a pick back, before a pitch. A change of its own to Dugout Relief,
     * which may already have the pick: so the number goes up again.
     */
    fun takeBackPick(): Boolean {
        val was = before
        if (was == null || undoStack.isNotEmpty()) return false
        before = null
        // Our batters went on meanwhile, and runs may have scored.
        play = was.play.copy(up = play.up, batted = play.batted, us = play.us, them = play.them)
        undoStack = was.undoStack
        bringIn(was.pitcher.name, was.pitcher.limit, was.pitcher.bandsRaw)
        return true
    }

    /** The last inning this pitcher threw in; 0 for none. */
    fun lastInning(): Int =
        when {
            before != null -> 0
            play.pitchedThisInning -> play.inning
            play.count > 0 -> play.inning - 1
            else -> 0
        }

    private fun clear(
        number: Int,
        clearLimits: Boolean,
    ) {
        play = Play()
        dropHistory()
        away = false
        pitcher.number = number
        pitcher.name = ""
        if (clearLimits) setPitcher("", 0, "", Sport.BASEBALL, persist = false)
    }

    /**
     * Not linked ([clearLimits]), the count of pitchers starts over: the first
     * is no "New pitcher". Linked, Dugout Relief must see a number it hasn't.
     */
    fun newGame(clearLimits: Boolean) {
        clear(if (clearLimits) 0 else pitcher.number + 1, clearLimits)
        write(true)
    }

    /** Throw away the watch's saved game without sending anything to Dugout Relief. */
    fun resetGame(clearLimits: Boolean) {
        clear(0, clearLimits)
        changedAt = 0
        write(false)
    }

    /** A count, an out or an inning is in play: worth a "New game?". */
    fun inProgress() =
        play.count > 0 || play.inningsPitched > 0 || play.inning > 1 || play.outs > 0 || play.batting || play.us + play.them > 0

    fun undo(): Boolean {
        val back = undoStack.lastOrNull() ?: return false
        undoStack = undoStack.dropLast(1)
        // Who's up is only taken back with the Take the field that moved it on.
        play = if (play.batting || !back.batting) back.copy(up = play.up, batted = play.batted) else back.copy()
        write(true)
        return true
    }

    // Dugout Relief's view. Adopting its count or inning drops the undo
    // history, since the watch's earlier states no longer describe the
    // pitcher's game.

    /** Its count: pitches, or softball's innings (outs / 3, so not always whole). */
    fun adoptCount(total: Double): Boolean {
        if (pitcher.sport == Sport.SOFTBALL) {
            val inns = min(ceil(total - 1e-6).toInt(), COUNT_MAX)
            val partial = inns > floor(total + 1e-6).toInt()
            val changed = inns != play.inningsPitched
            val nextFielded = inns > 0 || play.fieldedYet
            val nextPitched = if (changed) partial else partial || play.pitchedThisInning
            if (!changed && nextFielded == play.fieldedYet && nextPitched == play.pitchedThisInning) return false
            play.inningsPitched = inns
            play.fieldedYet = nextFielded
            play.pitchedThisInning = nextPitched
            if (changed) dropHistory()
            write(changed)
            return changed
        }
        val count = total.toInt().coerceIn(0, COUNT_MAX)
        if (count == play.count) {
            if (count > 0 && !play.fieldedYet) {
                play.fieldedYet = true
                write(false)
            }
            return false
        }
        play.count = count
        if (count > 0) play.fieldedYet = true
        if (play.batterFirst > play.count) play.batterFirst = play.count
        dropHistory()
        write(true)
        return true
    }

    /**
     * The inning as Dugout Relief numbers it: `play.inning` is the last one we
     * fielded, and an away team at bat has begun the next.
     */
    fun inning() = play.inning + if (away && play.batting && play.fieldedYet) 1 else 0

    /**
     * The at-bat for Dugout Relief, "0/2/1/1/4": side (1: batting), balls,
     * strikes, outs and who's up, from 0. 99 without an order: no one it knows.
     */
    fun atBat() =
        listOf(if (play.batting) 1 else 0, play.balls, play.strikes, play.outs, if (batters.isEmpty()) NO_ONE else play.up)
            .joinToString("/")

    /**
     * Dugout Relief's at-bat, as [atBat] writes it, in its inning. After its
     * count, which that changed by [added]. Returns what changed: nothing, the
     * batter, the inning, or the side.
     */
    fun adoptPlay(
        text: String,
        inn: Int,
        batsFirst: Boolean = false,
        added: Int = 0,
    ): News {
        val was = away
        away = batsFirst
        val a = text.split("/").map(String::toInt)
        val bat = a[0] == 1
        val balls = a[1]
        val strikes = a[2]
        val n = batters.size
        val up = if (n == 0) NO_ONE else a[4] // as atBat() has it: our own coming back isn't news
        // When this batter came up, seen from their count. A new one, for certain or
        // maybe: more came than they've seen, so the last pitch before was someone
        // else's. Maybe not (fouls), but a later start never shows too little rest.
        val seen = balls + strikes
        val start = max(1, play.count - seen + 1)
        if (seen > 0 && !bat) {
            if (added < 0) {
                play.batterFirst = min(if (play.batterFirst == 0) start else play.batterFirst, start)
            } else if (!play.batterOpen || balls < play.balls || strikes < play.strikes || added > seen) {
                play.batterFirst = start
            }
        }
        val same = inning() == inn
        if (same && listOf(a[0], balls, strikes, a[3], up).joinToString("/") == atBat()) {
            if (added != 0 || away != was) write(false)
            return if (added == 1) News.BATTER else News.NONE // a foul with two strikes, or +1
        }
        val turned = bat != play.batting
        dropHistory()
        if (up < n) {
            // One back is Previous; anything else went on, past the end or not.
            val on = (up - play.up + n) % n
            play.up = up
            play.batted += if (on == n - 1 && n > 2) -1 else on
        }
        val last = if (bat && away && inn > 1) inn - 1 else inn
        if (last != play.inning) play.pitchedThisInning = false
        play.inning = last
        if (bat || inn > 1) play.fieldedYet = !(bat && away && inn == 1)
        play.batterOpen = seen > 0
        play.balls = balls
        play.strikes = strikes
        play.outs = a[3]
        play.batting = bat
        write(true)
        return when {
            turned -> News.SIDE
            same -> News.BATTER
            else -> News.INNING
        }
    }

    /**
     * The inning changed on a page that sends no at-bat (forward or back).
     * [turn], only when we bat first: 1, it went on, so we're up, and Take the
     * field is what adds the inning here; -1, it went back, so we're in the
     * field. Going on to a half that's already begun or over here is old news.
     */
    fun adoptInning(
        to: Int,
        turn: Int = 0,
    ): Boolean {
        val inn = to.coerceIn(1, 99)
        val bat = turn > 0
        val last = if (bat) inn - 1 else inn
        if (turn != 0) away = true
        val old =
            if (bat) {
                play.inning + (if (play.batting && play.fieldedYet) 1 else 0) >= inn
            } else {
                last == play.inning && !(turn != 0 && play.batting)
            }
        if (old) return false
        if (!bat && play.batting && inn > play.inning) leadOff()
        if (last != play.inning) play.pitchedThisInning = false
        play.inning = last
        if (inn > 1) play.fieldedYet = true
        play.outs = 0
        play.batting = bat
        endBatter()
        dropHistory()
        write(true)
        return true
    }

    /**
     * Dugout Relief changed pitchers itself (on the phone). The same number:
     * its own stands over a pick made here.
     */
    fun adoptPitcher(
        number: Int,
        total: Double,
        sport: Sport = Sport.BASEBALL,
    ): Boolean {
        if (number < pitcher.number) return false
        resetPitcherPlay()
        pitcher.number = number
        pitcher.name = ""
        pitcher.sport = sport
        adoptCount(total)
        write(true)
        return true
    }

    fun setPitcher(
        name: String,
        limit: Int,
        bands: String,
        sport: Sport,
        persist: Boolean = true,
    ) {
        val was = pitcher.copy()
        pitcher.name = name.take(NAME_LEN)
        pitcher.limit = limit
        pitcher.sport = sport
        if (bands != pitcher.bandsRaw) {
            pitcher.bandsRaw = bands
            this.bands = parseBands(bands)
        }
        if (persist && pitcher != was) write(false)
    }

    private fun parseBands(raw: String): List<Band> {
        if (raw.isEmpty()) return emptyList()
        return raw
            .split(",")
            .map { part -> part.split(":").let { Band(it[0].toInt(), it[1].toInt()) } }
            .sortedBy(Band::pitch)
    }

    /** Rest days a count would mean (pitch-count leagues). */
    fun restDays(pitches: Int) = bands.lastOrNull { pitches >= it.pitch }?.days ?: 0

    /** The next band above [count], if any is left. */
    fun nextBand(count: Int) = bands.firstOrNull { it.pitch > count }

    /** The current batter has crossed a band since their first pitch. */
    fun bandCrossedMidBatter() = play.batterOpen && bands.any { play.batterFirst < it.pitch && it.pitch <= play.count }

    /** The pitcher has reached their limit for the day. */
    fun atLimit() = pitcher.limit > 0 && headline() >= pitcher.limit

    /** The number the big display shows: pitches, or innings in softball. */
    fun headline() = if (pitcher.sport == Sport.SOFTBALL) play.inningsPitched else play.count

    private companion object {
        const val KEY = "game"
        const val NAME_LEN = 15 // characters
        const val COUNT_MAX = 999
        const val RUNS_MAX = 99 // the relay takes two digits
        const val UNDO_MAX = 12
        const val NO_ONE = 99
        val json =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
            }
    }
}
