package com.yugahashimoto.andcode.runtime.local

import android.util.Log
import com.yugahashimoto.andcode.core.api.OpenCodeMessage
import com.yugahashimoto.andcode.core.api.OpenCodeTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.concurrent.ConcurrentHashMap

internal const val THREAD_ITEMS_LIST_METHOD = "thread/items/list"

private const val DEFAULT_PAGE_SIZE = 100
private const val DEFAULT_MAX_PAGES = 50
private const val METHOD_NOT_FOUND = -32601L
private const val SEND_WAIT_TIMEOUT_MILLIS = 20_000L
private const val FETCH_TIMEOUT_MILLIS = 60_000L
private const val TAG = "CodexHistory"

/**
 * The `thread/items/list` params for one newest-first page of [threadId]'s item history.
 *
 * Paging from the newest end is what keeps the newest items when [CodexHistoryBackfill] hits its
 * page cap; the fetched pages are reversed back into chronological order before conversion. Full
 * history hydration via `thread/read` with `includeTurns` is deprecated for paginated threads on
 * Codex 0.172+, but remains the only way to read a `legacy` history-mode thread.
 */
internal fun codexThreadItemsListParams(
    threadId: String,
    cursor: String? = null,
    limit: Int = DEFAULT_PAGE_SIZE,
): JsonObject =
    buildJsonObject {
        put("threadId", JsonPrimitive(threadId))
        cursor?.takeIf(String::isNotBlank)?.let { put("cursor", JsonPrimitive(it)) }
        put("limit", JsonPrimitive(limit))
        put("sortDirection", JsonPrimitive("desc"))
    }

/**
 * Converts `thread/items/list` [entries] for [sessionId] into [OpenCodeMessage]s in display order.
 *
 * Uses a dedicated [CodexItemParser] instance so the runtime's live parser (and any in-progress
 * turns it is assembling) is untouched. Live UI events are discarded; only the assembled messages
 * are kept, carrying the historical `startedAtMs`/`completedAtMs` timestamps from each entry or
 * item rather than the parser's wall-clock `now()`.
 *
 * Tool parts still in flight at the end are settled to "error": a history snapshot has no live
 * notification stream left to complete them, so leaving them "running" would spin forever.
 */
internal fun codexHistoryMessages(
    sessionId: String,
    entries: List<JsonObject>,
): List<OpenCodeMessage> {
    if (entries.isEmpty()) return emptyList()
    val parser = CodexItemParser()
    val messagesById = linkedMapOf<String, OpenCodeMessage>()

    // No turn is forgotten along the way: the parser is thrown away with this call, and keeping its
    // turns means items of one turn still merge if another turn's items come between them.
    for (entry in entries) {
        val turnId = entry.string("turnId") ?: continue
        val item = entry["item"] as? JsonObject ?: continue

        val body =
            buildJsonObject {
                put("threadId", JsonPrimitive(sessionId))
                put("turnId", JsonPrimitive(turnId))
                put("item", item)
            }
        val parsed = parser.handleNotification(sessionId, "item/completed", body)
        val startedAtMs = entry.longOrNull("startedAtMs") ?: item.longOrNull("startedAtMs")
        val completedAtMs = entry.longOrNull("completedAtMs") ?: item.longOrNull("completedAtMs")

        for (message in parsed.messages) {
            val previous = messagesById[message.info.id]
            val mergedTime = mergeHistoryTime(previous?.info?.time, message.info.time, startedAtMs, completedAtMs)
            messagesById[message.info.id] = message.copy(info = message.info.copy(time = mergedTime))
        }
    }
    return settleRunningTools(messagesById.values.toList())
}

/**
 * Rewrites tool parts left "running"/"pending" by the snapshot to "error", the same settled state
 * [ClaudeMessageStore.settleRunningTools] records when a process disappears. No error text is added:
 * this is a historical status, not a failure worth showing a new string for.
 */
private fun settleRunningTools(messages: List<OpenCodeMessage>): List<OpenCodeMessage> =
    messages.map { message ->
        message.copy(
            parts =
                message.parts.map { part ->
                    val status = part.state?.get("status")?.jsonPrimitive?.contentOrNull
                    if (part.type == "tool" && status in setOf("running", "pending")) {
                        part.copy(state = part.state.orEmpty() + ("status" to JsonPrimitive("error")))
                    } else {
                        part
                    }
                },
        )
    }

private fun mergeHistoryTime(
    previous: OpenCodeTime?,
    fallback: OpenCodeTime,
    startedAtMs: Long?,
    completedAtMs: Long?,
): OpenCodeTime {
    if (previous == null) {
        val created = startedAtMs ?: completedAtMs ?: return fallback
        return OpenCodeTime(
            created = created,
            updated = completedAtMs ?: created,
            completed = completedAtMs,
        )
    }
    val created = if (startedAtMs != null && startedAtMs < previous.created) startedAtMs else previous.created
    val updated = listOfNotNull(previous.updated, startedAtMs, completedAtMs).maxOrNull() ?: created
    val completed = listOfNotNull(previous.completed, completedAtMs).maxOrNull()
    return previous.copy(
        created = created,
        updated = updated,
        completed = completed,
    )
}

