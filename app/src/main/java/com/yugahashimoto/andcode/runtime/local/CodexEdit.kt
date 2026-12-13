package com.yugahashimoto.andcode.runtime.local

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull

internal data class CodexEditPoint(val previousTurn: String?, val context: String)

private fun JsonObject.field(name: String) = (get(name) as? JsonPrimitive)?.contentOrNull

// A live item id can change to "item-N" on replay. Count user items from the newest
// end (the UI can have a bounded history), then verify the text before making a fork.
internal suspend fun codexEditPoint(
    sessionId: String,
    newerUsers: Int,
    original: String,
    fetch: suspend (JsonObject) -> JsonObject,
): CodexEditPoint {
    var remaining = newerUsers
    var cursor: String? = null
    val seen = mutableSetOf<String>()
    var prefix: String? = null
    do {
        val page = fetch(
            buildJsonObject {
                put("threadId", JsonPrimitive(sessionId))
                put("sortDirection", JsonPrimitive("desc"))
                put("limit", JsonPrimitive(20))
                put("itemsView", JsonPrimitive("summary"))
                cursor?.let { put("cursor", JsonPrimitive(it)) }
            },
        )
        for (raw in page.getValue("data") as JsonArray) {
            val turn = raw as JsonObject
            if (prefix != null) return CodexEditPoint(requireNotNull(turn.field("id")), prefix)
            val items = (turn.getValue("items") as JsonArray).map { it as JsonObject }
            for (index in items.indices.reversed()) {
                val item = items[index]
                if (item.field("type") != "userMessage" || remaining-- > 0) continue
                val text = item.userText()
                check(text.trim() == original.trim() || text.startsWith(original + "\n")) {
                    "Codex history changed. Reopen the chat and try again."
                }
                // A steer shares its parent's turn. Fork before that turn, carrying only
                // the visible text before the steer, never later tool results or replies.
                val earlier = items.take(index)
                val lines = earlier.mapNotNull {
                    when (it.field("type")) {
                        "userMessage" -> "User: " + it.userText()
                        "agentMessage" -> "Assistant: " + it.field("text").orEmpty()
                        else -> null
                    }
                }
                prefix = if (lines.isEmpty()) "" else lines.joinToString("\n\n", "<prior_context>\n", "\n</prior_context>\n\n")
                break
            }
        }
        cursor = page.field("nextCursor")?.takeIf { it.isNotBlank() }
        check(cursor == null || seen.add(cursor)) { "Repeated Codex history cursor" }
    } while (cursor != null)
    return CodexEditPoint(null, checkNotNull(prefix) { "Message not found in Codex history" })
}

private fun JsonObject.userText(): String =
    (getValue("content") as JsonArray).joinToString("") { (it as JsonObject).field("text").orEmpty() }
