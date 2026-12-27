package io.github.alexistrejo.pimienta.pos.desktop.hardware

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DesktopScanBurstHelperTest {

    @Test
    fun emitsCodeForFastBurstFollowedByEnter() {
        val helper = DesktopScanBurstHelper(minLength = 4, maxIntervalMs = 80L)
        "7501000000017".forEachIndexed { index, ch ->
            helper.onCharacter(ch, nowMs = 1_000L + index * 10L)
        }

        assertEquals("7501000000017", helper.onEnter(nowMs = 1_140L))
    }

    @Test
    fun ignoresSlowHumanTypingAndShortBursts() {
        val helper = DesktopScanBurstHelper(minLength = 4, maxIntervalMs = 80L)
        "7501".forEachIndexed { index, ch ->
            helper.onCharacter(ch, nowMs = 1_000L + index * 150L)
        }
        assertNull(helper.onEnter(nowMs = 1_650L))

        "123".forEachIndexed { index, ch ->
            helper.onCharacter(ch, nowMs = 2_000L + index * 10L)
        }
        assertNull(helper.onEnter(nowMs = 2_030L))
    }

    @Test
    fun ignoresStaleBurstWhenEnterArrivesLate() {
        val helper = DesktopScanBurstHelper(minLength = 4, maxIntervalMs = 80L)
        "750100".forEachIndexed { index, ch ->
            helper.onCharacter(ch, nowMs = 1_000L + index * 10L)
        }

        assertNull(helper.onEnter(nowMs = 1_500L))
    }
}
