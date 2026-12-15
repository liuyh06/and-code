package com.yugahashimoto.andcode.feature.chat

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import com.yugahashimoto.andcode.runtime.LocalAgent
import com.yugahashimoto.andcode.runtime.local.CodexModels
import com.yugahashimoto.andcode.ui.theme.AndCodeTheme
import kotlinx.serialization.json.*

class EffortActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val entries = intent.getStringExtra("entries").orEmpty().split(":")
        val before = intent.getBooleanExtra("before", false)
        val catalog = CodexModels.catalog(buildJsonObject {
            putJsonArray("data") {
                for (entry in entries) addJsonObject {
                    put("id",entry.substringBefore("="))
                    put("displayName",entry.substringAfter("=").replace("_"," "))
                    putJsonArray("supportedReasoningEfforts") { addJsonObject { put("reasoningEffort","medium") } }
                }
            }
        }, true)
        setContent { AndCodeTheme {
            var selected by remember { mutableStateOf(entries.first().substringBefore("=")) }
            var favorites by remember { mutableStateOf(emptySet<String>()) }
            ModelAndRuntimePickerSheet(
                runtimeTargets=emptyList(),
                selectedRuntimeId=if(before) LocalAgent.OPEN_CODE.targetId else LocalAgent.CODEX.targetId,
                onSelectRuntime={}, providers=catalog.all, selectedProviderId="openai", selectedModelId=selected,
                onSelectModel={_,id->selected=id}, favoriteModelKeys=favorites,
                onToggleFavorite={p,m->val k="$p/$m"; favorites=if(k in favorites) favorites-k else favorites+k},
                onDismiss={finish()}
            )
        } }
    }
}
