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
        val effort = intent.getStringExtra("effort") ?: "medium"
        val codex = effort != "open"
        val models = CodexModels.catalog(buildJsonObject {
            putJsonArray("data") {
                addJsonObject {
                    put("id","offline")
                    if(effort!="unknown") put("defaultReasoningEffort",effort)
                    putJsonArray("supportedReasoningEfforts") {
                        for(level in listOf("low","medium","high")) addJsonObject { put("reasoningEffort",level) }
                    }
                }
            }
        }, true)
        setContent { AndCodeTheme {
            var selected by remember { mutableStateOf<String?>(null) }
            var auto by remember { mutableStateOf(true) }
            ChatHomeScreen(
                state = ChatUiState(backendName="Offline", isConnected=true, selectedVariant=selected),
                providers=models.all, agents=CodexModels.agents(),
                selectedProviderId="openai", selectedModelId="offline", selectedAgentId="codex",
                runtimeTargets=emptyList(),
                selectedRuntimeId=if(codex) LocalAgent.CODEX.targetId else LocalAgent.OPEN_CODE.targetId,
                onSelectVariant={selected=it}, autoAcceptPermissions=auto, onToggleAutoAccept={auto=it},
                onSelectRuntime={}, onSelectModel={_,_->}, onSelectAgent={},
                onSelectQuestionAnswer={_,_,_->}, onSubmitQuestion={}, onSendMessage={}, onPermission={_,_,_->},
                onAbort={},onMic={},onNewChat={},onOpenLocalSetup={},onOpenRemoteSetup={},onOpenDrawer={}
            )
        } }
    }
}
