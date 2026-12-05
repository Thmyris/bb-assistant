package com.barkbark.assistant.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

/** Records the microphone as 16 kHz mono 16-bit PCM while the mic button is held, up to a minute. */
class Recorder {
    private var record: AudioRecord? = null
    private var job: Job? = null
    private val pcm = ByteArrayOutputStream()
    @Volatile private var running = false

    val isRecording get() = record != null

    /** Caller checks RECORD_AUDIO first. False if the microphone can't be used. */
    @SuppressLint("MissingPermission")
    fun start(scope: CoroutineScope): Boolean {
        if (record != null) return true
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return false
        val r = try {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(min, RATE))
        } catch (e: Exception) {
            return false
        }
        if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); return false }
        try {
            r.startRecording()
        } catch (e: Exception) {
            r.release(); return false
        }
        synchronized(pcm) { pcm.reset() }
        record = r
        running = true
        job = scope.launch(Dispatchers.IO) {
            val buf = ByteArray(min)
            while (running) {
                val n = r.read(buf, 0, buf.size)
                if (n < 0) break
                synchronized(pcm) {
                    if (pcm.size() + n > MAX_BYTES) { running = false } else pcm.write(buf, 0, n)
                }
            }
        }
        return true
    }

    /** Stops and returns what was recorded (empty if nothing). */
    suspend fun stop(): ByteArray {
        running = false
        job?.join()
        job = null
        record?.let { r ->
            runCatching { r.stop() }
            r.release()
        }
        record = null
        return synchronized(pcm) { pcm.toByteArray() }
    }

    companion object {
        const val RATE = 16_000
        const val MAX_BYTES = RATE * 2 * 60          // a minute, the server's limit
        const val MIN_BYTES = RATE * 2 * 4 / 10      // shorter than 0.4 s is a tap, not speech
    }
}
