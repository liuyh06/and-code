package com.yugahashimoto.andcode.feature.chat

import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yugahashimoto.andcode.R

internal val LocalMessageActions = staticCompositionLocalOf<(() -> Unit)?> { null }
internal val LocalQuoteSelection = staticCompositionLocalOf<((String) -> Unit)?> { null }

internal fun quotedPrompt(
    quote: String?,
    input: String,
): String {
    if (quote.isNullOrBlank()) return input
    val block = quote.lineSequence().joinToString("\n") { "> $it" }
    return if (input.isBlank()) block else "$block\n\n$input"
}

@Composable
internal fun QuotePreview(
    text: String,
    onLocate: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f).clickable(onClick = onLocate).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(3.dp).height(32.dp).background(MaterialTheme.colorScheme.primary))
                Text(
                    text = text,
                    modifier = Modifier.padding(start = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.Close, stringResource(R.string.remove_chat_quote))
            }
        }
    }
}

@Composable
internal fun MessageSelection(content: @Composable () -> Unit) {
    val onQuote = LocalQuoteSelection.current
    val actions = LocalMessageActions.current
    if (actions == null) {
        androidx.compose.foundation.text.selection.SelectionContainer(content = content)
        return
    }
    val view = LocalView.current
    val clipboard = LocalClipboardManager.current
    val latest = rememberUpdatedState(onQuote)
    val latestActions = rememberUpdatedState(actions)
    val toolbar =
        remember(view, clipboard, onQuote != null) {
            QuoteToolbar(
                view,
                clipboard,
                if (onQuote == null) null else { selected -> latest.value?.invoke(selected) },
                { latestActions.value() },
            )
        }
    DisposableEffect(toolbar) { onDispose { toolbar.hide() } }
    CompositionLocalProvider(LocalTextToolbar provides toolbar, LocalClipboardManager provides toolbar) {
        androidx.compose.foundation.text.selection.SelectionContainer(content = content)
    }
}

// SelectionContainer exposes its selected range through the synchronous copy callback.
// Redirect just that write for a quote. Ordinary copies use the original clipboard.
private class QuoteToolbar(
    private val view: View,
    private val clipboard: ClipboardManager,
    private val onQuote: ((String) -> Unit)?,
    private val onMessageActions: () -> Unit,
) : TextToolbar, ClipboardManager by clipboard {
    private var quoting = false
    private var mode: ActionMode? = null
    private var bounds = Rect.Zero
    private var copy: (() -> Unit)? = null
    private var selectAll: (() -> Unit)? = null

    override val status: TextToolbarStatus
        get() = if (mode == null) TextToolbarStatus.Hidden else TextToolbarStatus.Shown

    override fun setText(annotatedString: AnnotatedString) {
        if (quoting && onQuote != null) onQuote(annotatedString.text) else clipboard.setText(annotatedString)
    }

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
    ) {
        bounds = rect
        copy = onCopyRequested
        selectAll = onSelectAllRequested
        val current = mode
        if (current == null) {
            mode = view.startActionMode(callback, ActionMode.TYPE_FLOATING)
        } else {
            current.invalidate()
            current.invalidateContentRect()
        }
    }

    override fun hide() {
        mode?.finish()
        mode = null
    }

    private fun quote() {
        quoting = true
        try {
            copy?.invoke()
        } finally {
            quoting = false
        }
    }

    private val callback =
        object : ActionMode.Callback2() {
            override fun onCreateActionMode(
                mode: ActionMode,
                menu: Menu,
            ): Boolean {
                menu.add(Menu.NONE, android.R.id.copy, 0, android.R.string.copy)
                menu.add(Menu.NONE, android.R.id.selectAll, 1, android.R.string.selectAll)
                menu.add(Menu.NONE, R.string.add_to_chat, 2, R.string.add_to_chat)
                menu.add(Menu.NONE, R.string.message_actions, 3, R.string.message_actions)
                return true
            }

            override fun onPrepareActionMode(
                mode: ActionMode,
                menu: Menu,
            ): Boolean {
                menu.findItem(android.R.id.copy).isVisible = copy != null
                menu.findItem(android.R.id.selectAll).isVisible = selectAll != null
                menu.findItem(R.string.add_to_chat).isVisible = copy != null && onQuote != null
                return true
            }

            override fun onActionItemClicked(
                mode: ActionMode,
                item: MenuItem,
            ): Boolean {
                when (item.itemId) {
                    android.R.id.copy -> copy?.invoke()
                    android.R.id.selectAll -> selectAll?.invoke()
                    R.string.add_to_chat -> quote()
                    R.string.message_actions -> {
                        hide()
                        onMessageActions()
                    }
                    else -> return false
                }
                return true
            }

            override fun onDestroyActionMode(mode: ActionMode) {
                if (this@QuoteToolbar.mode === mode) this@QuoteToolbar.mode = null
            }

            override fun onGetContentRect(
                mode: ActionMode,
                view: View,
                outRect: android.graphics.Rect,
            ) {
                outRect.set(bounds.left.toInt(), bounds.top.toInt(), bounds.right.toInt(), bounds.bottom.toInt())
            }
        }
}
