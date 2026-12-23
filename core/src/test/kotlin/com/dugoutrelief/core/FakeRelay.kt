package com.dugoutrelief.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException

/** The relay as the watch sees it, with the page's side played by the test. */
class FakeRelay : Relay {
    private class Said(
        val seq: Int,
        val body: String,
    )

    private val said = mutableListOf<Said>()
    private var ring = CompletableDeferred<Unit>()
    private var claimed = false

    /** Every message the watch got through. */
    val posts = mutableListOf<JsonObject>()
    val asked = mutableListOf<String>()
    val deleted = mutableListOf<String>()
    var seq = 0
    var links = 0
    var online = true
        set(on) {
            field = on
            wake() // a connection doesn't outlast its network
        }

    /** Answer the next requests with this error. */
    var refuse = 0

    /** Hold posts until it completes, with the relay's number for them or an error. */
    var hold: CompletableDeferred<Int>? = null

    private fun wake() {
        ring.complete(Unit)
        ring = CompletableDeferred()
    }

    fun claim() {
        claimed = true
        wake()
    }

    fun page(vararg bodies: String) {
        for (body in bodies) said += Said(++seq, body)
        wake()
    }

    /** As the relay does after a restart: its numbers begin again. */
    fun restart() {
        said.clear()
        seq = 0
    }

    override suspend fun call(
        method: String,
        path: String,
        token: String,
        body: String?,
    ): String {
        delay(1) // no answer is instant
        if (!online) throw IOException("offline")
        if (refuse != 0) throw RelayError(refuse)
        if (method == "POST" && path == "links") {
            restart()
            claimed = false
            links++
            return """{"id":"N$links","token":"T$links","code":"1234567$links"}"""
        }
        val id = path.split("/")[1]
        if (method == "DELETE") {
            deleted += id
            return ""
        }
        if (id != "N$links" || token != "T$links" || id in deleted) throw RelayError(404)
        if (method == "POST") {
            val holding = hold
            val no = holding?.await() ?: ++seq
            posts += Json.parseToJsonElement(body!!).jsonObject
            return """{"seq":$no}"""
        }
        asked += path
        val (after, wait) = Regex("""after=(\d+)&wait=(\d+)""").find(path)!!.destructured
        val was = claimed

        fun news() = said.filter { it.seq > after.toInt() }
        if (news().isEmpty() && after.toInt() <= seq) {
            withTimeoutOrNull(wait.toLong() * 1000) { while (online && news().isEmpty() && claimed == was) ring.await() }
        }
        if (!online) throw IOException("offline")
        if (id in deleted) throw RelayError(404)
        val code = if (claimed) "null" else "\"1234567$links\""
        val messages = news().joinToString(",") { """{"seq":${it.seq},"body":${it.body}}""" }
        return """{"latest":$seq,"paired":$claimed,"code":$code,"seen":null,"messages":[$messages]}"""
    }
}

operator fun JsonObject.invoke(key: String) = this[key]?.jsonPrimitive?.content

fun JsonObject.number(key: String) = getValue(key).jsonPrimitive.int
