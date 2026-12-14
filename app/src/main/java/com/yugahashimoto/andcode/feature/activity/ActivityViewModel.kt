package com.yugahashimoto.andcode.feature.activity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yugahashimoto.andcode.core.api.OpenCodeSession
import com.yugahashimoto.andcode.data.repository.RuntimeActivityRepository
import com.yugahashimoto.andcode.data.repository.RuntimeCatalogRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class ActivityUiState(
    val sessions: List<OpenCodeSession> = emptyList(),
    val activeSessionIds: Set<String> = emptySet(),
    val runStartedAt: Map<String, Long> = emptyMap(),
    val waitingSessionIds: Set<String> = emptySet(),
    val failedSessionIds: Set<String> = emptySet(),
    val completedSessionIds: Set<String> = emptySet(),
)

class ActivityViewModel(
    private val catalog: RuntimeCatalogRepository,
    private val activity: RuntimeActivityRepository,
) : ViewModel() {
    val state: StateFlow<ActivityUiState> =
        combine(
            catalog.state,
            activity.state,
        ) { runtime, events ->
            ActivityUiState(
                sessions = runtime.sessions.sortedByDescending { it.time.updated ?: it.time.created },
                activeSessionIds = events.activeSessionIds,
                runStartedAt = events.runStartedAt,
                waitingSessionIds = events.questionSessions.values.mapTo(mutableSetOf()) { id ->
                    var root = id
                    for (depth in 1..16) {
                        root = runtime.sessions.firstOrNull { it.id == root }?.parentId ?: activity.parentOf(root) ?: break
                    }
                    root
                },
                failedSessionIds = events.failedSessionIds,
                completedSessionIds = events.completedSessionIds,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, ActivityUiState())
}
