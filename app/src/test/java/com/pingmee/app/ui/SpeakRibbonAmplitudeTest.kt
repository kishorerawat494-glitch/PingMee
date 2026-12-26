package com.pingmee.app.ui

import com.pingmee.app.ui.speak.speakRibbonAmplitude
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakRibbonAmplitudeTest {
    @Test fun silenceAndInvalidSamplesStayFlat() {
        listOf(-1f, 0f, 0.003f, 0.006f, Float.NaN, Float.POSITIVE_INFINITY).forEach {
            assertEquals(0f, speakRibbonAmplitude(it), 0f)
        }
    }

    @Test fun quietSpeechIsVisibleAndGainIsMonotone() {
        assertTrue(speakRibbonAmplitude(0.02f) > 0.10f)
        val levels = listOf(0f, 0.01f, 0.1f, 0.3f, 0.6f, 1f, 2f)
        val mapped = levels.map(::speakRibbonAmplitude)
        assertTrue(mapped.zipWithNext().all { (a, b) -> a <= b })
        assertEquals(1f, mapped.last(), 0f)
    }
}