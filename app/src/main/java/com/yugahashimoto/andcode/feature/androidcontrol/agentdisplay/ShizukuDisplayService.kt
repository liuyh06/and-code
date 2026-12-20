package com.yugahashimoto.andcode.feature.androidcontrol.agentdisplay

import android.content.Context
import android.os.Binder
import android.os.Bundle
import android.system.Os
import androidx.annotation.Keep
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** Non-daemon Shizuku UserService. The only file we install is our packaged helper. */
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
        val process = ProcessBuilder("/system/bin/sh", "-c", call.command(null)).redirectErrorStream(true).start()
        process.outputStream.close()
        val output = StringBuffer()
        val reader = thread(isDaemon = true) {
            runCatching {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { if (output.length < 16384) output.append(it.take(16384)).append('\n') }
                }
            }
        }
        return try {
            if (!process.waitFor(timeoutSeconds.coerceIn(1L, 60L), TimeUnit.SECONDS)) {
                process.destroyForcibly()
                result(124, "Display operation timed out")
            } else {
                reader.join(1000)
                result(process.exitValue(), output.toString())
            }
        } finally {
            process.inputStream.close()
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
