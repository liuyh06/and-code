package com.yugahashimoto.andcode.feature.chat

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.yugahashimoto.andcode.ui.theme.AndCodeTheme

class QuoteCheckActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val reply = ChatMessage(isUser = false, parts = listOf(ChatPart.Text("part", "Oranges are orange.\nApples can be green.")))
        val items = (1..42).map { n -> ChatMessage(id = "r$n", isUser = n % 2 == 0, parts = listOf(ChatPart.Text("p$n", "Line $n of the long offline conversation"))) } + reply
        val media = ChatMessage(isUser = false, parts = listOf(ChatPart.Text("media", "![Diagram](diagram.png)\n\n```\nexample\n```")))
        setContent {
            AndCodeTheme {
            var page by remember { mutableStateOf(0) }
            var clip by remember { mutableStateOf("sentinel") }
            val original = LocalClipboardManager.current
            val buffer = remember(original) {
                object : ClipboardManager by original {
                    override fun setText(annotatedString: AnnotatedString) {
                        clip = annotatedString.text
                        android.util.Log.i("QuoteCheck1253", "copy=" + (clip=="Oranges"))
                    }
                    override fun getText(): AnnotatedString = AnnotatedString(clip)
                }
            }
            val state = remember(page) {
                ChatUiState(sessionId="s$page", chatGeneration=page.toLong(), messages=when(page) {
                    0 -> items
                    1 -> listOf(media)
                    else -> listOf(reply)
                }, isReadOnly=page==2)
            }
            CompositionLocalProvider(LocalClipboardManager provides buffer) {
            Column {
            Row {
                Button(onClick={ page=(page+1)%3 }) { Text("Chat $page") }
                Button(onClick={ clip="sentinel" }) { Text("Reset") }
                Text(clip.take(14),color=MaterialTheme.colorScheme.primary)
            }
            Box(Modifier.weight(1f)) {
            ChatHomeScreen(
                state = state,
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
        }
    }
}
