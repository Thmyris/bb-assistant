package com.barkbark.assistant.update

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * The BarkBark suite's update lookup (apps/README.md in the suite assets, "Updates"), for Android:
 * the latest GitHub release of [repo] and its APK. Plain JVM code (no Android classes), so the unit
 * tests run it against a stand-in for GitHub. Every call blocks: run it on Dispatchers.IO.
 */
class GitHubReleases(
    private val apiBase: String,
    private val repo: String,
    private val userAgent: String,
) {
    class Asset(val url: String, val size: Long)

    class Release(val tag: String, val notes: String, val pageUrl: String, val apk: Asset?)

    /** What went wrong, in words for the user. */
    class Failure(message: String) : Exception(message)

    /** The latest release; throws [Failure]. */
    fun latest(): Release = parseRelease(getJson("/repos/$repo/releases/latest") as? JSONObject
        ?: throw Failure("GitHub's answer has no release in it."))

    /** Published releases newer than [current], newest first: (tag, notes). */
    fun since(current: String): List<Pair<String, String>> {
        val list = getJson("/repos/$repo/releases?per_page=100") as? JSONArray
            ?: throw Failure("GitHub's answer has no releases in it.")
        val now = versionTuple(current) ?: emptyList()
        return (0 until list.length()).mapNotNull { list.optJSONObject(it) }
            .filter { !it.optBoolean("draft") && !it.optBoolean("prerelease") }
            .mapNotNull { r -> versionTuple(r.optString("tag_name"))?.let { v -> v to r } }
            .filter { (v, _) -> compareVersions(v, now) > 0 }
            .sortedWith { a, b -> compareVersions(b.first, a.first) }
            .map { (_, r) -> r.optString("tag_name") to r.optString("body").trim() }
    }

    /**
     * Saves [asset] to [dest], calling [report] with the fraction done. Stops with an
     * InterruptedIOException when [cancelled] says so. Throws [Failure] when the file comes up short.
     */
    fun download(asset: Asset, dest: File, report: (Float) -> Unit = {}, cancelled: () -> Boolean = { false }) {
        val conn = open(asset.url, "application/octet-stream")
        try {
            val code = conn.responseCode
            if (code != 200) throw Failure("The download failed (GitHub answered $code).")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: asset.size
            var done = 0L
            dest.parentFile?.mkdirs()
            conn.inputStream.use { input ->
                dest.outputStream().use { output ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        if (cancelled()) throw InterruptedIOException("Cancelled")
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0) report((done.toFloat() / total).coerceAtMost(1f))
                    }
                }
            }
            if (asset.size > 0 && done != asset.size) {
                throw Failure("The download is incomplete ($done of ${asset.size} bytes).")
            }
        } catch (e: IOException) {
            dest.delete()
            if (e is InterruptedIOException && cancelled()) throw e
            throw Failure("The download stopped. Check the connection and try again.")
        } catch (e: Failure) {
            dest.delete()
            throw e
        } finally {
            conn.disconnect()
        }
    }

    private fun open(url: String, accept: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true    // release files redirect to GitHub's file host
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", userAgent)
        }

    private fun getJson(path: String): Any {
        val conn = open(apiBase.trimEnd('/') + path, "application/vnd.github+json")
        try {
            val code = try {
                conn.responseCode
            } catch (e: IOException) {
                throw Failure("Couldn't reach GitHub. Check the connection.")
            }
            when (code) {
                200 -> Unit
                // GitHub answers "not found" for a private repository's releases too.
                404 -> throw Failure("No release found on GitHub yet.")
                403, 429 -> throw Failure("GitHub is busy. Try again later.")
                else -> throw Failure("GitHub answered $code. Try again later.")
            }
            val text = try {
                conn.inputStream.bufferedReader().use { it.readText() }
            } catch (e: IOException) {
                throw Failure("Couldn't reach GitHub. Check the connection.")
            }
            return try {
                if (text.trimStart().startsWith("[")) JSONArray(text) else JSONObject(text)
            } catch (e: JSONException) {
                throw Failure("GitHub's answer couldn't be read.")
            }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        fun parseRelease(json: JSONObject): Release {
            val tag = json.optString("tag_name")
            if (versionTuple(tag) == null) throw Failure("GitHub's answer names no release version.")
            val assets = json.optJSONArray("assets") ?: JSONArray()
            val apk = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
                .firstOrNull { it.optString("name") == UpdateManager.APK_NAME && it.optString("browser_download_url").isNotEmpty() }
                ?.let { Asset(it.optString("browser_download_url"), it.optLong("size")) }
            return Release(tag, json.optString("body").trim(), json.optString("html_url"), apk)
        }
    }
}

/** [1, 10] for "v1.10" or "1.10", trailing zeros dropped (1.0 is 1); null when there's no version. */
fun versionTuple(text: String?): List<Int>? {
    val m = Regex("""^\s*[vV]?(\d+(?:\.\d+)*)""").find(text ?: return null) ?: return null
    val parts = m.groupValues[1].split('.').map { it.toIntOrNull() ?: return null }.toMutableList()
    while (parts.size > 1 && parts.last() == 0) parts.removeAt(parts.lastIndex)
    return parts
}

fun compareVersions(a: List<Int>, b: List<Int>): Int {
    for (i in 0 until maxOf(a.size, b.size)) {
        val c = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
        if (c != 0) return c
    }
    return 0
}

fun isNewer(tag: String?, current: String): Boolean {
    val new = versionTuple(tag) ?: return false
    return compareVersions(new, versionTuple(current) ?: emptyList()) > 0
}

/**
 * The offer's "What's new": every version since this one under its version as a heading, or just
 * the release's own notes when it is the only one.
 */
fun updateNotes(release: GitHubReleases.Release, since: List<Pair<String, String>>?): String =
    if (since != null && since.size > 1) {
        since.joinToString("\n\n") { (tag, notes) -> "## $tag\n\n${notes.ifEmpty { "(no notes)" }}" }
    } else {
        release.notes
    }
