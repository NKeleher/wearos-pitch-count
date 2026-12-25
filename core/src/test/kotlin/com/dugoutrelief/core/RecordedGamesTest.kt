package com.dugoutrelief.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.zip.GZIPInputStream

/** Games played on the Pebble app's own rules (scripts/record-games.mjs): the same steps here end up the same. */
class RecordedGamesTest {
    private var store = MapStore()
    private var game = Game(store) { 1 }

    @Test
    fun `every recorded step matches Pebble`() {
        var steps = 0
        var number = 0
        val recent = ArrayDeque<String>()
        GZIPInputStream(javaClass.getResourceAsStream("/recorded-games.jsonl.gz")!!).bufferedReader().forEachLine { line ->
            val (op, args, expected) = Json.parseToJsonElement(line).jsonArray
            if (op.jsonPrimitive.content == "start") {
                number++
                recent.clear()
            }
            recent.addLast("${op.jsonPrimitive.content}${args.jsonArray}")
            if (recent.size > 15) recent.removeFirst()
            val result = run(op.jsonPrimitive.content, args.jsonArray)
            assertEquals("game $number, after ${recent.joinToString(" ")}", expected.jsonPrimitive.content, state(result))
            steps++
        }
        assertTrue("$steps steps", steps > 30_000)
    }

    private fun run(
        op: String,
        args: JsonArray,
    ): Int {
        val a = args.map { it as JsonPrimitive }
        return when (op) {
            "start" -> {
                store = MapStore()
                game = Game(store) { 1 }
                0
            }
            "restart" -> {
                game = Game(store) { 1 }
                0
            }
            "pitch" -> game.pitch(Pitch.entries[a[0].int]).ordinal
            "out" -> game.out().ordinal
            "endFielding" -> none(game.endFielding())
            "takeField" -> none(game.takeField())
            "run" -> none(game.run())
            "adoptScore" -> none(game.adoptScore(a[0].content))
            "minusOne" -> yes(game.minusOne())
            "undo" -> yes(game.undo())
            "undoAll" -> generateSequence { game.undo().takeIf { it } }.count()
            "step" -> none(game.step(a[0].int))
            "setOrder" -> none(game.setOrder(a[0].content, a[1].boolean))
            "setPitcher" -> none(game.setPitcher(a[0].content, a[1].int, a[2].content, Sport.entries[a[3].int]))
            "newPitcher" -> none(game.newPitcher())
            "pickPitcher" -> none(game.pickPitcher(a[0].content))
            "takeBackPick" -> yes(game.takeBackPick())
            "adoptCount" -> yes(game.adoptCount(a[0].double))
            "adoptPlay" -> game.adoptPlay(a[0].content, a[1].int, a[2].boolean, a[3].int).ordinal
            "echo" -> game.adoptPlay(game.atBat(), game.inning(), false, a[0].int).ordinal
            "adoptInning" -> yes(game.adoptInning(a[0].int, a[1].int))
            "adoptPitcher" ->
                yes(game.adoptPitcher(a[0].int, a[1].double, if (a[2].boolean) Sport.SOFTBALL else Sport.BASEBALL))
            "newGame" -> none(game.newGame(a[0].boolean))
            "resetGame" -> none(game.resetGame(a[0].boolean))
            else -> error("unknown step $op")
        }
    }

    @Suppress("UNUSED_PARAMETER")
    private fun none(done: Unit) = 0

    private fun yes(b: Boolean) = if (b) 1 else 0

    private fun state(result: Int): String {
        val p = game.play
        val pr = game.pitcher
        return listOf(
            result,
            listOf(p.count, p.batterFirst, p.balls, p.strikes, p.outs, p.inning, p.inningsPitched)
                .plus(listOf(p.batterOpen, p.pitchedThisInning, p.batting, p.fieldedYet).map(::yes))
                .plus(listOf(p.up, p.batted))
                .joinToString(","),
            listOf(pr.name, pr.limit, pr.number, pr.sport.ordinal, game.bands.joinToString(",") { "${it.pitch}:${it.days}" })
                .joinToString(";"),
            game.batters.joinToString(","),
            listOf(
                game.inning(),
                game.atBat(),
                game.score(),
                game.headline(),
                game.lastInning(),
                game.restDays(p.batterFirst),
                game.nextBand(p.count)?.pitch ?: 0,
            ).joinToString(";"),
            listOf(game.inProgress(), game.atLimit(), game.bandCrossedMidBatter(), game.changedAt > 0).joinToString("") { "${yes(it)}" },
        ).joinToString("|")
    }
}
