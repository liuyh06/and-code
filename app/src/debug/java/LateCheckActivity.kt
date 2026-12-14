package com.yugahashimoto.andcode.feature.chat

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import com.yugahashimoto.andcode.core.api.*
import com.yugahashimoto.andcode.runtime.*
import com.yugahashimoto.andcode.runtime.local.*
import com.yugahashimoto.andcode.ui.theme.AndCodeTheme
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import java.io.File

class LateCheckActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val file = File(cacheDir, "offline-replay.json")
        val store = ClaudeMessageStore(file, defaultCodexJson)
        store.remove("s")
        val backend = FakeBackend(store)
        val vm = ChatViewModel(backend)
        val parser = CodexItemParser(store::list)
        setContent {
            val state by vm.uiState.collectAsState()
            AndCodeTheme {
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
        lifecycleScope.launch {
            try {
                suspend fun send(method: String, raw: String) {
                    val parsed = parser.handleNotification("s", method, Json.parseToJsonElement(raw).jsonObject)
                    parsed.messages.forEach { store.upsert("s",it) }
                    parsed.events.forEach { backend.events.emit(it) }
                    delay(220)
                }
                fun snapshot(stage: String) {
                    val state=vm.uiState.value
                    val reply=state.messages.single()
                    val tools=reply.parts.filterIsInstance<ChatPart.Tool>()
                    val rows=groupConversationTimeline(state.messages)
                    Log.i("LateCheck1253", "$stage running="+state.isRunning+" text="+reply.text+" ids="+reply.parts.map{it.id}+" tools="+tools.map{it.status to it.output}+" rows="+rows.map{it.id}+" end="+reply.completedAt)
                    check(!state.isRunning && !reply.isStreaming)
                    check(reply.text=="Final reply" && tools.map{it.id}==listOf("a","b"))
                    check(rows.filterIsInstance<TimelineEntry.Activity>().size==1)
                    if(stage!="idle") check(tools.first().output=="late result" && tools.first().status==ToolStatus.COMPLETED)
                }
                vm.openSession("s")
                delay(1300)
                send("turn/started", """{"turn":{"id":"t"}}""")
                send("item/started", """{"turnId":"t","item":{"type":"commandExecution","id":"a","status":"inProgress","command":"echo A"}}""")
                send("item/completed", """{"turnId":"t","item":{"type":"commandExecution","id":"b","status":"completed","command":"echo B","aggregatedOutput":"early result"}}""")
                send("item/completed", """{"turnId":"t","item":{"type":"agentMessage","phase":"final_answer","id":"z","text":"Final reply"}}""")
                Log.i("LateCheck1253","streaming="+vm.uiState.value.isRunning)
                send("turn/completed", """{"turn":{"id":"t","status":"completed"}}""")
                store.flush()
                delay(500)
                snapshot("idle")
                val end=vm.uiState.value.messages.single().completedAt
                delay(3000)
                repeat(2) {
                    send("item/completed", """{"turnId":"t","item":{"type":"commandExecution","id":"a","status":"completed","command":"echo A","aggregatedOutput":"late result"}}""")
                    snapshot("late-$it")
                    check(vm.uiState.value.messages.single().completedAt==end)
                }
                store.flush()
                check(ClaudeMessageStore(file,defaultCodexJson).list("s").single().text=="Final reply")
                vm.openSession("other")
                delay(500)
                vm.openSession("s")
                delay(800)
                snapshot("reopened")
                Log.i("LateCheck1253","PASS")
            } catch(e:Throwable) { Log.e("LateCheck1253","FAIL",e) }
        }
    }
    private class FakeBackend(val store: ClaudeMessageStore) : OpenCodeBackend {
        override val id: String = "fake"
        override val displayName: String = "Fake"
        override val kind: BackendKind = BackendKind.REMOTE
        val events = MutableSharedFlow<OpenCodeEvent>(extraBufferCapacity = 20)

        override suspend fun health(): OpenCodeHealth = OpenCodeHealth(true, "test")

        override suspend fun listSessions(directory: String?): List<OpenCodeSession> = emptyList()

        override suspend fun session(sessionId: String): OpenCodeSession =
            OpenCodeSession(
                id = sessionId,
                directory = null,
                title = "",
                time = OpenCodeTime(created = 1),
            )

        override suspend fun createSession(
            title: String?,
            directory: String?,
        ): OpenCodeSession =
            OpenCodeSession(
                id = "session-1",
                directory = directory,
                title = title.orEmpty(),
                time = OpenCodeTime(created = 1),
            )

        override suspend fun listMessages(sessionId: String): List<OpenCodeMessage> = store.list(sessionId)

        override suspend fun listProviders(): ProviderCatalog = ProviderCatalog()

        override suspend fun listAgents(): List<OpenCodeAgent> = emptyList()

        override suspend fun sendMessage(
            sessionId: String,
            request: PromptRequest,
        ) = Unit

        override suspend fun abortSession(sessionId: String): Boolean = true

        override suspend fun respondToPermission(
            sessionId: String,
            permissionId: String,
            response: PermissionResponse,
            remember: Boolean,
        ): Boolean = true

        override suspend fun answerQuestion(
            requestId: String,
            answers: List<List<String>>,
            directory: String?,
        ): Boolean = true

        override suspend fun rejectQuestion(
            requestId: String,
            directory: String?,
        ): Boolean = true

        override suspend fun pendingQuestions(directory: String?): List<QuestionRequest> = emptyList()

        override fun events(): Flow<OpenCodeEvent> = events

    }
}
