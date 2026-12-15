package com.yugahashimoto.andcode.ui

import com.yugahashimoto.andcode.ui.components.SessionStatus
import java.time.LocalDate
import java.time.ZoneId

data class DrawerActivitySignals(
    val approvals: Set<String> = emptySet(),
    val questions: Set<String> = emptySet(),
    val failures: Set<String> = emptySet(),
    val startedAt: Map<String, Long> = emptyMap(),
)

internal data class ActivityOptions(
    val enabled: Boolean = false,
    val priority: Boolean = true,
    val pinned: Boolean = true,
    val recent: Boolean = true,
    val clearedThrough: Long = 0L,
)

internal enum class ActivitySection { PRIORITY, PINNED, TODAY, YESTERDAY, EARLIER }

internal data class ActivityGroups(
    val sections: Map<ActivitySection, List<DrawerRecentSession>>,
    val remaining: Int,
)

internal fun DrawerRecentSession.withActivity(signals: DrawerActivitySignals): DrawerRecentSession {
    val state =
        when (id) {
            in signals.approvals -> SessionStatus.PERMISSION
            in signals.questions -> SessionStatus.WAITING
            in signals.failures -> SessionStatus.ERROR
            else -> status
        }
    return if (state == status) this else copy(status = state)
}

private val priorityOrder =
    listOf(
        SessionStatus.PERMISSION,
        SessionStatus.WAITING,
        SessionStatus.ERROR,
        SessionStatus.RUNNING,
        SessionStatus.COMPLETED_UNREAD,
    )

// Only ordinary history is paged. A pinned or active chat can be older than the entire first page.
internal fun activityGroups(
    sessions: List<DrawerRecentSession>,
    options: ActivityOptions,
    limit: Int,
    today: LocalDate,
    zone: ZoneId,
): ActivityGroups {
    val midnight = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val yesterday = today.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val groups = mutableMapOf<ActivitySection, MutableList<DrawerRecentSession>>()
    var history = 0
    for (row in sessions.sortedByDescending { it.updatedAt }) {
        val section =
            when {
                options.priority && row.status in priorityOrder -> ActivitySection.PRIORITY
                options.pinned && row.isPinned -> ActivitySection.PINNED
                !options.recent -> continue
                row.status == SessionStatus.IDLE && row.updatedAt <= options.clearedThrough && options.clearedThrough > 0 -> continue
                ++history > limit -> continue
                row.updatedAt >= midnight -> ActivitySection.TODAY
                row.updatedAt >= yesterday -> ActivitySection.YESTERDAY
                else -> ActivitySection.EARLIER
            }
        groups.getOrPut(section) { mutableListOf() }.add(row)
    }
    groups[ActivitySection.PRIORITY]?.sortBy { priorityOrder.indexOf(it.status) }
    return ActivityGroups(groups.toSortedMap(), (history - limit).coerceAtLeast(0))
}
