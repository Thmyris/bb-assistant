package com.barkbark.assistant.voice

import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/**
 * Talks to the speech server in whisper-key (BarkBark Jarvis) on the home PC, reached through
 * Tailscale at https://<machine>.<tailnet>.ts.net. Tailscale tells the server who is asking, so
 * there is no key here. There is no fallback: if the PC can't be reached, voice input doesn't work.
 *
 *  - GET  /v1/health     -> {"ok":true,"ready":bool}
 *  - POST /v1/items      WAV body (16 kHz mono 16-bit), header X-List-Kind -> {"text":..., "items":[...]}
 */
class VoiceClient(
    private val base: String,
    private val connectTimeoutMs: Int = 6_000,
    private val readTimeoutMs: Int = 45_000,
) {
    sealed interface Reply {
        data class Items(val items: List<String>, val text: String) : Reply
        data object Ready : Reply
        data class Problem(val message: String) : Reply
    }

    /** Is the server there and its speech model loaded? */
    fun health(): Reply = call("GET", "/v1/health", null, emptyMap()) { json ->
        if (json.optBoolean("ready", false)) Reply.Ready else Reply.Problem(LOADING)
    }

    /** The items heard in [wav], split by the PC (one per thing to buy or do). */
    fun items(wav: ByteArray, listKind: String): Reply =
        call("POST", "/v1/items", wav, mapOf("Content-Type" to "audio/wav", "X-List-Kind" to listKind)) { json ->
            val arr = json.optJSONArray("items")
            val items = (0 until (arr?.length() ?: 0)).mapNotNull { arr!!.optString(it).trim().ifEmpty { null } }
            if (items.isEmpty()) Reply.Problem(NOTHING) else Reply.Items(items, json.optString("text"))
        }

    private fun call(
        method: String,
        path: String,
        body: ByteArray?,
        headers: Map<String, String>,
        ok: (JSONObject) -> Reply,
    ): Reply {
        val conn = try {
            (URL(base + path).openConnection() as HttpURLConnection)
        } catch (e: IOException) {
            return Reply.Problem(UNREACHABLE)
        }
        try {
            conn.requestMethod = method
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.instanceFollowRedirects = false
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            try {
                if (body != null) {
                    conn.doOutput = true
                    conn.setFixedLengthStreamingMode(body.size)
                    conn.outputStream.use { it.write(body) }
                } else {
                    conn.connect()
                }
            } catch (e: IOException) {
                return Reply.Problem(UNREACHABLE)
            }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.use { it.readBytes().decodeToString() }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrNull()
            return when {
                code in 200..299 && json != null -> ok(json)
                code in 200..299 -> Reply.Problem("The home PC sent an answer this app doesn't understand.")
                code == 503 -> Reply.Problem(json?.optString("error")?.ifBlank { null } ?: LOADING)
                code == 401 || code == 403 -> Reply.Problem(REFUSED)
                code == 413 -> Reply.Problem("That was too long. Keep it under a minute.")
                code == 404 -> Reply.Problem("The home PC answered, but has no voice server. Turn it on in BarkBark Jarvis.")
                else -> Reply.Problem("The home PC had a problem ($code)" +
                    (json?.optString("error")?.ifBlank { null }?.let { ": $it" } ?: "."))
            }
        } catch (e: SocketTimeoutException) {
            return Reply.Problem("The home PC took too long to answer.")
        } catch (e: InterruptedIOException) {
            return Reply.Problem("The home PC took too long to answer.")
        } catch (e: IOException) {
            return Reply.Problem(UNREACHABLE)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val UNREACHABLE = "Can't reach the home PC. Is it on, and is Tailscale on on this phone?"
        const val LOADING = "The home PC is still loading the speech model. Try again in a moment."
        const val REFUSED = "The home PC refused this phone. Use Tailscale with the same account as the PC."
        const val NOTHING = "Didn't catch anything. Try again."

        /** "homelab.tail1234.ts.net/" -> "https://homelab.tail1234.ts.net"; blank -> null. */
        fun normalizeAddress(input: String): String? {
            var s = input.trim().trimEnd('/')
            if (s.isEmpty()) return null
            if (!s.contains("://")) s = "https://$s"
            return s
        }
    }
}

/** 16-bit mono PCM -> a WAV file, the format the server takes. */
fun wav(pcm: ByteArray, sampleRate: Int = Recorder.RATE): ByteArray {
    val out = ByteArray(44 + pcm.size)
    fun put32(at: Int, v: Int) { for (i in 0..3) out[at + i] = (v shr (8 * i)).toByte() }
    fun put16(at: Int, v: Int) { for (i in 0..1) out[at + i] = (v shr (8 * i)).toByte() }
    "RIFF".toByteArray().copyInto(out, 0)
    put32(4, 36 + pcm.size)
    "WAVEfmt ".toByteArray().copyInto(out, 8)
    put32(16, 16)              // fmt chunk size
    put16(20, 1)               // PCM
    put16(22, 1)               // mono
    put32(24, sampleRate)
    put32(28, sampleRate * 2)  // bytes per second
    put16(32, 2)               // bytes per frame
    put16(34, 16)              // bits per sample
    "data".toByteArray().copyInto(out, 36)
    put32(40, pcm.size)
    pcm.copyInto(out, 44)
    return out
}
