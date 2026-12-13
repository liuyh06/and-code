package com.yugahashimoto.andcode.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yugahashimoto.andcode.R
import com.yugahashimoto.andcode.runtime.WorkspaceRef
import com.yugahashimoto.andcode.ui.components.HapticEvent
import com.yugahashimoto.andcode.ui.components.rememberHaptics
import com.yugahashimoto.andcode.ui.navigation.ROUTE_ARCHIVE
import com.yugahashimoto.andcode.ui.navigation.ROUTE_INBOX
import com.yugahashimoto.andcode.ui.theme.AndCodeTheme
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun AppDrawerContent(
    recentSessions: List<DrawerRecentSession>,
    workspaces: List<WorkspaceRef>,
    selectedWorkspacePath: String?,
    onNewChat: () -> Unit,
    onSelectProject: (WorkspaceRef) -> Unit,
    /** Session id, title, and the runtime that owns it. */
    onOpenSession: (String, String, String?) -> Unit,
    onNavigate: (String) -> Unit,
    /** Installed agents, offered as a switcher only when there is more than one. */
    agents: List<DrawerAgent> = emptyList(),
    selectedRuntimeId: String? = null,
    onSelectAgent: (DrawerAgent) -> Unit = {},
    onDeleteSession: (String) -> Unit = {},
    onArchiveSession: (String) -> Unit = {},
    onSummarize: ((String) -> Unit)? = null,
    onRenameSession: (sessionId: String, runtimeId: String?, title: String) -> Unit =
        { _, _, _ -> },
    onBatchDelete: (Set<String>) -> Unit = {},
    onBatchArchive: (Set<String>) -> Unit = {},
    onSetPinned: (Set<String>, Boolean) -> Unit = { _, _ -> },
    collapsedSections: Set<String> = emptySet(),
    onToggleSection: (String) -> Unit = {},
    /** The chat on screen right now, tinted in the list; null while another screen is showing. */
    currentSessionId: String? = null,
    /** Opens the search across every chat's messages with what was typed in the drawer's search. */
    onSearchMessages: (String) -> Unit = {},
    activitySignals: DrawerActivitySignals = DrawerActivitySignals(),
    onMarkActivityRead: (Set<String>) -> Unit = {},
    /** Chats waiting on an answer or finished unread, and chats running, as the inbox counts them. */
    inboxWaiting: Int = 0,
    inboxRunning: Int = 0,
    /** Shown only when the user opts into importing Claude Code terminal sessions in settings. */
    showImportFromTerminal: Boolean = false,
    importingFromTerminal: Boolean = false,
    onImportFromTerminal: () -> Unit = {},
    drawerOpen: Boolean = true,
    modifier: Modifier = Modifier,
) {
    var selectedSessionIds by remember { mutableStateOf(setOf<String>()) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<DrawerRecentSession?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var projectSearchOpen by rememberSaveable { mutableStateOf(false) }
    var projectQuery by rememberSaveable { mutableStateOf("") }
    val preferences = rememberActivityPreferences()
    val options = preferences.options
    var showOptions by remember { mutableStateOf(false) }
    val rows = remember(recentSessions, activitySignals, options.enabled) {
        if (options.enabled) recentSessions.map { it.withActivity(activitySignals) } else recentSessions
    }
    val selectionMode = selectedSessionIds.isNotEmpty()
    val selectionAllPinned = allSelectedPinned(selectedSessionIds, recentSessions)
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    // A stale search or selection surviving a close is a trap: the next open looks empty or
    // unexpectedly armed for multi-select.
    LaunchedEffect(drawerOpen) {
        if (!drawerOpen) {
            showOptions = false
            searchQuery = ""
            projectSearchOpen = false
            projectQuery = ""
            selectedSessionIds = emptySet()
            showDeleteConfirm = false
            renameTarget = null
            focusManager.clearFocus()
            keyboardController?.hide()
        }
    }

    val haptics = rememberHaptics()

    fun menuActionsFor(session: DrawerRecentSession): DrawerChatMenuActions =
        DrawerChatMenuActions(
            isPinned = session.isPinned,
            onTogglePinned = {
                haptics.perform(HapticEvent.TICK)
                onSetPinned(setOf(session.id), !session.isPinned)
            },
            onRename = { renameTarget = session },
            onSummarize = if (session.agent == com.yugahashimoto.andcode.runtime.LocalAgent.CODEX &&
                !session.isActive && !session.summarizing && onSummarize != null
            ) ({ onSummarize(session.id) }) else null,
            onSelect = { selectedSessionIds = setOf(session.id) },
            onArchive = { onArchiveSession(session.id) },
            onDelete = { onDeleteSession(session.id) },
        )

    fun toggleSelection(id: String) {
        selectedSessionIds =
            if (id in selectedSessionIds) {
                selectedSessionIds - id
            } else {
                selectedSessionIds + id
            }
    }

    fun setPinnedState() {
        haptics.perform(HapticEvent.TICK)
        onSetPinned(selectedSessionIds, !selectionAllPinned)
        selectedSessionIds = emptySet()
    }

    if (showOptions) {
        ActivityOptionsSheet(
            options = options,
            onSave = {
                preferences.save(it)
                selectedSessionIds = emptySet()
                if (it.clearedThrough != options.clearedThrough) showOptions = false
            },
            onRead = {
                selectedSessionIds = emptySet()
                onMarkActivityRead(
                    recentSessions.filter { it.hasUnread || it.id in activitySignals.failures }.mapTo(mutableSetOf()) { it.id },
                )
                showOptions = false
            },
            onDismiss = { showOptions = false },
        )
    }

    Surface(
        modifier =
            modifier
                .fillMaxHeight()
                .width(288.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp),
    ) {
        val normalScroll = rememberScrollState()
        val activityScroll = rememberScrollState()
        val drawerScroll = if (options.enabled) activityScroll else normalScroll
        // Read through derivedStateOf so the keyboard's per-frame animation only recomposes the drawer
        // when it turns visible or hidden, not on every frame.
        val ime = WindowInsets.ime
        val density = LocalDensity.current
        val imeVisible by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
        var searchFieldTop by remember { mutableIntStateOf(0) }
        // The search field sits below the projects and agents, so with the keyboard up it would be
        // at the very bottom with its results hidden under the keyboard: scroll it to the top while
        // typing, so the matching chats show underneath.
        LaunchedEffect(imeVisible, searchQuery, options.enabled) {
            if (imeVisible && searchQuery.isNotEmpty() && searchFieldTop > 0) drawerScroll.animateScrollTo(searchFieldTop)
        }
        Column(modifier = Modifier.fillMaxHeight()) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .verticalScroll(drawerScroll)
                        .padding(top = 6.dp),
            ) {
                DrawerHeader {
                    ActivityToggle(
                        enabled = options.enabled,
                        attention = activitySignals.approvals.isNotEmpty() || activitySignals.questions.isNotEmpty(),
                        onToggle = {
                            preferences.save(options.copy(enabled = !options.enabled))
                            selectedSessionIds = emptySet()
                            projectSearchOpen = false
                            projectQuery = ""
                        },
                        onOptions = { showOptions = true },
                    )
                }

                if (!options.enabled) {
                    DrawerProjectsSection(
                        workspaces = workspaces,
                        selectedWorkspacePath = selectedWorkspacePath,
                        collapsed = collapsedSections.contains("projects"),
                        onToggle = { onToggleSection("projects") },
                        onSelectProject = onSelectProject,
                        onAddProject = { onNavigate("workspaces") },
                        searchOpen = projectSearchOpen,
                        onToggleSearch = {
                            projectSearchOpen = !projectSearchOpen
                            if (!projectSearchOpen) projectQuery = ""
                        },
                        projectQuery = projectQuery,
                        onProjectQueryChange = { projectQuery = it },
                    )
                }

                // Only worth a switcher when there is something to switch between.
                if (agents.size > 1) {
                    DrawerAgentChips(
                        agents = agents,
                        selectedRuntimeId = selectedRuntimeId,
                        onSelectAgent = onSelectAgent,
                    )
                }

                NewChatRow(onClick = onNewChat)
                InboxRow(waiting = inboxWaiting, running = inboxRunning, onClick = { onNavigate(ROUTE_INBOX) })
                if (showImportFromTerminal) {
                    ImportFromTerminalRow(
                        importing = importingFromTerminal,
                        onClick = onImportFromTerminal,
                    )
                }

                if (options.enabled && rows.isEmpty()) {
                    Text(stringResource(R.string.inbox_empty_title), Modifier.padding(16.dp))
                }
                if (recentSessions.isNotEmpty()) {
                    Box(modifier = Modifier.onPlaced { searchFieldTop = it.positionInParent().y.toInt() }) {
                        DrawerSearchField(
                            query = searchQuery,
                            onQueryChange = { newQuery ->
                                searchQuery = newQuery
                                if (selectionMode) {
                                    selectedSessionIds =
                                        retainVisibleSelection(selectedSessionIds, recentSessions, newQuery)
                                }
                            },
                        )
                    }
                    if (selectionMode) {
                        val singleSelected = selectedSessionIds.singleOrNull()?.let { id -> recentSessions.firstOrNull { it.id == id } }
                        SelectionActionBar(
                            selectedCount = selectedSessionIds.size,
                            allSelectedPinned = selectionAllPinned,
                            onCancel = { selectedSessionIds = emptySet() },
                            onArchive = {
                                // One chat archives straight away with Undo; a batch keeps the list action.
                                val singleId = selectedSessionIds.singleOrNull()
                                if (singleId != null) {
                                    onArchiveSession(singleId)
                                } else {
                                    onBatchArchive(selectedSessionIds)
                                }
                                selectedSessionIds = emptySet()
                            },
                            onDelete = {
                                // One chat goes straight away, with Undo on the snackbar; a batch is
                                // worth a question first.
                                val singleId = selectedSessionIds.singleOrNull()
                                if (singleId != null) {
                                    onDeleteSession(singleId)
                                    selectedSessionIds = emptySet()
                                } else {
                                    showDeleteConfirm = true
                                }
                            },
                            onTogglePin = { setPinnedState() },
                            onRename =
                                singleSelected?.let { session ->
                                    {
                                        renameTarget = session
                                        selectedSessionIds = emptySet()
                                    }
                                },
                        )
                    }
                    if (searchQuery.isNotBlank() && !selectionMode) {
                        // Titles are matched below; the full message text is one tap away.
                        DrawerSearchMessagesRow(query = searchQuery.trim(), onClick = { onSearchMessages(searchQuery.trim()) })
                    }
                    DrawerChatList(
                        recentSessions = rows,
                        options = options,
                        drawerOpen = drawerOpen,
                        startedAt = activitySignals.startedAt,
                        query = searchQuery,
                        selectedSessionIds = selectedSessionIds,
                        selectionMode = selectionMode,
                        collapsedSections = collapsedSections,
                        onToggleSection = onToggleSection,
                        currentSessionId = currentSessionId,
                        menuActions = { session -> menuActionsFor(session) },
                        onOpenSession = { session -> onOpenSession(session.id, session.title, session.runtimeId) },
                        onToggleSelection = { id -> toggleSelection(id) },
                    )
                }
            }

            // With the keyboard up (searching chats) the footer would take the little room left and
            // cover the search field and its results, so it steps aside until the keyboard closes.
            if (!imeVisible) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.42f))
                // The places you go less often share one row, so the chat list keeps the height.
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    // An equal share each, so a long label in one language cannot squeeze out the other.
                    val item = Modifier.weight(1f)
                    DrawerDestinationRow(
                        icon = Icons.Default.Inventory2,
                        label = stringResource(R.string.archive_title),
                        modifier = item,
                        onClick = { onNavigate(ROUTE_ARCHIVE) },
                    )
                    DrawerDestinationRow(
                        icon = Icons.Default.Schedule,
                        label = stringResource(R.string.nav_schedules),
                        modifier = item,
                        onClick = { onNavigate("schedules") },
                    )
                    DrawerDestinationRow(
                        icon = Icons.Outlined.Insights,
                        label = stringResource(R.string.usage_title),
                        modifier = item,
                        onClick = { onNavigate("usage") },
                    )
                    DrawerDestinationRow(
                        icon = Icons.Default.Settings,
                        label = stringResource(R.string.nav_settings),
                        modifier = item,
                        onClick = { onNavigate("settings") },
                    )
                }
            }
        }
    }

    if (showDeleteConfirm) {
        DeleteSelectionDialog(
            selectedCount = selectedSessionIds.size,
            onConfirm = {
                onBatchDelete(selectedSessionIds)
                selectedSessionIds = emptySet()
                showDeleteConfirm = false
            },
            onDismiss = { showDeleteConfirm = false },
        )
    }

    renameTarget?.let { session ->
        RenameSessionDialog(
            currentTitle = session.title,
            onDismiss = { renameTarget = null },
            onSave = { title ->
                onRenameSession(session.id, session.runtimeId, title)
                renameTarget = null
            },
        )
    }
}

