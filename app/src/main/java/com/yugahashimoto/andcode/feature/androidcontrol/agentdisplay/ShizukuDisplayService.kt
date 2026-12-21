package com.yugahashimoto.andcode.feature.androidcontrol.agentdisplay

import android.content.ComponentName
import android.content.Context
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.system.Os
import androidx.annotation.Keep
import com.yugahashimoto.andcode.feature.androidcontrol.AndCodeAccessibilityService
import com.yugahashimoto.andcode.feature.androidcontrol.AppAndroidControlExecutor
import com.yugahashimoto.andcode.feature.androidcontrol.PrivilegedOperation
import com.yugahashimoto.andcode.feature.androidcontrol.installCheck
import com.yugahashimoto.andcode.feature.androidcontrol.logcatArgs
import com.yugahashimoto.andcode.feature.androidcontrol.withAccessibilityService
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** Non-daemon Shizuku UserService. Only predefined operations can cross this Binder interface. */
@Keep
class ShizukuDisplayService(private val context: Context) : IDisplayService.Stub() {
    override fun destroy() = exitProcess(0)

    override fun perform(operation: String, argument: String, x: Int, y: Int, z: Int, timeoutSeconds: Long): Bundle {
        check(Binder.getCallingUid() == context.applicationInfo.uid)
        val call = DisplayCall(DisplayOperation.valueOf(operation), argument, x, y, z)
        if (call.operation == DisplayOperation.COPY) {
            installHelper()
            return result(0, "")
        }
        return runProcess(listOf("/system/bin/sh", "-c", call.command(null)), timeoutSeconds.coerceIn(1L, 60L))
    }

    override fun runTool(operation: String, argument: String, count: Long, stream: ParcelFileDescriptor?): Bundle =
        stream.use {
            check(Binder.getCallingUid() == context.applicationInfo.uid)
            val user = (context.applicationInfo.uid / 100000).toString()
            when (PrivilegedOperation.valueOf(operation)) {
                PrivilegedOperation.LOGCAT -> {
                    require(count in 1L..500L)
                    ParcelFileDescriptor.AutoCloseOutputStream(requireNotNull(stream)).use { out ->
                        runProcess(logcatArgs(count.toInt(), argument), output = out)
                    }
                }
                PrivilegedOperation.SCREENSHOT -> {
                    val capture = File.createTempFile("andcode-", ".png", File("/data/local/tmp"))
                    try {
                        val status = runProcess(listOf("screencap", "-p", capture.path), seconds = 30)
                        if (status.getInt("code") == 0) {
                            ParcelFileDescriptor.AutoCloseOutputStream(requireNotNull(stream)).use { out ->
                                capture.inputStream().use { input -> input.copyTo(out) }
                            }
                        }
                        status
                    } finally {
                        capture.delete()
                    }
                }
                PrivilegedOperation.INSTALL -> {
                    require(count > 0)
                    ParcelFileDescriptor.AutoCloseInputStream(requireNotNull(stream)).use { input ->
                        runProcess(listOf("pm", "install", "-r", "-S", count.toString(), "-"), 60, input)
                    }
                }
                PrivilegedOperation.VERIFY_INSTALL ->
                    runProcess(listOf("/system/bin/sh", "-c", installCheck(argument)))
                PrivilegedOperation.FORCE_STOP -> {
                    require(AppAndroidControlExecutor.PACKAGE_NAME_PATTERN.matches(argument))
                    runProcess(listOf("am", "force-stop", "--user", user, argument))
                }
                PrivilegedOperation.ACCESSIBILITY -> enableAccessibility(user)
            }
        }

    /** Called only by the explicit Settings action. Never take a component name from the caller. */
    private fun enableAccessibility(user: String): Bundle {
        val component = ComponentName(context, AndCodeAccessibilityService::class.java).flattenToString()
        val settings = listOf("settings", "--user", user)
        val key = "enabled_accessibility_services"
        val before = runProcess(settings + listOf("get", "secure", key))
        if (before.getInt("code") != 0) return before
        val updated = withAccessibilityService(before.getString("output").orEmpty(), component)
        val write = runProcess(settings + listOf("put", "secure", key, updated))
        if (write.getInt("code") != 0) return write
        return runProcess(settings + listOf("put", "secure", "accessibility_enabled", "1"))
    }

    private fun runProcess(
        args: List<String>,
        seconds: Long = 15,
        input: InputStream? = null,
        output: OutputStream? = null,
    ): Bundle {
        val process = ProcessBuilder(args).redirectErrorStream(true).start()
        val text = ByteArrayOutputStream()
        val reader = FutureTask<Unit> {
            process.inputStream.use { source ->
                val buffer = ByteArray(8192)
                while (true) {
                    val n = source.read(buffer)
                    if (n < 0) break
                    if (output != null) output.write(buffer, 0, n)
                    else if (text.size() < 32768) text.write(buffer, 0, n)
                }
            }
        }
        val writer = FutureTask<Long?> { process.outputStream.use { dest -> input?.copyTo(dest) } }
        thread(isDaemon = true) { reader.run() }
        thread(isDaemon = true) { writer.run() }
        return try {
            if (!process.waitFor(seconds, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                result(124, "Device operation timed out")
            } else {
                reader.get(3, TimeUnit.SECONDS)
                if (process.exitValue() == 0) writer.get(3, TimeUnit.SECONDS)
                result(process.exitValue(), text.toString("UTF-8"))
            }
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }

    private fun installHelper() {
        val apk = File(AgentDisplayCommands.DEVICE_APK)
        val temp = File.createTempFile("andcode-display-", ".apk", apk.parentFile)
        try {
            Os.chmod(temp.path, 384) // 0600
            context.assets.open(AssetHelperApkSource.ASSET_PATH).use { input ->
                temp.outputStream().use { input.copyTo(it) }
            }
            Os.rename(temp.path, apk.path)
        } finally {
            temp.delete()
        }
    }

    private fun result(code: Int, output: String) = Bundle().apply {
        putInt("code", code)
        putString("output", output)
    }
}
