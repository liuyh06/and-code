package com.yugahashimoto.andcode.feature.chat

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar

/**
 * Bumped whenever the user taps empty chat space: every inline selection container keyed on it is
 * then recreated, which drops the selection and its toolbar. Each chat list owns its own instance;
 * screens that render Markdown without providing one leave the local null.
 */
@Stable
internal class ChatSelectionReset(
    private val clearComposerSelection: () -> Unit = {},
) {
    var generation: Int by mutableIntStateOf(0)
        private set

    fun reset() {
        generation += 1
        clearComposerSelection()
    }
}

// A cursor handle can be visible without a range or toolbar after a tap on the field.
internal class ComposerSelectionReset {
    var focused = false
    var touched = false
    var generation by mutableIntStateOf(0)
        private set

    fun resetIfActive(hasSelectionOrMenu: Boolean): Boolean {
        if (!focused || (!touched && !hasSelectionOrMenu)) return false
        touched = false
        generation++
        return true
    }
}

// Recreate only the editor. The draft and cursor live outside the keyed subtree.
@Composable
internal fun ComposerField(
    reset: ComposerSelectionReset,
    toolbar: TextToolbar,
    content: @Composable (Modifier) -> Unit,
) {
    val initialGeneration = remember { reset.generation }
    CompositionLocalProvider(LocalTextToolbar provides toolbar) {
        key(reset.generation) {
            val requester = remember { FocusRequester() }
            content(
                Modifier
                    .focusRequester(requester)
                    .onFocusChanged { reset.focused = it.isFocused }
                    .pointerInput(reset) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            reset.touched = true
                        }
                    },
            )
            if (reset.generation != initialGeneration) {
                LaunchedEffect(requester) { requester.requestFocus() }
            }
        }
    }
}

internal val LocalChatSelectionReset = staticCompositionLocalOf<ChatSelectionReset?> { null }

/**
 * Clears any text selection when the user taps space that no other gesture consumed. The detector
 * never consumes events and ignores presses held long enough to start a selection, so links,
 * long-press selection and its drag handles, scrolling and fling all keep working.
 */
internal fun Modifier.clearChatSelectionOnTap(reset: ChatSelectionReset): Modifier =
    pointerInput(reset) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val up = waitForUpOrCancellation() ?: return@awaitEachGesture
            val heldForMs = up.uptimeMillis - down.uptimeMillis
            if (heldForMs < viewConfiguration.longPressTimeoutMillis) {
                reset.reset()
            }
        }
    }
