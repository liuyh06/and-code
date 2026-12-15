package com.yugahashimoto.andcode.feature.chat

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yugahashimoto.andcode.ui.theme.AndCodeTheme
import kotlinx.coroutines.delay
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.yugahashimoto.andcode.R

private fun SemanticsNode.walk(): Sequence<SemanticsNode> = sequence {
    yield(this@walk)
    for (c in children) yieldAll(c.walk())
}

internal var probeMode = 0

class StreamProbeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        probeMode = intent.getIntExtra("mode", 0)
        val interval = intent.getIntExtra("interval", 75).toLong()
        val story = (1..250).joinToString("\n") { "第${it}段，风从海面吹来，小船穿过晨雾，岸边的灯塔渐渐亮了起来。" }.take(if (probeMode == 3) 4000 else 2000)
        val prompt = ChatMessage("u", true, listOf(ChatPart.Text("q", "写一篇长文")))
        val reply = ChatMessage("a", false, isStreaming = true)
        setContent {
            var length by remember { mutableStateOf(if (probeMode == 4) 0 else 10) }
            var complete by remember { mutableStateOf(false) }
            val view = LocalView.current
            LaunchedEffect(view) {
                val label = getString(R.string.cd_scroll_to_bottom)
                while (true) {
                    delay(250)
                    val nodes = (view as? RootForTest)?.semanticsOwner?.unmergedRootSemanticsNode?.walk()?.toList().orEmpty()
                    val range = nodes.firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) }
                    val button = nodes.firstOrNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true }
                    if (button != null) {
                        val p = button.boundsInWindow.center
                        android.util.Log.i("StreamProbe", "button ${p.x.toInt()} ${p.y.toInt()}")
                    }
                    android.util.Log.i("StreamProbe", "sample len=$length done=$complete value=${range?.value?.invoke()} max=${range?.maxValue?.invoke()} button=${button != null}")
                }
            }
            LaunchedEffect(Unit) {
                delay(1500)
                android.util.Log.i("StreamProbe", "start mode=$probeMode interval=$interval")
                while (length < story.length) {
                    delay(interval)
                    length += if (probeMode == 4) 100 else 10
                    if (length % 250 == 0) android.util.Log.i("StreamProbe", "progress $length")
                }
                android.util.Log.i("StreamProbe", "stream stopped")
                delay(1000)
                complete = true
                android.util.Log.i("StreamProbe", "final reflow")
                delay(1800)
                android.util.Log.i("StreamProbe", "end mode=$probeMode")
            }
            AndCodeTheme {
                Box(Modifier.padding(bottom = if (probeMode == 5 && length in 900..1500) 240.dp else 0.dp)) {
                ChatHomeScreen(
                    state = ChatUiState(backendName = "Probe", sessionId = "probe", isConnected = true, isRunning = !complete,
                        messages = listOf(prompt, reply.copy(isStreaming = !complete, parts = listOf(ChatPart.Text("t", story.take(length) + if (complete) "\n\n## 完成\n\n**最后一行**" else ""))))),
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
}
