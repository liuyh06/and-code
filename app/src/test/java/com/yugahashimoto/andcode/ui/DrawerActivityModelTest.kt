package com.yugahashimoto.andcode.ui

import com.yugahashimoto.andcode.ui.components.SessionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class DrawerActivityModelTest {
    private val zone = ZoneId.of("America/New_York")
    private val today = LocalDate.of(2026, 3, 9)
    private val midnight = today.atStartOfDay(zone).toInstant().toEpochMilli()

    private fun row(
        id: String,
        time: Long = midnight,
        status: SessionStatus = SessionStatus.IDLE,
    ) = DrawerRecentSession(id, id, "", updatedAt = time, status = status)

    @Test
    fun priorityPrecedesPinsAndPaging() {
        val signals = DrawerActivitySignals(setOf("approval"), setOf("approval", "ask"), setOf("failed"))
        val rows =
            (1..30).map { row("history$it", midnight + it) } +
                listOf(
                    row("new", midnight + 5, SessionStatus.RUNNING),
                    row("old", 10, SessionStatus.RUNNING),
                    row("ask", 2, SessionStatus.RUNNING),
                    row("approval", 1, SessionStatus.RUNNING).copy(isPinned = true),
                    row("failed"),
                    row("done", 3, SessionStatus.COMPLETED_UNREAD),
                    row("pin").copy(isPinned = true),
                )
        val groups = activityGroups(rows.map { it.withActivity(signals) }, ActivityOptions(), 25, today, zone)
        assertEquals(
            listOf("approval", "ask", "failed", "new", "old", "done"),
            groups.sections.getValue(ActivitySection.PRIORITY).map { it.id },
        )
        assertEquals(listOf("pin"), groups.sections.getValue(ActivitySection.PINNED).map { it.id })
        assertEquals(5, groups.remaining)
        assertEquals(32, groups.sections.values.flatten().distinctBy { it.id }.size)
    }

    @Test
    fun localDatesRespectDaylightSaving() {
        val yesterday = today.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val rows = listOf(row("today"), row("yesterday", yesterday), row("older", yesterday - 1))
        val groups = activityGroups(rows, ActivityOptions(), 25, today, zone)
        assertEquals(listOf(ActivitySection.TODAY, ActivitySection.YESTERDAY, ActivitySection.EARLIER), groups.sections.keys.toList())
    }

    @Test
    fun clearingReadLeavesPendingAndPinnedAndAllowsNewActivity() {
        val rows =
            listOf(
                row("old"),
                row("pin").copy(isPinned = true),
                row("unread", midnight - 1, SessionStatus.COMPLETED_UNREAD),
                row("new", midnight + 1),
            )
        val options = ActivityOptions(clearedThrough = midnight)
        val groups = activityGroups(rows, options, 25, today, zone)
        assertEquals(listOf("unread", "pin", "new"), groups.sections.values.flatten().map { it.id })
        assertEquals(0, groups.remaining)
        val onlyPriority = options.copy(pinned = false, recent = false)
        assertTrue(activityGroups(rows.map { it.copy(status = SessionStatus.IDLE) }, onlyPriority, 25, today, zone).sections.isEmpty())
        assertEquals(4, activityGroups(rows, ActivityOptions(), 25, today, zone).sections.values.flatten().size)
    }
}
