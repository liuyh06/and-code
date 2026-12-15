package com.yugahashimoto.andcode.feature.chat

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.yugahashimoto.andcode.runtime.local.CodexItemParser
import com.yugahashimoto.andcode.ui.theme.AndCodeTheme
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class AsyncCheckActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val parser = CodexItemParser()
        val body = Json.parseToJsonElement("""{"turnId":"t","item":{"type":"agentMessage","id":"q","delivery":"async","text":"Format?\n- Table\n- List","questions":[{"title":"Format?","options":["Table","List"]}]}}""").jsonObject
        parser.handleNotification("s", "item/started", body)
        val message = parser.handleNotification("s","item/completed",body).messages.single()
        val parts = message.parts.mapNotNull { it.toChatPart(message.info.id) }
        val state = ChatUiState(sessionId="s",isConnected=true,isRunning=true,
            messages=listOf(ChatMessage(isUser=false,parts=parts + ChatPart.Text("next","Still working"))))
        fun send(text: String) {
            android.util.Log.i("AsyncCardCheck", "submitted=" + (text == "> Format?\nTable"))
        }
        setContent {
            AndCodeTheme {
                ChatHomeScreen(
                    state=state,providers=emptyList(), agents=emptyList(),selectedProviderId=null,
                    selectedModelId=null,selectedAgentId=null,runtimeTargets=emptyList(),selectedRuntimeId=null,
                    onSelectRuntime={},onSelectModel={_,_->},onSelectAgent={},onSelectQuestionAnswer={_,_,_->},
                    onSubmitQuestion={error("Blocking question")},onSendMessage={send(it)},
                    onSendAsyncReply={id,text -> check(id=="s");send(text);true},
                    onSendWithBehavior={text,_->send(text)},onPermission={_,_,_->},onAbort={error("Interrupted")},
                    onMic={},onNewChat={},onOpenLocalSetup={},onOpenRemoteSetup={},onOpenDrawer={},
                )
            }
        }
    }
}
