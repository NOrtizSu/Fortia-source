package com.enjoyyourtime.globalfitness.ui.training.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** The sounds of res/raw made by tools/sounds/rest_tones.py, as the app reads them. */
class RestTonesTest {
    private fun sound(name: String): Wav.Pcm = Wav.parse(File("src/main/res/raw/$name.wav").readBytes()) ?: error("$name.wav is not 16-bit mono PCM")

    private fun Wav.Pcm.peak(): Int = samples.maxOf { abs(it.toInt()) }

    @Test
    fun theCountdownBeepIsShorterAndSofterThanTheEndTone() {
        val beep = sound("rest_beep")
        val end = sound("rest_end")
        assertEquals(22_050, beep.sampleRate)
        assertEquals(22_050, end.sampleRate)
        assertTrue("short beep: ${beep.durationMs} ms", beep.durationMs in 80..200)
        assertTrue("long end tone: ${end.durationMs} ms", end.durationMs in 500..1_200)
        assertTrue("softer beep: ${beep.peak()} vs ${end.peak()}", beep.peak() * 3 <= end.peak() * 2)
        // Not at full scale: a pleasant tone, not an alarm.
        assertTrue(end.peak() <= Short.MAX_VALUE * 0.7)
    }

    @Test
    fun theyStartAndEndInSilenceSoTheyNeverClick() {
        for (s in listOf(sound("rest_beep"), sound("rest_end"))) {
            assertTrue(abs(s.samples.first().toInt()) < 100)
            assertTrue(abs(s.samples.last().toInt()) < 100)
        }
    }

    @Test
    fun onlySixteenBitMonoPcmIsRead() {
        val good = File("src/main/res/raw/rest_beep.wav").readBytes()
        assertNull(Wav.parse(ByteArray(0)))
        assertNull(Wav.parse("not a wav file at all".toByteArray()))
        // Stereo: channels at byte 22.
        assertNull(Wav.parse(good.copyOf().also { it[22] = 2 }))
        // Cut short inside the data chunk.
        assertNull(Wav.parse(good.copyOf(good.size - 10)))
    }
}
