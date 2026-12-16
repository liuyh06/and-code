package com.yugahashimoto.andcode.feature.chat

import android.os.SystemClock
import android.text.format.DateUtils
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.yugahashimoto.andcode.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val DOT_INTERVAL_MS = 400L
private const val DOTS = "..."

internal fun processingStartTime(messages: List<ChatMessage>): Long? =
    messages.lastOrNull { it.isUser && !it.steered && !isCarriedMessageId(it.id) }?.timestamp?.takeIf { it > 0L }

internal fun processingDotCount(animationMs: Long): Int = 1 + (animationMs / DOT_INTERVAL_MS % DOTS.length).toInt()

internal fun processingSeconds(
    start: Long,
    now: Long,
): Long = (now - start).coerceAtLeast(0L) / 1_000L

/** The animation is local to this row. It never reports progress to the stall monitor. */
@Composable
internal fun ChatProcessingIndicator(start: Long?) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var dotCount by remember { mutableStateOf(1) }
    var seconds by remember(start) { mutableStateOf(start?.let { processingSeconds(it, System.currentTimeMillis()) }) }
    LaunchedEffect(lifecycle, start) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val origin = SystemClock.elapsedRealtime()
            while (isActive) {
                val animationMs = SystemClock.elapsedRealtime() - origin
                dotCount = processingDotCount(animationMs)
                val untilDot = DOT_INTERVAL_MS - animationMs % DOT_INTERVAL_MS
                val now = System.currentTimeMillis()
                seconds = start?.let { processingSeconds(it, now) }
                val untilSecond = 1_000L - (now - (start ?: now)).coerceAtLeast(0L) % 1_000L
                delay(minOf(untilDot, untilSecond))
            }
        }
    }

    val label = stringResource(R.string.processing).removeSuffix("…").removeSuffix(DOTS)
    Text(
        text =
            buildAnnotatedString {
                append(label)
                append(DOTS.take(dotCount))
                // Reserve all three positions so the time stays put as dots appear.
                withStyle(SpanStyle(color = Color.Transparent)) { append(DOTS.drop(dotCount)) }
                seconds?.let { append("  " + DateUtils.formatElapsedTime(it)) }
            },
        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
