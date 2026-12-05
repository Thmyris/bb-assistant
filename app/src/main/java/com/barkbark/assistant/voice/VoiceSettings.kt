package com.barkbark.assistant.voice

import android.app.Application
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Voice input through the home PC: on or off (off at first), and the PC's address. */
class VoiceSettings(app: Application) {
    private val prefs = app.getSharedPreferences("voice", 0)
    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ON, false))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()
    private val _address = MutableStateFlow(prefs.getString(KEY_ADDRESS, "") ?: "")
    val address: StateFlow<String> = _address.asStateFlow()

    fun setEnabled(on: Boolean) {
        _enabled.value = on
        prefs.edit { putBoolean(KEY_ON, on) }
    }

    fun setAddress(text: String) {
        _address.value = text
        prefs.edit { putString(KEY_ADDRESS, text) }
    }

    /** A client for the address typed, or null when there is none. */
    fun client(): VoiceClient? = VoiceClient.normalizeAddress(_address.value)?.let { VoiceClient(it) }

    private companion object {
        const val KEY_ON = "on"
        const val KEY_ADDRESS = "address"
    }
}
