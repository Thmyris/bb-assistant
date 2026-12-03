package com.barkbark.assistant.update

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files

/** The update lookup against a stand-in for GitHub on 127.0.0.1. */
class GitHubReleasesTest {
    private lateinit var server: HttpServer
    private val routes = mutableMapOf<String, Pair<Int, ByteArray>>()
    private val base get() = "http://127.0.0.1:${server.address.port}"
    private val repo = "Thmyris/bb-assistant"
    private lateinit var gh: GitHubReleases

    @Before
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val (code, body) = routes[ex.requestURI.toString()] ?: (404 to """{"message":"Not Found"}""".toByteArray())
            ex.sendResponseHeaders(code, body.size.toLong().takeIf { it > 0 } ?: -1)
            ex.responseBody.use { it.write(body) }
        }
        server.start()
        gh = GitHubReleases(base, repo, "test")
    }

    @After
    fun stop() = server.stop(0)

    private fun release(tag: String, notes: String, apkSize: Int? = null, draft: Boolean = false) = """
        {"tag_name":"$tag","body":${org.json.JSONObject.quote(notes)},"draft":$draft,"prerelease":false,
         "html_url":"https://github.com/$repo/releases/tag/$tag",
         "assets":[{"name":"other.zip","browser_download_url":"$base/dl/other.zip","size":1}
                   ${if (apkSize != null) """,{"name":"BBAssistant.apk","browser_download_url":"$base/dl/$tag.apk","size":$apkSize}""" else ""}]}
    """.trimIndent()

    @Test
    fun versions() {
        assertEquals(listOf(1, 10), versionTuple("v1.10"))
        assertEquals(listOf(1), versionTuple("1.0"))
        assertNull(versionTuple("latest"))
        assertTrue(isNewer("v0.10", "0.9"))
        assertTrue(isNewer("v1.0", "0.9"))
        assertFalse(isNewer("v1.0", "1"))
        assertFalse(isNewer("v0.1", "0.2"))
        assertFalse(isNewer("nightly", "0.1"))
    }

    @Test
    fun latestFindsTheApk() {
        routes["/repos/$repo/releases/latest"] = 200 to release("v0.2", "- **New** thing", apkSize = 5).toByteArray()
        val r = gh.latest()
        assertEquals("v0.2", r.tag)
        assertEquals("- **New** thing", r.notes)
        assertEquals("$base/dl/v0.2.apk", r.apk!!.url)
        assertEquals(5L, r.apk!!.size)
    }

    @Test
    fun releaseWithoutApk() {
        routes["/repos/$repo/releases/latest"] = 200 to release("v0.2", "").toByteArray()
        assertNull(gh.latest().apk)
    }

    @Test
    fun noReleaseSaysSo() {
        failsWith("No release found on GitHub yet.") { gh.latest() }
    }

    @Test
    fun rateLimitSaysBusy() {
        routes["/repos/$repo/releases/latest"] = 403 to "{}".toByteArray()
        failsWith("GitHub is busy. Try again later.") { gh.latest() }
    }

    @Test
    fun unreachableSaysSo() {
        val dead = GitHubReleases("http://127.0.0.1:1", repo, "test")
        failsWith("Couldn't reach GitHub. Check the connection.") { dead.latest() }
    }

    @Test
    fun garbageIsReadable() {
        routes["/repos/$repo/releases/latest"] = 200 to "<html>".toByteArray()
        failsWith("GitHub's answer couldn't be read.") { gh.latest() }
    }

    @Test
    fun sinceListsNewerPublishedOnesNewestFirst() {
        val list = "[" + listOf(
            release("v0.2", "two"), release("v0.10", "ten"), release("v0.1", "one"),
            release("v0.9", "draft", draft = true),
        ).joinToString(",") + "]"
        routes["/repos/$repo/releases?per_page=100"] = 200 to list.toByteArray()
        val since = gh.since("0.1")
        assertEquals(listOf("v0.10" to "ten", "v0.2" to "two"), since)

        val latest = GitHubReleases.parseRelease(org.json.JSONObject(release("v0.10", "ten")))
        assertEquals("## v0.10\n\nten\n\n## v0.2\n\ntwo", updateNotes(latest, since))
        assertEquals("ten", updateNotes(latest, since.take(1)))
        assertEquals("ten", updateNotes(latest, null))
    }

    @Test
    fun downloadSavesTheFileAndReportsProgress() {
        val bytes = ByteArray(200_000) { (it % 251).toByte() }
        routes["/dl/v0.2.apk"] = 200 to bytes
        val dest = File(Files.createTempDirectory("upd").toFile(), "BBAssistant.apk")
        val seen = mutableListOf<Float>()
        gh.download(GitHubReleases.Asset("$base/dl/v0.2.apk", bytes.size.toLong()), dest, { seen += it })
        assertTrue(bytes.contentEquals(dest.readBytes()))
        assertEquals(1f, seen.last())
        dest.parentFile!!.deleteRecursively()
    }

    @Test
    fun shortDownloadIsRefusedAndRemoved() {
        routes["/dl/v0.2.apk"] = 200 to ByteArray(10)
        val dest = File(Files.createTempDirectory("upd").toFile(), "BBAssistant.apk")
        failsWith("The download is incomplete (10 of 99 bytes).") {
            gh.download(GitHubReleases.Asset("$base/dl/v0.2.apk", 99), dest)
        }
        assertFalse(dest.exists())
        dest.parentFile!!.deleteRecursively()
    }

    private fun failsWith(message: String, block: () -> Unit) {
        try {
            block()
            fail("expected: $message")
        } catch (e: GitHubReleases.Failure) {
            assertEquals(message, e.message)
        }
    }
}
