package com.barkbark.assistant.voice

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/** How loud a chunk of 16-bit little-endian PCM is, 0..1: -50 dB and quieter is 0, full scale is 1. */
fun levelOf(pcm: ByteArray, length: Int = pcm.size): Float {
    val samples = length / 2
    if (samples == 0) return 0f
    var sum = 0.0
    for (i in 0 until samples) {
        val s = ((pcm[2 * i + 1].toInt() shl 8) or (pcm[2 * i].toInt() and 0xFF)).toShort().toDouble()
        sum += s * s
    }
    val rms = sqrt(sum / samples) / 32768.0
    if (rms <= 0.0) return 0f
    return ((20 * log10(rms) + 50) / 50).toFloat().coerceIn(0f, 1f)
}

/** What a slide of the held mic means. Up locks, left cancels; whichever way it went further wins. */
enum class Slide { None, Lock, Cancel }

fun slideAction(dx: Float, dy: Float, lockDistance: Float, cancelDistance: Float): Slide {
    val left = (-dx).coerceAtLeast(0f)
    val up = (-dy).coerceAtLeast(0f)
    return when {
        up >= lockDistance && up >= left -> Slide.Lock
        left >= cancelDistance && left > up -> Slide.Cancel
        else -> Slide.None
    }
}

/** 4_200 ms -> "0:04", 65_000 -> "1:05". */
fun clock(ms: Long): String {
    val s = abs(ms) / 1000
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}