/**
 * Fill gaps even when an interrupted turn is followed by newer cached messages.
 * Stable ids align the two transcripts, retaining injected branch items that only
 * exist in AndCode and any older prefix outside the server's bounded page window.
 */
internal fun recoverCodexMessages(
    cached: List<OpenCodeMessage>,
    replay: List<OpenCodeMessage>,
): List<OpenCodeMessage> {
    if (cached.isEmpty()) return replay
    if (replay.isEmpty()) return cached
    val positions = cached.withIndex().associate { it.value.info.id to it.index }.toMutableMap()
    // Legacy rollouts regenerate user ids. Use the stable following assistant
    // turn as a second anchor so two identical prompts stay distinct.
    for ((i, remote) in replay.withIndex()) {
        if (remote.info.role != "user" || !remote.info.id.startsWith("item-") || remote.info.id in positions) continue
        val next = replay.getOrNull(i + 1) ?: continue
        if (next.info.role != "assistant") continue
        val index = (positions[next.info.id] ?: continue) - 1
        val local = cached.getOrNull(index) ?: continue
        if (local.info.role == "user" && local.text == remote.text && !local.info.id.startsWith("partial-origin:")) {
            positions[remote.info.id] = index
        }
    }
    val common = replay.mapNotNull { positions[it.info.id] }
    val matched = common.toSet()
    val output = mutableListOf<OpenCodeMessage>()
    var cursor = 0
    fun keepLocal(until: Int) {
        while (cursor < until) {
            if (cursor !in matched) output.add(cached[cursor])
            cursor++
        }
    }
    keepLocal(common.firstOrNull() ?: cached.size)
    for (remote in replay) {
        val index = positions[remote.info.id]
        if (index == null) {
            while (cursor < cached.size && cursor !in matched) {
                val key = cached[cursor].info.id
                if (!key.startsWith("partial-origin:") && !key.startsWith("codex-turn-partial-")) break
                output.add(cached[cursor++])
            }
            output.add(remote)
            continue
        }
        keepLocal(index)
        cursor = maxOf(cursor, index + 1)
        val local = cached[index]
        if (local.info.role == "user") {
            output.add(local)
            continue
        }
        val parts = local.parts.associateBy { it.id }
        if (remote.parts.any { it.id?.startsWith("item-") == true } && local.parts.none { it.id?.startsWith("item-") == true }) {
            output.add(if (local.text.length > remote.text.length) local else remote)
            continue
        }
        val recovered = remote.parts.map { part ->
            val saved = parts[part.id]
            if (saved != null && part.type == "text" && saved.text.orEmpty().startsWith(part.text.orEmpty())) saved else part
        }
        val ids = recovered.mapTo(mutableSetOf()) { it.id }
        val time = local.info.time.copy(completed = local.info.time.completed ?: remote.info.time.completed)
        output.add(local.copy(info = local.info.copy(time = time), parts = recovered + local.parts.filterNot { it.id in ids }))
    }
    keepLocal(cached.size)
    return output
}

/**
 * Reconciles [messageStore] with Codex history on first access after each process start.
 *
 * Threads with a turn in flight in AndCode are skipped because the live notification stream owns
 * them. Threads that Codex confirms have no items are remembered per process so opening an empty
 * thread does not re-query the app-server on every reload; RPC failures are logged and fall back
 * to whatever the store already holds without throwing into the chat screen.
 *
 * Calls are serialised per session so two callers (opening a chat and sending its first prompt)
 * cannot fetch the same history twice: the waiter sees the store the first caller just filled.
 *
 * `legacy` history-mode threads predate `thread/items/list` and answer it with JSON-RPC
 * `-32601`; for those only, the whole thread is read with `thread/read` and converted into the
 * same entry shape. Any other failure is left to the normal retry-on-next-open path.
 */
