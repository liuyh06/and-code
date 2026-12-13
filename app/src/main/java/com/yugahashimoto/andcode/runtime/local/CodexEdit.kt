package com.yugahashimoto.andcode.runtime.local

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull

internal enum class CodexCut { BEFORE_USER, AFTER_USER, AFTER_REPLY }

internal data class CodexEditPoint(
    val beforeTurn: String?,
    val previousTurn: String?,
    val partial: List<JsonObject> = emptyList(),
)

private fun JsonObject.field(name: String) = (get(name) as? JsonPrimitive)?.contentOrNull

// Paginated Codex threads retain the original item id. Legacy rollouts can
// regenerate "item-N" ids on replay, so only those need a positional fallback.
internal suspend fun codexEditPoint(
    sessionId: String,
    newerUsers: Int,
    original: String,
    cut: CodexCut = CodexCut.BEFORE_USER,
    anchorTurn: String? = null,
    anchorIndex: Int = 0,
    messageId: String? = null,
    fetch: suspend (JsonObject) -> JsonObject,
): CodexEditPoint {
    var remaining = newerUsers
    var cursor: String? = null
    val seen = mutableSetOf<String>()
    var newerTurn: String? = null
    var boundary: CodexEditPoint? = null
    do {
        val page = fetch(
            buildJsonObject {
                put("threadId", JsonPrimitive(sessionId))
                put("sortDirection", JsonPrimitive("desc"))
                // Summary omits steers and intermediate replies. Limit each full page
                // because a turn can also contain large tool results and images.
                put("limit", JsonPrimitive(3))
                put("itemsView", JsonPrimitive("full"))
                cursor?.let { put("cursor", JsonPrimitive(it)) }
            },
        )
        for (raw in page.getValue("data") as JsonArray) {
            val turn = raw as JsonObject
            val id = requireNotNull(turn.field("id"))
            boundary?.let { return it.copy(previousTurn = id) }
            val items = (turn.getValue("items") as JsonArray).map { it as JsonObject }
            if (anchorTurn != null && id != anchorTurn) {
                newerTurn = id
                continue
            }
            if (anchorTurn != null) {
                remaining = items.count { it.field("type") == "userMessage" } - anchorIndex - 1
                check(remaining >= 0) { "Original Codex prompt no longer exists" }
            }
            var end = items.size
            for (index in items.indices.reversed()) {
                val item = items[index]
                if (item.field("type") != "userMessage") continue
                val itemId = item.field("id")
                val usePosition = anchorTurn != null || messageId == null ||
                    itemId?.startsWith("item-") == true || messageId.startsWith("item-")
                val selected = if (usePosition) remaining == 0 else itemId == messageId
                remaining--
                if (!selected) {
                    end = index
                    continue
                }
                val text = (item.getValue("content") as JsonArray).joinToString("") {
                    (it as JsonObject).field("text").orEmpty()
                }
                check(text.trim() == original.trim() || text.startsWith(original + "\n")) {
                    "Codex history changed. Reopen the chat and try again."
                }
                if (cut == CodexCut.AFTER_REPLY && end == items.size) {
                    return CodexEditPoint(newerTurn, id)
                }
                val count = when (cut) {
                    CodexCut.BEFORE_USER -> index
                    CodexCut.AFTER_USER -> index + 1
                    CodexCut.AFTER_REPLY -> end
                }
                val partial = items.take(count).filter { it.field("type") in setOf("userMessage", "agentMessage") }
                boundary = CodexEditPoint(id, null, partial)
                break
            }
            newerTurn = id
        }
        cursor = page.field("nextCursor")?.takeIf { it.isNotBlank() }
        check(cursor == null || seen.add(cursor)) { "Repeated Codex history cursor" }
    } while (cursor != null)
    return checkNotNull(boundary) { "Message not found in Codex history" }
}

internal fun CodexEditPoint.forkParams(source: String, directory: String) = buildJsonObject {
    put("threadId", JsonPrimitive(source))
    // Address the excluded turn directly. An earlier interrupted rollout can lack
    // task_complete and Codex then rejects lastTurnId even though it is idle.
    beforeTurn?.let { put("beforeTurnId", JsonPrimitive(it)) }
    put("excludeTurns", JsonPrimitive(true))
    put("cwd", JsonPrimitive(directory))
}

// A user bubble or steer can cut through a turn. Only the partial turn needs
// individual role-preserving items. Never put transcript text into the composer.
internal fun CodexEditPoint.responseItems() = JsonArray(partial.map { item ->
    val user = item.field("type") == "userMessage"
    val content = if (user) {
        (item.getValue("content") as JsonArray).mapNotNull { raw ->
            val input = raw as JsonObject
            when (input.field("type")) {
                "text" -> buildJsonObject {
                    put("type", JsonPrimitive("input_text"))
                    put("text", input.getValue("text"))
                }
                "image" -> buildJsonObject {
                    put("type", JsonPrimitive("input_image"))
                    put("image_url", input.getValue("url"))
                }
                else -> null
            }
        }
    } else {
        listOf(buildJsonObject {
            put("type", JsonPrimitive("output_text"))
            put("text", item.getValue("text"))
        })
    }
    check(content.isNotEmpty()) { "Unsupported Codex message content" }
    buildJsonObject {
        put("type", JsonPrimitive("message"))
        put("role", JsonPrimitive(if (user) "user" else "assistant"))
        put("content", JsonArray(content))
    }
})

internal fun codexIdleStatus(status: String?) = status == "idle" || status == "notLoaded" || status == "systemError"