private fun allSelectedPinned(
    selectedSessionIds: Set<String>,
    recentSessions: List<DrawerRecentSession>,
): Boolean =
    selectedSessionIds.isNotEmpty() &&
        selectedSessionIds.all { id -> recentSessions.firstOrNull { it.id == id }?.isPinned == true }

@Composable
private fun DrawerChatList(
    options: ActivityOptions,
    drawerOpen: Boolean,
    startedAt: Map<String, Long>,
    recentSessions: List<DrawerRecentSession>,
    query: String,
    selectedSessionIds: Set<String>,
    selectionMode: Boolean,
    collapsedSections: Set<String>,
    onToggleSection: (String) -> Unit,
    menuActions: (DrawerRecentSession) -> DrawerChatMenuActions,
    onOpenSession: (DrawerRecentSession) -> Unit,
    onToggleSelection: (String) -> Unit,
    currentSessionId: String? = null,
) {
    var limit by rememberSaveable { mutableIntStateOf(MAX_UNPINNED_SESSIONS) }
    var browseLimit by rememberSaveable { mutableIntStateOf(MAX_UNPINNED_SESSIONS) }
    if (query.isNotBlank()) {
        val results = searchResults(recentSessions, query)
        if (results.totalCount == 0) {
            Text(
                text = stringResource(R.string.drawer_search_no_results),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        } else {
            Column {
                DrawerChatRows(
                    sessions = results.shown,
                    activityView = options.enabled,
                    startedAt = if (drawerOpen) startedAt else emptyMap(),
                    selectedSessionIds = selectedSessionIds,
                    selectionMode = selectionMode,
                    indented = false,
                    currentSessionId = currentSessionId,
                    onOpenSession = onOpenSession,
                    menuActions = menuActions,
                    onToggleSelection = onToggleSelection,
                )
                if (results.totalCount > results.shown.size) {
                    Text(
                        text = stringResource(R.string.drawer_search_more, results.shown.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }
        return
    }

    if (options.enabled) {
        var zone by remember { mutableStateOf(ZoneId.systemDefault()) }
        var today by remember { mutableStateOf(LocalDate.now(zone)) }
        LaunchedEffect(drawerOpen) {
            while (drawerOpen) {
                zone = ZoneId.systemDefault()
                today = LocalDate.now(zone)
                val tomorrow = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                delay((tomorrow - System.currentTimeMillis()).coerceAtLeast(1000L))
            }
        }
        val groups = remember(recentSessions, options, limit, today, zone) {
            activityGroups(recentSessions, options, limit, today, zone)
        }
        if (groups.sections.isEmpty()) Text(stringResource(R.string.inbox_empty_title), Modifier.padding(16.dp))
        groups.sections.forEach { (section, sessions) ->
            val sectionKey = "activity_" + section.name
            val label = when (section) {
                ActivitySection.PRIORITY -> R.string.drawer_priority
                ActivitySection.PINNED -> R.string.drawer_pinned
                ActivitySection.TODAY -> R.string.drawer_today
                ActivitySection.YESTERDAY -> R.string.drawer_yesterday
                ActivitySection.EARLIER -> R.string.drawer_earlier
            }
            DrawerSectionHeader(
                text = stringResource(label) + " (" + sessions.size + ")",
                collapsed = sectionKey in collapsedSections,
                onToggle = { onToggleSection(sectionKey) },
            )
            if (sectionKey !in collapsedSections) {
                DrawerChatRows(
                    sessions = sessions,
                    activityView = true,
                    startedAt = if (drawerOpen) startedAt else emptyMap(),
                    selectedSessionIds = selectedSessionIds,
                    selectionMode = selectionMode,
                    indented = false,
                    currentSessionId = currentSessionId,
                    onOpenSession = onOpenSession,
                    menuActions = menuActions,
                    onToggleSelection = onToggleSelection,
                )
            }
        }
        OlderChatsButton(groups.remaining) { limit += MAX_UNPINNED_SESSIONS }
        return
    }

    // Older chats are one tap away rather than only reachable through search (#666).
    val browsable = browsableSessions(recentSessions, browseLimit)
    val pinned = browsable.filter { it.isPinned }
    if (pinned.isNotEmpty()) {
        DrawerSectionHeader(
            text = stringResource(R.string.drawer_pinned),
            collapsed = collapsedSections.contains("pinned"),
            onToggle = { onToggleSection("pinned") },
        )
        AnimatedVisibility(visible = !collapsedSections.contains("pinned")) {
            DrawerChatRows(
                sessions = pinned,
                selectedSessionIds = selectedSessionIds,
                selectionMode = selectionMode,
                indented = false,
                currentSessionId = currentSessionId,
                onOpenSession = onOpenSession,
                menuActions = menuActions,
                onToggleSelection = onToggleSelection,
            )
        }
    }

    val unpinned = browsable.filterNot { it.isPinned }
    // All chats pinned: the pinned section above already lists everything, so no empty "Recent".
    if (unpinned.isEmpty()) return

    val defaultLabel = stringResource(R.string.drawer_project_default)
    Column {
        groupedByProject(unpinned).forEach { (key, sessions) ->
            val sectionKey = "project_$key"
            DrawerRecentProjectHeader(
                label = projectGroupLabel(sessions, defaultLabel),
                collapsed = collapsedSections.contains(sectionKey),
                onToggle = { onToggleSection(sectionKey) },
            )
            AnimatedVisibility(visible = !collapsedSections.contains(sectionKey)) {
                DrawerChatRows(
                    sessions = sessions,
                    selectedSessionIds = selectedSessionIds,
                    selectionMode = selectionMode,
                    indented = true,
                    currentSessionId = currentSessionId,
                    onOpenSession = onOpenSession,
                    menuActions = menuActions,
                    onToggleSelection = onToggleSelection,
                )
            }
        }
        OlderChatsButton(olderChatCount(recentSessions, browseLimit)) {
            browseLimit += MAX_UNPINNED_SESSIONS
        }
    }
}

@Composable
private fun OlderChatsButton(
    hidden: Int,
    onShowMore: () -> Unit,
) {
    if (hidden <= 0) return
    TextButton(
        onClick = onShowMore,
        modifier = Modifier.padding(horizontal = 8.dp),
    ) {
        Text(stringResource(R.string.drawer_show_older_chats, hidden))
    }
}

@Preview(showBackground = true)
@Composable
private fun AppDrawerContentPreview() {
    AndCodeTheme {
        AppDrawerContent(
            recentSessions =
                listOf(
                    DrawerRecentSession(
                        "1",
                        "Investigate auth bug",
                        "3 hours ago",
                        "/workspace/android-code",
                        isPinned = true,
                    ),
                    DrawerRecentSession("2", "Update README", "Yesterday", "/workspace/android-code"),
                    DrawerRecentSession("3", "Fix failing tests", "2 days ago", "/workspace/api-server"),
                    DrawerRecentSession("4", "Clean up API responses", "4 days ago", "/workspace/api-server"),
                    DrawerRecentSession("5", "Update dependencies", "1 week ago", null),
                ),
            workspaces =
                listOf(
                    WorkspaceRef("/workspace/android-code", "android-code", "/workspace/android-code"),
                    WorkspaceRef("/workspace/api-server", "api-server", "/workspace/api-server"),
                ),
            selectedWorkspacePath = "/workspace/android-code",
            currentSessionId = "2",
            onNewChat = {},
            onSelectProject = {},
            onOpenSession = { _, _, _ -> },
            onNavigate = {},
        )
    }
}
