package com.barkbark.assistant.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class VoiceMathTest {
    private fun tone(amplitude: Double, samples: Int = 800): ByteArray {
        val out = ByteArray(samples * 2)
        for (i in 0 until samples) {
            val s = (amplitude * 32767 * sin(2 * PI * 440 * i / 16_000)).toInt()
            out[2 * i] = (s and 0xFF).toByte()
            out[2 * i + 1] = (s shr 8).toByte()
        }
        return out
    }

    @Test fun silenceIsZero() = assertEquals(0f, levelOf(ByteArray(1600)), 0f)

    @Test fun emptyIsZero() = assertEquals(0f, levelOf(ByteArray(0)), 0f)

    @Test fun louderIsHigher() {
        val quiet = levelOf(tone(0.01))
        val loud = levelOf(tone(0.5))
        assertTrue("quiet=$quiet loud=$loud", quiet in 0.05f..0.4f && loud > 0.8f && loud <= 1f)
    }

    @Test fun lengthLimitsTheSamplesRead() {
        val buf = tone(0.5) + ByteArray(1600)
        assertEquals(levelOf(tone(0.5)), levelOf(buf, 1600), 1e-6f)
    }

    @Test fun slides() {
        assertEquals(Slide.None, slideAction(-30f, -30f, 80f, 120f))
        assertEquals(Slide.Lock, slideAction(-20f, -90f, 80f, 120f))
        assertEquals(Slide.Cancel, slideAction(-130f, -20f, 80f, 120f))
        // Further up than left: lock, even though it's past the cancel distance too.
        assertEquals(Slide.Lock, slideAction(-125f, -140f, 80f, 120f))
        // Down and right mean nothing.
        assertEquals(Slide.None, slideAction(200f, 200f, 80f, 120f))
    }

    @Test fun clockText() {
        assertEquals("0:00", clock(0))
        assertEquals("0:04", clock(4_200))
        assertEquals("1:05", clock(65_000))
    }
}
