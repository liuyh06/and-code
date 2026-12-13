package com.yugahashimoto.andcode.ui

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yugahashimoto.andcode.R
import com.yugahashimoto.andcode.ui.theme.LocalThemeColors

internal class ActivityPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("drawer_activity", Context.MODE_PRIVATE)
    var options by mutableStateOf(
        ActivityOptions(
            enabled = prefs.getBoolean("enabled", false),
            priority = prefs.getBoolean("priority", true),
            pinned = prefs.getBoolean("pinned", true),
            recent = prefs.getBoolean("recent", true),
            clearedThrough = prefs.getLong("clearedThrough", 0L),
        ),
    )
        private set

    fun save(value: ActivityOptions) {
        options = value
        prefs.edit()
            .putBoolean("enabled", value.enabled)
            .putBoolean("priority", value.priority)
            .putBoolean("pinned", value.pinned)
            .putBoolean("recent", value.recent)
            .putLong("clearedThrough", value.clearedThrough)
            .apply()
    }
}

@Composable
internal fun rememberActivityPreferences(): ActivityPreferences {
    val context = LocalContext.current
    return remember(context) { ActivityPreferences(context) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ActivityToggle(
    enabled: Boolean,
    attention: Boolean,
    onToggle: () -> Unit,
    onOptions: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier =
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .semantics { selected = enabled }
                .combinedClickable(
                    role = Role.Button,
                    onClick = onToggle,
                    onLongClick = onOptions,
                    onLongClickLabel = stringResource(R.string.drawer_activity_options),
                ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(36.dp).background(if (enabled) colors.primaryContainer else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.MonitorHeart,
                stringResource(R.string.drawer_activity),
                tint = if (enabled) colors.onPrimaryContainer else colors.onSurfaceVariant,
            )
            if (attention) {
                Box(Modifier.align(Alignment.TopEnd).size(9.dp).background(LocalThemeColors.current.statusPermission, CircleShape))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActivityOptionsSheet(
    options: ActivityOptions,
    onSave: (ActivityOptions) -> Unit,
    onRead: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.drawer_activity_options), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
        ActivityOption(R.string.drawer_priority, options.priority, options.pinned || options.recent) {
            onSave(options.copy(priority = it))
        }
        ActivityOption(R.string.drawer_pinned, options.pinned, options.priority || options.recent) {
            onSave(options.copy(pinned = it))
        }
        ActivityOption(R.string.recent_sessions, options.recent, options.priority || options.pinned) {
            onSave(options.copy(recent = it))
        }
        TextButton(onClick = onRead, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.inbox_mark_all_read)) }
        TextButton(
            onClick = { onSave(options.copy(clearedThrough = System.currentTimeMillis())) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.drawer_clear_read)) }
        TextButton(onClick = { onSave(ActivityOptions(enabled = options.enabled)) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.drawer_restore))
        }
    }
}

@Composable
private fun ActivityOption(
    label: Int,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, enabled, Role.Checkbox, onChange).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), Modifier.weight(1f))
        Checkbox(checked, onCheckedChange = null, enabled = enabled)
    }
}
