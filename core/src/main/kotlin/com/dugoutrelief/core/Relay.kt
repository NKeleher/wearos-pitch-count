package com.dugoutrelief.core

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.time.Duration
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The relay on dugoutrelief.com, or a stand-in for it. */
fun interface Relay {
    /** The reply's text. Throws [RelayError] when refused, [IOException] when it can't be reached. */
    suspend fun call(
        method: String,
        path: String,
        token: String,
        body: String?,
    ): String
}

class RelayError(
    val status: Int,
) : IOException("http $status")

/** [base] ends in "/api/v1/watch/". */
class HttpRelay(
    private val base: String,
) : Relay {
    // Link gives up on its own: OkHttp only has to outlast a poll the relay holds.
    private val client = OkHttpClient.Builder().readTimeout(Duration.ofSeconds(40)).build()

    override suspend fun call(
        method: String,
        path: String,
        token: String,
        body: String?,
    ): String {
        val request =
            Request
                .Builder()
                .url(base + path)
                .method(method, body?.toRequestBody(JSON) ?: if (method == "POST") "".toRequestBody() else null)
        if (token.isNotEmpty()) request.header("Authorization", "Bearer $token")
        val call = client.newCall(request.build())
        return suspendCancellableCoroutine { waiting ->
            waiting.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(
                        call: Call,
                        e: IOException,
                    ) = waiting.resumeWithException(e)

                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        try {
                            val text = response.use { it.body.string() }
                            if (response.isSuccessful) waiting.resume(text) else throw RelayError(response.code)
                        } catch (e: IOException) {
                            waiting.resumeWithException(e)
                        }
                    }
                },
            )
        }
    }

    private companion object {
        val JSON = "application/json".toMediaType()
    }
}
