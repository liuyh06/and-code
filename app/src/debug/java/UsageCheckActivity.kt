package com.yugahashimoto.andcode.feature.chat

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import com.yugahashimoto.andcode.core.api.OpenCodeSession
import com.yugahashimoto.andcode.data.repository.*
import com.yugahashimoto.andcode.feature.usage.*
import com.yugahashimoto.andcode.runtime.LocalAgent
import com.yugahashimoto.andcode.runtime.local.*
import com.yugahashimoto.andcode.ui.theme.AndCodeTheme
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File

class UsageCheckActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val directory = File(filesDir, "fixture")
        fun runtime() = CodexRuntime(directory, { null })
        val source = runtime()
        fun event(method: String, body: String) = source.handleNotification(method, defaultCodexJson.parseToJsonElement(body))
        fun start() = event("turn/started", """{"threadId":"one","turn":{"id":"a"}}""")
        fun count(total: Long) = event("thread/tokenUsage/updated", """{"threadId":"one","turnId":"a","tokenUsage":{
        "total":{"totalTokens":$total},"last":{"totalTokens":1200,"inputTokens":1000,"cachedInputTokens":600,"outputTokens":200,"reasoningOutputTokens":50}}}""")
        fun finish() = event("turn/completed", """{"threadId":"one","turn":{"id":"a","status":"completed"}}""")
        lifecycleScope.launch {
            try {
                val old=source.usage.read("one")
                if(old.isEmpty()){
                    count(50000)
                    start()
                    source.usage.model("one","a","fixture-model")
                    count(51200)
                    count(51200)
                    finish()
                    count(52400)
                }
                val target=CodexTarget(source)
                val refs=listOf("one","missing").map { RuntimeSessionRef(target.id,LocalAgent.CODEX,OpenCodeSession(id=it,title="Offline $it")) }
                val repo=UsageRepository(targets={ listOf(target) })
                val rows=repo.collect(refs).last().chats
                val report=UsageReport.build(rows,UsageRange.ALL,System.currentTimeMillis())
                check(report.totals.tokens==2400L && report.totals.cost==null && report.untrackedChats==1)
                check(report.totals.turns==1 && report.topChats.single().totals.tokens==2400L)
                check(report.agents.single().totals.tokens==2400L && report.models.single().key.endsWith("fixture-model"))
                Log.i("UsageFixture","PASS reopened="+old.isNotEmpty()+" totals="+report.totals)
                val vm=ChatViewModel(target)
                fun open(id:String) = vm.openSession(id)
                suspend fun verify(id:String,expected:Long?) {
                    open(id)
                    withTimeout(5000){vm.uiState.first { it.sessionId==id && it.sessionUsage?.totalTokens==expected }}
                    check(vm.uiState.value.contextTokensUsed==0L)
                    Log.i("UsageFixture","session="+id+" usage="+vm.uiState.value.sessionUsage)
                }
                setContent { AndCodeTheme {
                    val state by vm.uiState.collectAsState()
                    SessionToolsPanel(SessionToolsUiState(usage=state.sessionUsage),SessionToolsActions(),{})
                } }
                verify("one",2400L)
                open("missing")
                verify("one",2400L)
                Log.i("UsageFixture","Immediate return restored")
                verify("missing",null)
                verify("one",2400L)
                start()
                count(52400)
                finish()
                count(53600)
                withTimeout(5000){vm.uiState.first { it.sessionUsage?.totalTokens==3600L }}
                val updated=repo.collect(refs).last().chats
                check(UsageReport.build(updated,UsageRange.ALL,System.currentTimeMillis()).totals.tokens==3600L)
                Log.i("UsageFixture","PANEL PASS "+vm.uiState.value.sessionUsage)
            } catch(e:Throwable) { Log.e("UsageFixture","FAIL",e) }
        }
    }
}
