package com.barkbark.assistant.update

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.core.content.FileProvider
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InterruptedIOException

/**
 * Updates from the app's GitHub releases, only when the user says so (the BarkBark suite's
 * standard): a look a little after the app opens and then at most once a day, "Check for updates"
 * at once, and an offer with Update now / Later / Skip this version. Update now downloads
 * BBAssistant.apk and hands it to Android's installer, which asks before it installs.
 */
class UpdateManager(private val app: Application, private val scope: CoroutineScope) {

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data class Latest(val version: String) : State
        data class Failed(val message: String) : State
        data class Offer(val release: GitHubReleases.Release, val notes: String) : State
        data class Downloading(val tag: String, val fraction: Float) : State
    }

    private val prefs = app.getSharedPreferences("updates", 0)
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()
    private val _auto = MutableStateFlow(prefs.getBoolean(KEY_AUTO, true))
    val autoCheck: StateFlow<Boolean> = _auto.asStateFlow()

    val currentVersion: String =
        app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "0"

    private val debuggable = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private var job: Job? = null
    private var lookedThisRun = false
    private val updateDir = File(app.cacheDir, "updates")

    init {
        updateDir.deleteRecursively()   // an APK left from an earlier update
    }

    private fun releases(): GitHubReleases {
        val api = prefs.getString(KEY_API, null)?.takeIf { debuggable } ?: GITHUB_API
        return GitHubReleases(api, REPO, "$SHORT/$currentVersion (Android)")
    }

    /** Tests only (debug builds): look for releases at a stand-in for GitHub instead. */
    fun setApiOverride(url: String?) {
        if (!debuggable) return
        prefs.edit { if (url.isNullOrBlank()) remove(KEY_API) else putString(KEY_API, url) }
        prefs.edit { remove(KEY_LAST_CHECK) }
    }

    fun setAutoCheck(on: Boolean) {
        _auto.value = on
        prefs.edit { putBoolean(KEY_AUTO, on) }
    }

    /** The app came to the front: look now (a little after it opened) if a day has passed. */
    fun onAppVisible() {
        if (!_auto.value || job?.isActive == true || _state.value != State.Idle) return
        val last = prefs.getLong(KEY_LAST_CHECK, 0)
        if (System.currentTimeMillis() - last < CHECK_INTERVAL_MS) return
        val wait = if (lookedThisRun) 0L else START_DELAY_MS
        job = scope.launch {
            delay(wait)
            check(manual = false)
        }
    }

    /** "Check for updates": look at once and say what was found. */
    fun checkNow() {
        job?.cancel()
        job = scope.launch { check(manual = true) }
    }

    private suspend fun check(manual: Boolean) {
        lookedThisRun = true
        prefs.edit { putLong(KEY_LAST_CHECK, System.currentTimeMillis()) }
        if (manual) _state.value = State.Checking
        try {
            val gh = releases()
            val release = withContext(Dispatchers.IO) { gh.latest() }
            val skipped = prefs.getString(KEY_SKIPPED, null)
            when {
                !isNewer(release.tag, currentVersion) ->
                    _state.value = if (manual) State.Latest(currentVersion) else State.Idle
                !manual && release.tag == skipped -> _state.value = State.Idle
                else -> {
                    val since = try {
                        withContext(Dispatchers.IO) { gh.since(currentVersion) }
                    } catch (e: GitHubReleases.Failure) {
                        null
                    }
                    _state.value = State.Offer(release, updateNotes(release, since))
                }
            }
        } catch (e: GitHubReleases.Failure) {
            _state.value = if (manual) State.Failed(e.message ?: "The check failed.") else State.Idle
        }
    }

    fun later() {
        _state.value = State.Idle
    }

    /** The daily look stays quiet about this version; "Check for updates" still offers it. */
    fun skip(tag: String) {
        prefs.edit { putString(KEY_SKIPPED, tag) }
        _state.value = State.Idle
    }

    fun dismiss() {
        job?.cancel()
        _state.value = State.Idle
    }

    /** Downloads the release's APK and opens Android's installer with it. */
    fun updateNow(release: GitHubReleases.Release) {
        val asset = release.apk
        if (asset == null) {
            _state.value = State.Failed("This release has no $APK_NAME to install.")
            return
        }
        job?.cancel()
        _state.value = State.Downloading(release.tag, 0f)
        job = scope.launch {
            val file = File(updateDir, APK_NAME)
            try {
                withContext(Dispatchers.IO) {
                    releases().download(
                        asset, file,
                        report = { _state.value = State.Downloading(release.tag, it) },
                        cancelled = { !isActive },
                    )
                }
                checkApk(file, release.tag)
                install(file)
                _state.value = State.Idle
            } catch (e: GitHubReleases.Failure) {
                _state.value = State.Failed(e.message ?: "The update failed.")
            } catch (e: InterruptedIOException) {
                file.delete()
            } catch (e: CancellationException) {
                file.delete()
                throw e
            }
        }
    }

    /** Refuses a download that isn't this app, or isn't newer than it. */
    private fun checkApk(file: File, tag: String) {
        val info = app.packageManager.getPackageArchiveInfo(file.path, 0)
        if (info == null || info.packageName != app.packageName) {
            file.delete()
            throw GitHubReleases.Failure("The download isn't BarkBark Assistant.")
        }
        if (!isNewer(info.versionName, currentVersion)) {
            file.delete()
            throw GitHubReleases.Failure("The download is version ${info.versionName}, not $tag.")
        }
    }

    private fun install(file: File) {
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.updates", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            app.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            throw GitHubReleases.Failure("This phone has no app that installs APKs.")
        }
    }

    companion object {
        const val REPO = "Thmyris/bb-assistant"
        const val SHORT = "BBAssistant"
        const val APK_NAME = "$SHORT.apk"
        const val GITHUB_API = "https://api.github.com"
        const val CHECK_INTERVAL_MS = 24 * 3600 * 1000L
        const val START_DELAY_MS = 5_000L

        private const val KEY_AUTO = "auto"
        private const val KEY_LAST_CHECK = "lastCheck"
        private const val KEY_SKIPPED = "skipped"
        private const val KEY_API = "api"
    }
}
