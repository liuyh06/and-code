package com.yugahashimoto.andcode.feature.androidcontrol.agentdisplay

internal enum class DisplayOperation { HASH, COPY, START, STATE, LOG, PING, STOP, APP, URL, BACK }

/** The Binder interface accepts display operations only, never arbitrary shell text. */
internal data class DisplayCall(
    val operation: DisplayOperation,
    val argument: String = "",
    val x: Int = 0,
    val y: Int = 0,
    val z: Int = 0,
) {
    fun command(target: String?): String = with(AgentDisplayCommands) {
        when (operation) {
            DisplayOperation.HASH -> sha256(target)
            DisplayOperation.COPY -> push(requireNotNull(target), argument)
            DisplayOperation.START -> start(target, x, y, z, argument)
            DisplayOperation.STATE -> readState(target)
            DisplayOperation.LOG -> readLogTail(target)
            DisplayOperation.PING -> ping(target, argument)
            DisplayOperation.STOP -> stop(target, argument)
            DisplayOperation.APP -> startApp(target, positiveDisplay(), argument)
            DisplayOperation.URL -> startUrl(target, positiveDisplay(), argument)
            DisplayOperation.BACK -> keyEvent(target, positiveDisplay(), KEYCODE_BACK)
        }
    }

    private fun positiveDisplay() = x.also { require(it > 0) }
}

enum class DisplayBackend { ADB, WAITING, SHIZUKU }

internal const val SHIZUKU_TARGET = "shizuku"

internal fun displayTarget(backend: DisplayBackend, adbTarget: String?): String? =
    when (backend) {
        DisplayBackend.ADB -> adbTarget
        DisplayBackend.WAITING -> null
        DisplayBackend.SHIZUKU -> SHIZUKU_TARGET
    }
