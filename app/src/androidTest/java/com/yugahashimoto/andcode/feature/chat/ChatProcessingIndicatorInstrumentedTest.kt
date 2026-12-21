package com.yugahashimoto.andcode.feature.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatProcessingIndicatorInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun elapsedTimeStaysBesideLabelAcrossDotPhasesAndQuietUpdates() {
        val dots = mutableIntStateOf(1)
        val quiet = mutableStateOf<Long?>(null)
        composeRule.setContent {
            Box(Modifier.width(280.dp)) {
                ProcessingRow("处理中", dots.intValue, "02:54", quiet.value)
            }
        }

        val label = composeRule.onNodeWithText("处理中", useUnmergedTree = true)
        val time = composeRule.onNodeWithText("02:54", substring = true, useUnmergedTree = true)
        val initial = time.fetchSemanticsNode().boundsInRoot
        val labelBounds = label.fetchSemanticsNode().boundsInRoot
        assertEquals(labelBounds.top, initial.top, 0f)
        assertEquals(labelBounds.height, initial.height, 0f)
        assertTrue(initial.left >= labelBounds.right || initial.right <= labelBounds.left)
        for (seconds in listOf(null, 59L)) {
            for (phase in 1..3) {
                composeRule.runOnIdle {
                    dots.intValue = phase
                    quiet.value = seconds
                }
                assertEquals(initial, time.fetchSemanticsNode().boundsInRoot)
            }
        }
    }
}
