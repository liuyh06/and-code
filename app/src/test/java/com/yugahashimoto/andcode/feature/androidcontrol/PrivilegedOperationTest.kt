package com.yugahashimoto.andcode.feature.androidcontrol

import com.yugahashimoto.andcode.feature.androidcontrol.agentdisplay.DisplayBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class PrivilegedOperationTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun preferShizukuAndOnlySelectAnAvailableFallback() {
        assertEquals(ShellTransport.SHIZUKU, selectTransport(DisplayBackend.SHIZUKU, true))
        assertEquals(ShellTransport.SHIZUKU, selectTransport(DisplayBackend.SHIZUKU, false))
        assertEquals(ShellTransport.ADB, selectTransport(DisplayBackend.WAITING, true))
        assertEquals(ShellTransport.UNAVAILABLE, selectTransport(DisplayBackend.WAITING, false))
        assertEquals(ShellTransport.ADB, selectTransport(DisplayBackend.ADB, true))
        assertEquals(ShellTransport.UNAVAILABLE, selectTransport(DisplayBackend.ADB, false))
    }

    @Test
    fun accessibilityPreservesExistingEntriesAndDoesNotDuplicate() {
        val component = "com.demo/com.example.Service"
        val previous = "org.demo/.Reader:other.app/other.app.Reader"
        assertEquals(component, withAccessibilityService("null\n", component))
        assertEquals("$previous:$component", withAccessibilityService(previous, component))
        assertEquals("$previous:$component", withAccessibilityService("$previous:$component", component))
        assertEquals("com.demo/.Reader", withAccessibilityService("com.demo/.Reader", "com.demo/com.demo.Reader"))
        assertThrows(IllegalArgumentException::class.java) { withAccessibilityService("Permission denied", component) }
    }

    @Test
    fun operationArgumentsRejectFlagsAndCommandFragments() {
        assertEquals(listOf("logcat", "-d", "-t", "10", "-s", "--", "Tag:I"), logcatArgs(10, "Tag:I"))
        assertThrows(IllegalArgumentException::class.java) { logcatArgs(100, "-c") }
        assertThrows(IllegalArgumentException::class.java) { logcatArgs(501, "") }
        assertThrows(IllegalArgumentException::class.java) { installCheck("test.package; id") }
    }

    @Test
    fun fileTransferRejectsLinksAndParentTraversal() {
        val root = folder.newFolder("workspace")
        val actual = root.resolve("real.apk").apply { writeText("test") }
        assertEquals(actual.canonicalFile, workspaceFile(root, "/workspace/real.apk"))
        Files.createSymbolicLink(root.resolve("link.apk").toPath(), actual.toPath())
        assertThrows(IllegalArgumentException::class.java) { workspaceFile(root, "/workspace/link.apk") }
        assertThrows(IllegalArgumentException::class.java) { workspaceFile(root, "/workspace/../outside.apk") }
    }
}
