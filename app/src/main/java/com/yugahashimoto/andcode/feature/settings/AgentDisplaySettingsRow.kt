package com.yugahashimoto.andcode.feature.settings

import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.yugahashimoto.andcode.AndCodeApplication
import com.yugahashimoto.andcode.R
import com.yugahashimoto.andcode.feature.androidcontrol.AndCodeAccessibilityService
import com.yugahashimoto.andcode.feature.androidcontrol.PrivilegedOperation
import com.yugahashimoto.andcode.feature.androidcontrol.agentdisplay.AgentDisplayState
import com.yugahashimoto.andcode.feature.androidcontrol.agentdisplay.AgentDisplayUnavailable
import com.yugahashimoto.andcode.feature.androidcontrol.agentdisplay.DisplayBackend
import com.yugahashimoto.andcode.feature.androidcontrol.agentdisplay.ShizukuDisplay
import com.yugahashimoto.andcode.feature.androidcontrol.agentdisplay.agentDisplayUnavailableReason
import com.yugahashimoto.andcode.feature.androidcontrol.forceStopAllowed
import com.yugahashimoto.andcode.feature.androidcontrol.setForceStopAllowed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Run agent apps in the background": the user-only switch for the agent display.
 *
 * Kept as its own composable that reads the setting itself, rather than taking more parameters on
 * [SettingsScreenV2], which is already well past the size limits (its baseline entries are tied to
 * its exact signature).
 *
 * The switch can only be turned *on* while it could work, and the reason is written under it
 * otherwise. It can always be turned *off*: a user whose Wireless Debugging dropped must still be
 * able to withdraw the setting.
 */
@Composable
internal fun AgentDisplaySettingsRow(
    androidControlEnabled: Boolean,
    adbConnected: Boolean,
) {
    val app = LocalContext.current.applicationContext as? AndCodeApplication ?: return
    val preferences by app.preferences.state.collectAsState()
    val checked = preferences.androidAgentDisplayEnabled
    val backend by ShizukuDisplay.backend.collectAsState()
    val available by ShizukuDisplay.available.collectAsState()
    val failed by ShizukuDisplay.failed.collectAsState()
    val selected = backend != DisplayBackend.ADB
    val detail = when {
        !available -> R.string.shizuku_display_missing
        failed -> R.string.shizuku_display_failed
        backend == DisplayBackend.WAITING -> R.string.shizuku_display_waiting
        selected -> R.string.shizuku_display_ready
        else -> R.string.shizuku_display_info
    }
    SettingsToggleRow(
        icon = Icons.Default.Smartphone,
        title = stringResource(R.string.shizuku_display_title),
        subtitle = stringResource(detail),
        checked = selected,
        onCheckedChange = { if (it) ShizukuDisplay.enable() else ShizukuDisplay.disable() },
        enabled = selected || (androidControlEnabled && available && Build.VERSION.SDK_INT >= 30),
    )
    if (androidControlEnabled) {
        DeviceToolSettings(app, backend == DisplayBackend.SHIZUKU)
    }
    SettingsDivider()
    val connected = if (selected) backend == DisplayBackend.SHIZUKU else adbConnected
    val unavailable = agentDisplayUnavailableReason(androidControlEnabled, Build.VERSION.SDK_INT, connected)
    val displayState by app.agentDisplaySession.state.collectAsState()
    val description = stringResource(R.string.android_agent_display_subtitle)
    val reason =
        when (unavailable) {
            null -> null
            AgentDisplayUnavailable.ANDROID_CONTROL_OFF -> stringResource(R.string.android_agent_display_needs_control)
            AgentDisplayUnavailable.ANDROID_TOO_OLD -> stringResource(R.string.android_agent_display_needs_android_11)
            AgentDisplayUnavailable.ADB_NOT_CONNECTED -> if (selected) null else stringResource(R.string.android_agent_display_needs_adb)
        }
    val status = if (checked) agentDisplayStatusText(displayState) else null
    val subtitle = listOfNotNull(description, reason, status).joinToString("\n")
    SettingsToggleRow(
        icon = Icons.Default.Smartphone,
        title = stringResource(R.string.android_agent_display_title),
        subtitle = subtitle,
        checked = checked,
        onCheckedChange = app.preferences::setAndroidAgentDisplayEnabled,
        enabled = unavailable == null || checked,
    )
}

/** The line under the switch while the setting is on, or null when there is nothing to say. */
@Composable
private fun agentDisplayStatusText(state: AgentDisplayState): String? =
    when (state) {
        AgentDisplayState.Off -> null
        AgentDisplayState.Starting -> stringResource(R.string.android_agent_display_status_starting)
        is AgentDisplayState.Ready -> stringResource(R.string.android_agent_display_status_running, state.displayId)
        is AgentDisplayState.Lost -> stringResource(R.string.android_agent_display_status_lost, state.reason)
    }

@Composable
private fun DeviceToolSettings(app: AndCodeApplication, shizukuReady: Boolean) {
    var allowed by remember { mutableStateOf(forceStopAllowed(app)) }
    SettingsDivider()
    SettingsToggleRow(
        icon = Icons.Default.Smartphone,
        title = stringResource(R.string.device_force_stop_title),
        subtitle = stringResource(R.string.device_force_stop_detail),
        checked = allowed,
        onCheckedChange = {
            setForceStopAllowed(app, it)
            allowed = it
        },
    )
    if (!shizukuReady) return
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(AndCodeAccessibilityService.isRunning()) }
    LaunchedEffect(Unit) {
        while (true) {
            active = AndCodeAccessibilityService.isRunning()
            delay(1000)
        }
    }
    if (!active) {
        SettingsDivider()
        SettingsRow(
            icon = Icons.Default.Smartphone,
            title = stringResource(R.string.device_accessibility_enable),
            value = when {
                busy -> stringResource(R.string.device_accessibility_wait)
                failed -> stringResource(R.string.device_accessibility_failed)
                else -> null
            },
            onClick = {
                if (!busy) {
                    busy = true
                    scope.launch {
                        try {
                            val requested = withContext(Dispatchers.IO) {
                                runCatching { ShizukuDisplay.tool(PrivilegedOperation.ACCESSIBILITY).exitCode == 0 }
                                    .getOrDefault(false)
                            }
                            if (requested) delay(2000)
                            active = AndCodeAccessibilityService.isRunning()
                            failed = !active
                        } finally {
                            busy = false
                        }
                    }
                }
            },
        )
    }
}
