package com.yugahashimoto.andcode.runtime.local

import android.content.SharedPreferences
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class SummaryOptions(
    val enabled: Boolean = false,
    val titles: Boolean = true,
    val descriptions: Boolean = true,
    val interval: Int = 5,
    val model: String = "",
    val language: String = "",
) {
    val active get() = enabled && (titles || descriptions)
}

internal data class SummaryRow(
    val title: String = "",
    val summary: String = "",
    val preview: String = "",
    val locked: Boolean = false,
    val busy: Boolean = false,
    val failed: Boolean = false,
)

internal class CodexSummaryStore(
    private val prefs: SharedPreferences,
    private val runtime: CodexRuntime,
    private val scope: CoroutineScope,
) {
    val options = MutableStateFlow(
        SummaryOptions(
            prefs.getBoolean("enabled", false), prefs.getBoolean("titles", true),
            prefs.getBoolean("descriptions", true), prefs.getInt("interval", 5),
            prefs.getString("model", "").orEmpty(), prefs.getString("language", "").orEmpty(),
        ),
    )
    val rows = MutableStateFlow<Map<String, SummaryRow>>(emptyMap())
    private val queue = Mutex()
    private val jobs = mutableMapOf<String, Job>()

    @Synchronized
    fun configure(next: SummaryOptions) {
        options.value = next
        prefs.edit().putBoolean("enabled", next.enabled).putBoolean("titles", next.titles)
            .putBoolean("descriptions", next.descriptions).putInt("interval", next.interval)
            .putString("model", next.model).putString("language", next.language).apply()
        if (!next.active) jobs.values.toList().forEach { it.cancel() }
    }

    suspend fun models() = withContext(Dispatchers.IO) {
        CodexModels.catalog(runtime.modelList(), connected = true).all.single().models.keys.toList()
    }

    private fun initial(id: String) = SummaryRow(
        prefs.getString("t:$id", "").orEmpty(), prefs.getString("s:$id", "").orEmpty(),
        locked = prefs.getBoolean("l:$id", false),
    )

    private fun update(id: String, change: (SummaryRow) -> SummaryRow) {
        rows.update { it + (id to change(it[id] ?: initial(id))) }
    }

    fun preview(id: String) {
        val preview = chatPreview(runtime.storedMessages(id))
        update(id) { it.copy(preview = preview) }
    }

    fun lock(id: String) {
        prefs.edit().putBoolean("l:$id", true).apply()
        update(id) { it.copy(locked = true) }
    }

    @Synchronized
    fun forget(id: String) {
        jobs.remove(id)?.cancel()
        val edit = prefs.edit()
        for (key in listOf("t:", "s:", "l:", "n:", "turn:")) edit.remove(key + id)
        edit.apply()
        rows.update { it - id }
    }

    @Synchronized
    fun completed(id: String, turn: String) {
        preview(id)
        if (!options.value.active || prefs.getString("turn:$id", null) == turn) return
        val count = prefs.getInt("n:$id", 0) + 1
        prefs.edit().putInt("n:$id", count).putString("turn:$id", turn).apply()
        if (summaryDue(count, options.value.interval)) request(id)
    }

    @Synchronized
    fun request(id: String) {
        if (!options.value.active || id in jobs || runtime.activeTurnId(id) != null) return
        update(id) { it.copy(busy = true, failed = false) }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            queue.withLock {
                val choice = options.value
                if (!choice.active || runtime.activeTurnId(id) != null) return@withLock
                try {
                    val messages = runtime.listMessages(id)
                    preview(id)
                    val input = summaryInput(messages)
                    if (input.isBlank() || runtime.activeTurnId(id) != null) return@withLock
                    val result = runtime.summarize(input, choice.model, choice.language.ifBlank { "the user's language" })
                    ensureActive()
                    save(id, result, choice)
                } catch (error: Exception) {
                    ensureActive()
                    update(id) { it.copy(failed = true) }
                }
            }
        }
        jobs[id] = job
        job.invokeOnCompletion {
            synchronized(this) {
                if (jobs[id] === job) {
                    jobs.remove(id)
                    update(id) { it.copy(busy = false) }
                }
            }
        }
        job.start()
    }

    @Synchronized
    private fun save(id: String, result: ChatDigest, choice: SummaryOptions) {
        if (!options.value.active || jobs[id]?.isActive != true) return
        val editor = prefs.edit()
        val title = choice.titles && !prefs.getBoolean("l:$id", false)
        if (title) editor.putString("t:$id", result.title)
        if (choice.descriptions) editor.putString("s:$id", result.summary)
        editor.apply()
        update(id) {
            it.copy(
                title = if (title) result.title else it.title,
                summary = if (choice.descriptions) result.summary else it.summary,
            )
        }
    }
}
