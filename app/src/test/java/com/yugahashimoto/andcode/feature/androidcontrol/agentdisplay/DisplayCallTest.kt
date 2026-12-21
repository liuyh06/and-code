package com.yugahashimoto.andcode.feature.androidcontrol.agentdisplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class DisplayCallTest {
    @Test
    fun shizukuSurvivesAdbLossAndNeverFallsBackWhileWaiting() {
        val adb = "127.0.0.1:37400"
        assertEquals(adb, displayTarget(DisplayBackend.ADB, adb))
        assertNull(displayTarget(DisplayBackend.ADB, null))
        assertNull(displayTarget(DisplayBackend.WAITING, adb))
        assertEquals(SHIZUKU_TARGET, displayTarget(DisplayBackend.SHIZUKU, adb))
        assertEquals(SHIZUKU_TARGET, displayTarget(DisplayBackend.SHIZUKU, null))
    }

    @Test
    fun directCommandsQuoteOnceAndRejectMainScreen() {
        val url = "https://example.org/?a='x'&b=2"
        val call = DisplayCall(DisplayOperation.URL, url, 42)
        assertEquals("am start --display 42 -a android.intent.action.VIEW -d " + shellQuote(url), call.command(null))
        assertEquals(AgentDisplayCommands.startUrl("serial", 42, url), call.command("serial"))
        assertEquals("input -d 42 keyevent 4", DisplayCall(DisplayOperation.BACK, x = 42).command(null))
        assertThrows(IllegalArgumentException::class.java) { call.copy(x = 0).command(null) }
        assertThrows(IllegalArgumentException::class.java) { DisplayCall(DisplayOperation.PING, "bad").command(null) }
    }
}
