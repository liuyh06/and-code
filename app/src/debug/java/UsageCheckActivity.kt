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
import kotlinx.serialization.json.jsonObject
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
                    val loaded = CodexLoadedThreads()
                    val result = defaultCodexJson.parseToJsonElement("""{"model":"fixture-default"}""").jsonObject
                    loaded.markLoaded("one", result)
                    val effective = requireNotNull(loaded.acceptedModel("one", null))
                    source.usage.model("one", "a", effective)
                    check(loaded.acceptedModel("one", "fixture-new") == "fixture-new")
                    check(loaded.acceptedModel("one", null) == "fixture-new")
                    val resumed = CodexLoadedThreads()
                    resumed.markLoaded("one", result)
                    check(resumed.acceptedModel("one", null) == "fixture-default")
                    check(resumed.acceptedModel("missing", null) == null)
                    resumed.markLoaded("legacy", defaultCodexJson.parseToJsonElement("{}").jsonObject)
                    check(!resumed.needsResume("legacy") && resumed.acceptedModel("legacy", null) == null)
                    check(resumed.acceptedModel("legacy", "chosen") == "chosen")
                    check(resumed.acceptedModel("legacy", null) == "chosen")
                    val release = CompletableDeferred<Unit>()
                    val first = async(start = CoroutineStart.UNDISPATCHED) {
                        resumed.withTurnLock("legacy") {
                            release.await()
                            resumed.acceptedModel("legacy", "first")
                        }
                    }
                    val next = async(start = CoroutineStart.UNDISPATCHED) {
                        resumed.withTurnLock("legacy") { resumed.acceptedModel("legacy", "next") }
                    }
                    check(!next.isCompleted)
                    resumed.withTurnLock("other") { check(!next.isCompleted) }
                    release.complete(Unit)
                    check(first.await() == "first" && next.await() == "next")
                    check(resumed.acceptedModel("legacy", null) == "next")
                    Log.i("UsageFixture","Ordered overrides and independent thread passed")
                    count(51200)
                    count(51200)
                    finish()
                    count(52400)
                }
                val target=CodexTarget(runtime())
                val refs=listOf("one","missing").map { RuntimeSessionRef(target.id,LocalAgent.CODEX,OpenCodeSession(id=it,title="Offline $it")) }
                val repo=UsageRepository(targets={ listOf(target) })
                val rows=repo.collect(refs).last().chats
                val report=UsageReport.build(rows,UsageRange.ALL,System.currentTimeMillis())
                check(report.totals.tokens==2400L && report.totals.cost==null && report.untrackedChats==1)
                check(report.totals.turns==1 && report.topChats.single().totals.tokens==2400L)
                check(report.agents.single().totals.tokens==2400L && report.models.single().key.endsWith("fixture-default"))
                Log.i("UsageFixture","PASS reopened="+old.isNotEmpty()+" model="+report.models.single().key+" totals="+report.totals)
                val bad = File(directory, "codex-usage/broken.json")
                bad.writeText("invalid")
                val broken = refs.first().copy(session=OpenCodeSession(id="broken"))
                check(repo.collect(listOf(broken)).last().chats.single().unreadable)
                Log.i("UsageFixture", "Broken ledger flagged")
                val vm=UsageViewModel(repo,{refs})
                setContent { AndCodeTheme {
                    val state by vm.state.collectAsState()
                    UsageScreen(state, vm::setRange, vm::reload, {}, {})
                } }
            } catch(e:Throwable) { Log.e("UsageFixture","FAIL",e) }
        }
    }
}
