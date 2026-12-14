package com.yugahashimoto.andcode.feature.chat

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.yugahashimoto.andcode.ui.theme.AndCodeTheme

class QuoteCheckActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val reply = ChatMessage(isUser = false, parts = listOf(ChatPart.Text("part", "Oranges are orange.\nApples can be green.")))
        setContent {
            AndCodeTheme {
            ChatHomeScreen(
                state = ChatUiState(messages = listOf(reply)),
                providers = emptyList(),
                agents = emptyList(),
                selectedProviderId = null,
                selectedModelId = null,
                selectedAgentId = null,
                runtimeTargets = emptyList(),
                selectedRuntimeId = null,
                onSelectRuntime = {},
                onSelectModel = { _, _ -> },
                onSelectAgent = {},
                onSelectQuestionAnswer = { _, _, _ -> },
                onSubmitQuestion = {},
                onSendMessage = { sent -> android.util.Log.i("QuoteCheck1253", "quote=" + sent.startsWith("> ") + " draft=" + sent.endsWith("why") + " lines=" + sent.lines().size) },
                onPermission = { _, _, _ -> },
                onAbort = {},
                onMic = {},
                onNewChat = {},
                onOpenLocalSetup = {},
                onOpenRemoteSetup = {},
                onOpenDrawer = {},
            )
            }
        }
    }
}