internal class CodexHistoryBackfill(
    private val messageStore: ClaudeMessageStore,
    private val isTurnInFlight: (String) -> Boolean,
    private val fetchPage: suspend (JsonObject) -> JsonObject,
    private val readThread: suspend (JsonObject) -> JsonObject = { error("thread/read is not configured") },
    private val pageSize: Int = DEFAULT_PAGE_SIZE,
    private val maxPages: Int = DEFAULT_MAX_PAGES,
    private val fetchTimeoutMillis: Long = FETCH_TIMEOUT_MILLIS,
) {
    private val syncedSessions = ConcurrentHashMap.newKeySet<String>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    suspend fun listMessages(sessionId: String): List<OpenCodeMessage> =
        locks.getOrPut(sessionId) { Mutex() }.withLock { listMessagesLocked(sessionId) }

    /**
     * [listMessages] ahead of a send: gives up after [timeoutMillis], because the app-server client
     * has no timeout of its own and an unanswered history read must not hold the prompt back.
     */
    suspend fun awaitBeforeSend(
        sessionId: String,
        timeoutMillis: Long = SEND_WAIT_TIMEOUT_MILLIS,
    ) {
        withTimeoutOrNull(timeoutMillis) { listMessages(sessionId) }
            ?: Log.w(TAG, "Sending without Codex history for $sessionId: the read took too long")
    }

    /** Marks [sessionId] as having no server-side history, e.g. a thread this process just created. */
    fun markEmpty(sessionId: String) {
        syncedSessions += sessionId
    }

    private suspend fun listMessagesLocked(sessionId: String): List<OpenCodeMessage> {
        val stored = messageStore.list(sessionId)
        if (isTurnInFlight(sessionId) || sessionId in syncedSessions) {
            return stored
        }
        val entries =
            try {
                // Bounded while the lock is held: an unanswered read would otherwise block every
                // later read of this transcript.
                val budget = if (stored.isEmpty()) fetchTimeoutMillis else minOf(fetchTimeoutMillis, 15_000L)
                withTimeoutOrNull(budget) { fetchEntries(sessionId) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Log.w(TAG, "Could not backfill Codex history for $sessionId", error)
                return messageStore.list(sessionId)
            }
        if (entries == null) {
            Log.w(TAG, "Gave up reading Codex history for $sessionId")
            return messageStore.list(sessionId)
        }
        // Re-check after suspending: a live turn may have started or populated the store while the
        // RPC was in flight, in which case the live stream owns the transcript.
        val current = messageStore.list(sessionId)
        if (current != stored || isTurnInFlight(sessionId)) {
            return current
        }
        val recovered = recoverCodexMessages(stored, codexHistoryMessages(sessionId, entries))
        if (!isTurnInFlight(sessionId) && messageStore.restoreIfUnchanged(sessionId, stored, recovered)) {
            syncedSessions += sessionId
        }
        return messageStore.list(sessionId)
    }

    fun forget(sessionId: String) {
        syncedSessions -= sessionId
    }

    private suspend fun fetchEntries(sessionId: String): List<JsonObject> =
        try {
            fetchAllEntries(sessionId)
        } catch (error: CodexJsonRpcClient.RpcError) {
            if (error.code != METHOD_NOT_FOUND) throw error
            readLegacyEntries(sessionId)
        }

    private suspend fun fetchAllEntries(sessionId: String): List<JsonObject> {
        val newestFirst = mutableListOf<JsonObject>()
        var cursor: String? = null
        repeat(maxPages) {
            val response = fetchPage(codexThreadItemsListParams(sessionId, cursor = cursor, limit = pageSize))
            (response["data"] as? JsonArray)?.mapNotNullTo(newestFirst) { it as? JsonObject }
            val nextCursor = response.string("nextCursor")?.takeIf(String::isNotBlank)
            if (nextCursor == null || nextCursor == cursor) return newestFirst.chronological()
            cursor = nextCursor
        }
        return newestFirst.chronological()
    }

    /**
     * Reads a `legacy` thread whole: `thread/read` returns its turns chronologically, each with
     * `startedAt`/`completedAt` in Unix seconds and items that carry no timestamps of their own.
     * The item order inside a turn is preserved so a prompt still precedes the reply that shares
     * the turn's timestamps. Only the newest [maxEntries] survive, like the paged path.
     */
    private suspend fun readLegacyEntries(sessionId: String): List<JsonObject> {
        val response =
            readThread(
                buildJsonObject {
                    put("threadId", JsonPrimitive(sessionId))
                    put("includeTurns", JsonPrimitive(true))
                },
            )
        val turns = (response["thread"] as? JsonObject)?.get("turns") as? JsonArray ?: return emptyList()
        val entries = mutableListOf<JsonObject>()
        for (turnElement in turns) {
            val turn = turnElement as? JsonObject ?: continue
            val turnId = turn.string("id") ?: continue
            val items = turn["items"] as? JsonArray ?: continue
            val startedAtMs = turn.longOrNull("startedAt")?.times(1000)
            val completedAtMs = turn.longOrNull("completedAt")?.times(1000)
            for (itemElement in items) {
                val item = itemElement as? JsonObject ?: continue
                entries +=
                    buildJsonObject {
                        put("turnId", JsonPrimitive(turnId))
                        put("item", item)
                        startedAtMs?.let { put("startedAtMs", JsonPrimitive(it)) }
                        completedAtMs?.let { put("completedAtMs", JsonPrimitive(it)) }
                    }
            }
        }
        return entries.takeLast(maxEntries())
    }

    /** Newest-first pages reversed into chronological order, keeping only the newest [maxEntries]. */
    private fun List<JsonObject>.chronological(): List<JsonObject> = take(maxEntries()).asReversed()

    private fun maxEntries(): Int = maxPages * pageSize
}

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.longOrNull(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
