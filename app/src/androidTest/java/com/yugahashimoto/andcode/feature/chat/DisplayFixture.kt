package com.yugahashimoto.andcode.feature.chat
import android.app.*
import android.os.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class DisplayFixture {
 @Test fun preview() {
    val args = InstrumentationRegistry.getArguments()
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val target = args.getString("display")!!.toInt()
    check(target > 0)
    val variant = args.getString("variant")
    val latch = CountDownLatch(1)
    var activity: ComponentActivity? = null
    val cb = ActivityLifecycleCallback { a, stage ->
       if (a is ComponentActivity && stage == Stage.RESUMED && activity == null) {
          check(a.windowManager.defaultDisplay.displayId == target)
          activity = a
          val text = when(variant) {
             "code" -> "```\nexample\n```"
             "long" -> "Selection here ".repeat(610)
             "image" -> "![Diagram](diagram.png)"
             "link" -> "[Example](https://example.org/)"
             else -> "Selection here"
          }
          val reply = ChatMessage(isUser = variant == "user", parts=listOf(ChatPart.Text("part",text)))
          a.setContent {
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
          latch.countDown()
       }
    }
    val lifecycle = ActivityLifecycleMonitorRegistry.getInstance()
    lifecycle.addLifecycleCallback(cb)
    instrumentation.sendStatus(2, Bundle().apply {putString("fixture","ready")})
    check(latch.await(40,TimeUnit.SECONDS))
    instrumentation.sendStatus(2, Bundle().apply {putString("fixture","launched on $target")})
    val file=instrumentation.targetContext.filesDir.resolve("finishTest")
    repeat(240) { if(!file.exists()) SystemClock.sleep(500) }
    file.delete()
    instrumentation.runOnMainSync { activity?.finish() }
    lifecycle.removeLifecycleCallback(cb)
 }
}
