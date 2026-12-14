package com.yugahashimoto.andcode.feature.chat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.LocalView

private val LocalOpenMessageActions = compositionLocalOf<(() -> Unit)?> { null }

// Interactive content receives the pointer before the row behind it. Keep its own tap
// (for example, image preview) and handle long presses on the same target.
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.replyActions(onClick: (() -> Unit)? = null): Modifier {
    val open = LocalOpenMessageActions.current
    val reset = LocalChatSelectionReset.current
    val clearSelection: () -> Unit = { reset?.reset() }
    return when {
        open != null -> combinedClickable(onClick = onClick ?: clearSelection, onLongClick = open)
        onClick != null -> clickable(onClick = onClick)
        else -> this
    }
}

/** Keep the standard editing toolbar outside selectable reply text. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MessageActions(
    selectable: Boolean,
    clearSelection: () -> Unit,
    onOpen: (() -> Unit)?,
    onQuote: ((String) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    if (onOpen == null) {
        Box { content() }
        return
    }
    val actions = Modifier.combinedClickable(onClick = clearSelection, onLongClick = onOpen)
    if (!selectable) {
        Box(actions) { content() }
        return
    }
    val view = LocalView.current
    val latest =
        rememberUpdatedState {
            clearSelection()
            onOpen()
        }
    val clipboard = LocalClipboardManager.current
    val latestQuote = rememberUpdatedState(onQuote)
    val toolbar = remember(view, clipboard, onQuote != null) {
        QuoteToolbar(
            view,
            clipboard,
            if (onQuote == null) null else { selected -> latestQuote.value?.invoke(selected) },
        ) { latest.value() }
    }
    DisposableEffect(toolbar) { onDispose { toolbar.hide() } }
    Box(Modifier.fillMaxWidth()) {
        // A parent long-click competes with SelectionContainer. Handle gaps behind
        // reply text, but keep actions directly on code blocks, images and user bubbles.
        Box(Modifier.matchParentSize().then(actions))
        CompositionLocalProvider(
            LocalTextToolbar provides toolbar,
            LocalClipboardManager provides toolbar,
            LocalOpenMessageActions provides onOpen,
            content = content,
        )
    }
}
