package com.yugahashimoto.andcode.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.yugahashimoto.andcode.AndCodeApplication
import com.yugahashimoto.andcode.R

@Composable
internal fun CodexSummarySettings(app: AndCodeApplication) {
    val store = app.summaries
    val options by store.options.collectAsState()
    val rows by store.rows.collectAsState()
    val sessions by app.catalogRepository.allSessions.collectAsState()
    val ids = sessions.filter { it.runtimeId == app.codexTarget.id && it.session.parentId == null }
        .map { it.session.id }.filter { app.codexRuntime.activeTurnId(it) == null && rows[it]?.busy != true }
    var selection by remember { mutableStateOf(0) }
    var models by remember { mutableStateOf<List<String>?>(null) }
    var batch by remember { mutableStateOf(emptyList<String>()) }
    val default = stringResource(R.string.digest_default)
    val auto = stringResource(R.string.digest_auto)
    val languages = mapOf("" to auto, "Chinese" to "中文", "English" to "English", "Japanese" to "日本語")
    SettingsSection(stringResource(R.string.digest_header)) {
        SettingsToggleRow(Icons.Default.Psychology, stringResource(R.string.digest_enabled), options.enabled,
            { store.configure(options.copy(enabled = it)) }, stringResource(R.string.digest_cost))
        if (options.enabled) {
            SettingsToggleRow(Icons.Default.Edit, stringResource(R.string.digest_titles), options.titles,
                { store.configure(options.copy(titles = it)) }, enabled = options.descriptions)
            SettingsToggleRow(Icons.Default.Notes, stringResource(R.string.digest_descriptions), options.descriptions,
                { store.configure(options.copy(descriptions = it)) }, enabled = options.titles)
            SettingsRow(Icons.Default.Psychology, stringResource(R.string.digest_model), options.model.ifBlank { default }) {
                selection = R.string.digest_model
            }
            SettingsRow(Icons.Default.History, stringResource(R.string.digest_frequency), stringResource(R.string.digest_rounds, options.interval)) {
                selection = R.string.digest_frequency
            }
            SettingsRow(Icons.Default.Language, stringResource(R.string.digest_language), languages[options.language]) {
                selection = R.string.digest_language
            }
            val pending = rows.values.count { it.busy }
            SettingsRow(Icons.Default.Refresh, stringResource(R.string.digest_batch),
                if (pending > 0) stringResource(R.string.digest_pending, pending) else stringResource(R.string.digest_count, ids.size)) {
                if (ids.isNotEmpty()) batch = ids
            }
        }
    }
    if (selection != 0) {
        if (selection == R.string.digest_model) {
            LaunchedEffect(Unit) { models = runCatching { store.models() }.getOrDefault(emptyList()) }
        }
        val choices = when (selection) {
            R.string.digest_language -> languages
            R.string.digest_frequency -> listOf(1, 3, 5, 10, 20).associate { it.toString() to stringResource(R.string.digest_rounds, it) }
            else -> mapOf("" to default) + models.orEmpty().associateWith { it }
        }
        AlertDialog(
            onDismissRequest = { selection = 0 },
            title = { Text(stringResource(selection)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (selection == R.string.digest_model) {
                        if (models == null) LinearProgressIndicator()
                        else if (models.isNullOrEmpty()) Text(stringResource(R.string.digest_no_models))
                    }
                    for ((key, label) in choices) {
                        TextButton(onClick = {
                            store.configure(when (selection) {
                                R.string.digest_language -> options.copy(language = key)
                                R.string.digest_frequency -> options.copy(interval = key.toInt())
                                else -> options.copy(model = key)
                            })
                            selection = 0
                        }, modifier = Modifier.fillMaxWidth()) { Text(label) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selection = 0 }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (batch.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { batch = emptyList() },
            title = { Text(stringResource(R.string.digest_batch)) },
            text = { Text(stringResource(R.string.digest_confirm, batch.size)) },
            confirmButton = {
                TextButton(onClick = {
                    batch.forEach(store::request)
                    batch = emptyList()
                }) { Text(stringResource(R.string.digest_start)) }
            },
            dismissButton = { TextButton(onClick = { batch = emptyList() }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
