package com.yugahashimoto.andcode.feature.androidcontrol

import com.yugahashimoto.andcode.feature.androidcontrol.agentdisplay.DisplayBackend
import java.io.File

/** Closed set of device operations. Never accept shell fragments from a Binder or MCP client. */
internal enum class PrivilegedOperation { LOGCAT, SCREENSHOT, INSTALL, VERIFY_INSTALL, FORCE_STOP, ACCESSIBILITY }

internal enum class ShellTransport { SHIZUKU, ADB, UNAVAILABLE }

internal fun selectTransport(mode: DisplayBackend, adbReady: Boolean): ShellTransport =
    when {
        mode == DisplayBackend.SHIZUKU -> ShellTransport.SHIZUKU
        adbReady -> ShellTransport.ADB
        else -> ShellTransport.UNAVAILABLE
    }

internal val logFilterPattern = Regex("[A-Za-z0-9_.*][A-Za-z0-9_.:*-]{0,127}")

internal fun logcatArgs(lines: Int, filter: String): List<String> {
    require(lines in 1..AndroidControlBridge.MAX_LOGCAT_LINES)
    require(filter.isEmpty() || logFilterPattern.matches(filter))
    return listOf("logcat", "-d", "-t", lines.toString()) +
        if (filter.isEmpty()) emptyList() else listOf("-s", "--", filter)
}

internal fun installCheck(packageName: String): String {
    require(AppAndroidControlExecutor.PACKAGE_NAME_PATTERN.matches(packageName))
    return "pm list packages $packageName; dumpsys package $packageName | grep -m1 lastUpdateTime="
}

/** Preserve existing services, including their order and abbreviated component names. */
internal fun withAccessibilityService(current: String, component: String): String {
    val previous = current.trim().takeUnless { it == "null" }.orEmpty()
    val entries = previous.split(':').filter(String::isNotEmpty)
    require(entries.all { it.contains('/') && it.none(Char::isWhitespace) }) { "Unexpected accessibility service list" }
    val pkg = component.substringBefore('/')
    val short = component.replace("/$pkg.", "/.")
    return if (entries.any { it == component || it == short }) previous else (entries + component).joinToString(":")
}

internal fun workspaceFile(root: File, guestPath: String): File {
    require(guestPath.startsWith("/workspace/"))
    val base = root.canonicalFile
    val file = File(base, guestPath.removePrefix("/workspace/"))
    require(file.canonicalFile == file && file.path.startsWith(base.path + File.separator)) {
        "Refusing a linked or non-canonical workspace path"
    }
    return file
}
