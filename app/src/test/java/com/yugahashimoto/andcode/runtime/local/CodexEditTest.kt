package com.yugahashimoto.andcode.runtime.local

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodexEditTest {
    private fun user(text: String) = """{"type":"userMessage","content":[{"type":"text","text":"$text"}]}"""
    private fun turn(id: String, vararg items: String) = """{"id":"$id","items":[${items.joinToString()}]}"""
    private fun page(vararg turns: String, next: String = "null") =
        Json.parseToJsonElement("""{"data":[${turns.joinToString()}],"nextCursor":$next}""").jsonObject

    @Test
    fun firstPromptUsesEmptySession() = runBlocking {
        val result = codexEditPoint("source", 1, "A") { page(turn("b", user("B")), turn("a", user("A"))) }
        assertEquals(CodexEditPoint("a", null), result)
    }

    @Test
    fun duplicateTextAcrossPagesKeepsOnlyEarlierTurn() = runBlocking {
        val result = codexEditPoint("source", 1, "same") {
            if (it["cursor"] == null) {
                page(turn("c", user("same")), turn("b", user("same")), next = "\"older\"")
            } else {
                assertEquals("older", it.getValue("cursor").jsonPrimitive.content)
                page(turn("a", user("A")))
            }
        }
        assertEquals(CodexEditPoint("b", "a"), result)
    }

    @Test
    fun steerKeepsEarlierTextOnly() = runBlocking {
        val result = codexEditPoint("source", 0, "replace") {
            page(
                turn("b", user("before"), """{"type":"agentMessage","text":"reply"}""", user("replace"),
                    """{"type":"agentMessage","text":"after"}"""),
                turn("a", user("A")),
            )
        }
        assertEquals("a", result.previousTurn)
        assertEquals(listOf("user", "assistant"), result.responseItems().map { it.jsonObject.getValue("role").jsonPrimitive.content })
        assertTrue("after" !in result.responseItems().toString())
        assertTrue("replace" !in result.responseItems().toString())
    }

    @Test
    fun changedTranscriptRefusesToSend() = runBlocking {
        val result = runCatching { codexEditPoint("source", 0, "old") { page(turn("a", user("new"))) } }
        assertTrue(result.isFailure)
    }

    @Test
    fun interruptedPreviousTurnIsNeverUsedAsLastTurnId() = runBlocking {
        val point = codexEditPoint("source", 0, "B") { page(turn("b", user("B")), turn("a", user("A"))) }
        val params = point.forkParams("source", "/workspace")
        assertEquals("b", params.getValue("beforeTurnId").jsonPrimitive.content)
        assertTrue("lastTurnId" !in params)
    }

    @Test
    fun nativeReplyForkExcludesNextTurnEvenAcrossPages() = runBlocking {
        val point = codexEditPoint("source", 1, "B", CodexCut.AFTER_REPLY) {
            if ("cursor" !in it) page(turn("c", user("C")), next = "\"older\"") else page(turn("b", user("B")))
        }
        assertEquals(CodexEditPoint("c", "b"), point)
    }

    @Test
    fun latestReplyForkHasNoTruncation() = runBlocking {
        val point = codexEditPoint("source", 0, "A", CodexCut.AFTER_REPLY) { page(turn("a", user("A"))) }
        assertTrue("beforeTurnId" !in point.forkParams("source", "/workspace"))
        assertEquals("a", point.previousTurn)
    }

    @Test
    fun userForkIncludesFullPromptWithoutItsReply() = runBlocking {
        val prompt = "x".repeat(9000)
        val point = codexEditPoint("source", 0, prompt, CodexCut.AFTER_USER) {
            page(turn("b", user(prompt), """{"type":"agentMessage","text":"excluded"}"""), turn("a", user("A")))
        }
        assertEquals("b", point.beforeTurn)
        assertEquals("a", point.previousTurn)
        assertTrue(prompt in point.responseItems().toString())
        assertTrue("excluded" !in point.responseItems().toString())
    }

    @Test
    fun unknownOrActiveThreadsMustNotBeSettled() {
        assertTrue(codexIdleStatus("idle"))
        assertTrue(codexIdleStatus("notLoaded"))
        assertTrue(!codexIdleStatus("active"))
        assertTrue(!codexIdleStatus(null))
    }

    private fun identified(id: String, text: String) =
        """{"type":"userMessage","id":"$id","content":[{"type":"text","text":"$text"}]}"""

    @Test
    fun interruptedSteerRequiresFullTurnAndStableIdEvenWithLaterDuplicates() = runBlocking {
        val initial = identified("initial", "first")
        val reply = """{"type":"agentMessage","text":"prior reply"}"""
        val steer = identified("steer", "same")
        val point = codexEditPoint("source", 0, "same", messageId = "steer") { params ->
            val full = params.getValue("itemsView").jsonPrimitive.content == "full"
            val interrupted = if (full) turn("b", initial, reply, steer) else turn("b", initial)
            page(turn("c", identified("later", "same")), interrupted, turn("a", user("A")))
        }
        assertEquals("b", point.beforeTurn)
        assertEquals("a", point.previousTurn)
        assertEquals(2, point.partial.size)
        assertTrue("prior reply" in point.responseItems().toString())
        assertTrue("same" !in point.responseItems().toString())
    }

    @Test
    fun forkBeforeSteerDoesNotLeakLaterInputOrReply() = runBlocking {
        val point = codexEditPoint("source", 1, "A", CodexCut.AFTER_REPLY, messageId = "first") { params ->
            assertEquals("full", params.getValue("itemsView").jsonPrimitive.content)
            page(turn("a", identified("first", "A"), """{"type":"agentMessage","text":"earlier"}""",
                identified("second", "B"), """{"type":"agentMessage","text":"later"}"""))
        }
        assertEquals("a", point.beforeTurn)
        assertEquals(2, point.partial.size)
        assertTrue("earlier" in point.responseItems().toString())
        assertTrue("later" !in point.responseItems().toString())
    }

    @Test
    fun missingStableIdDoesNotMatchDifferentMessageWithSameText() = runBlocking {
        val result = runCatching {
            codexEditPoint("source", 0, "same", messageId = "missing") {
                page(turn("a", identified("other", "same")))
            }
        }
        assertTrue(result.isFailure)
    }

    @Test
    fun regeneratedLegacyIdStillRequiresMatchingText() = runBlocking {
        val point = codexEditPoint("source", 0, "hello", messageId = "live") {
            page(turn("a", identified("item-1", "hello")))
        }
        assertEquals("a", point.beforeTurn)
    }
}
