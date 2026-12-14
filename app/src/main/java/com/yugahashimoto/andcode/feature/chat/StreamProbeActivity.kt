package com.yugahashimoto.andcode.feature.chat

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import com.yugahashimoto.andcode.ui.theme.AndCodeTheme
import kotlinx.coroutines.delay

internal var probeMode = 0

class StreamProbeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        probeMode = intent.getIntExtra("mode", 0)
        val interval = intent.getIntExtra("interval", 75).toLong()
        val story = (1..100).joinToString("\n") { "第${it}段，风从海面吹来，小船穿过晨雾，岸边的灯塔渐渐亮了起来。" }.take(2000)
        val prompt = ChatMessage("u", true, listOf(ChatPart.Text("q", "写一篇长文")))
        val reply = ChatMessage("a", false, isStreaming = true)
        setContent {
            var length by remember { mutableStateOf(10) }
            LaunchedEffect(Unit) {
                delay(1500)
                android.util.Log.i("StreamProbe", "start mode=$probeMode interval=$interval")
                while (length < story.length) {
                    delay(interval)
                    length += 10
                }
                delay(1500)
                android.util.Log.i("StreamProbe", "end mode=$probeMode")
            }
            AndCodeTheme {
                ChatHomeScreen(
                    state = ChatUiState(backendName = "Probe", sessionId = "probe", isConnected = true, isRunning = true,
                        messages = listOf(prompt, reply.copy(parts = listOf(ChatPart.Text("t", story.take(length)))))),
            providers = emptyList(),
            agents = emptyList(),
            selectedProviderId = null,
            selectedModelId = null,
            selectedAgentId = null,
            runtimeTargets = emptyList(),
            selectedRuntimeId = null,
            forcesQueue = true,
            onSelectRuntime = {},
            onSelectModel = { _, _ -> },
            onSelectAgent = {},
            onSelectQuestionAnswer = { _, _, _ -> },
            onSubmitQuestion = {},
            onSendMessage = {},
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
