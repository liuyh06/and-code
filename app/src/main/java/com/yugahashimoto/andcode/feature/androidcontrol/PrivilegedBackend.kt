package com.yugahashimoto.andcode.feature.androidcontrol

import android.os.ParcelFileDescriptor
import com.yugahashimoto.andcode.feature.androidcontrol.agentdisplay.ShizukuDisplay
import com.yugahashimoto.andcode.runtime.local.AdbConnectionState
import com.yugahashimoto.andcode.runtime.local.AdbShellRunner
import com.yugahashimoto.andcode.runtime.local.LocalRuntimeCommandResult
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardOpenOption
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Pin each operation to one transport. In particular an install must never be submitted twice. */
internal class PrivilegedBackend(
    private val workspace: File?,
    private val adbState: () -> AdbConnectionState,
    private val runner: AdbShellRunner?,
) {
    val transport: ShellTransport
        get() = selectTransport(ShizukuDisplay.backend.value, adbState() is AdbConnectionState.Connected)

    fun target(): String? = when (transport) {
        ShellTransport.SHIZUKU -> null
        ShellTransport.ADB -> checkNotNull((adbState() as? AdbConnectionState.Connected)?.target)
        ShellTransport.UNAVAILABLE -> error("Connect Shizuku or Wireless Debugging in AndCode Settings.")
    }

    private fun adb(target: String, command: String, seconds: Long) =
        checkNotNull(runner).runShell(withAdbConnect(target, command), seconds)

    fun logcat(lines: Int, filter: String): LocalRuntimeCommandResult {
        logcatArgs(lines, filter)
        val serial = target()
        if (serial != null) {
            val suffix = if (filter.isEmpty()) "" else " -s -- '$filter'"
            return adb(serial, "adb -s '$serial' logcat -d -t $lines$suffix", 15)
        }
        return receive(PrivilegedOperation.LOGCAT, filter, lines.toLong()) { input ->
            input.bufferedReader().use { it.readText() }
        }
    }

    fun screenshot(path: String): LocalRuntimeCommandResult {
        val serial = target()
        if (serial != null) return adb(serial, adbScreenshotCommand(serial, path), 30)
        val file = workspaceFile(checkNotNull(workspace), path)
        val parent = checkNotNull(file.parentFile)
        check(parent.isDirectory || parent.mkdirs())
        val temp = File.createTempFile("capture-", ".png", parent)
        try {
            val result = receive(PrivilegedOperation.SCREENSHOT) { input ->
                Files.newOutputStream(temp.toPath(), StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS).use { input.copyTo(it) }
                ""
            }
            if (result.exitCode == 0) {
                check(temp.length() > 8 && temp.renameTo(file)) { "Could not save screenshot" }
            }
            return result
        } finally {
            temp.delete()
        }
    }

    fun install(serial: String?, path: String): LocalRuntimeCommandResult {
        require(AndroidControlBridge.isSafeWorkspaceApkPath(path))
        if (serial != null) return adb(serial, "adb -s '$serial' install -r '$path'", 60)
        val file = workspaceFile(checkNotNull(workspace), path)
        check(file.isFile && file.length() > 0) { "Missing or empty APK" }
        val (read, write) = ParcelFileDescriptor.createPipe()
        val transfer = worker {
            ParcelFileDescriptor.AutoCloseOutputStream(write).use { output ->
                Files.newInputStream(file.toPath(), LinkOption.NOFOLLOW_LINKS).use { it.copyTo(output) }
            }
        }
        return read.use {
            val result = ShizukuDisplay.tool(PrivilegedOperation.INSTALL, count = file.length(), stream = it)
            if (result.exitCode == 0) transfer.get(5, TimeUnit.SECONDS)
            result
        }
    }

    fun verify(serial: String?, pkg: String): LocalRuntimeCommandResult =
        if (serial == null) ShizukuDisplay.tool(PrivilegedOperation.VERIFY_INSTALL, pkg)
        else adb(serial, "adb -s '$serial' shell '${installCheck(pkg)}'", 20)

    fun stop(pkg: String, user: Int): LocalRuntimeCommandResult {
        require(AppAndroidControlExecutor.PACKAGE_NAME_PATTERN.matches(pkg))
        val serial = target()
        return if (serial == null) ShizukuDisplay.tool(PrivilegedOperation.FORCE_STOP, pkg)
        else adb(serial, "adb -s '$serial' shell am force-stop --user $user $pkg", 15)
    }

    /** Stream bytes through a pipe instead of putting screenshots, APKs or logcat in Binder bundles. */
    private fun receive(
        op: PrivilegedOperation,
        arg: String = "",
        count: Long = 0,
        consume: (InputStream) -> String,
    ): LocalRuntimeCommandResult {
        val (read, write) = ParcelFileDescriptor.createPipe()
        val transfer = worker { ParcelFileDescriptor.AutoCloseInputStream(read).use(consume) }
        val result = write.use { ShizukuDisplay.tool(op, arg, count, it) }
        return if (result.exitCode == 0) result.copy(output = transfer.get(5, TimeUnit.SECONDS)) else result
    }

    private fun <T> worker(action: () -> T): FutureTask<T> =
        FutureTask<T> { action() }.also { task -> thread(isDaemon = true) { task.run() } }
}

internal fun forceStopAllowed(context: android.content.Context) =
    context.getSharedPreferences("android_device_tools", android.content.Context.MODE_PRIVATE)
        .getBoolean("force_stop", false)

internal fun setForceStopAllowed(context: android.content.Context, enabled: Boolean) {
    context.getSharedPreferences("android_device_tools", android.content.Context.MODE_PRIVATE)
        .edit().putBoolean("force_stop", enabled).apply()
}
