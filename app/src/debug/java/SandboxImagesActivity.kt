package com.yugahashimoto.andcode.feature.chat

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yugahashimoto.andcode.ui.theme.AndCodeTheme

class SandboxImagesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val text =
            """
            | Original | Updated |
            |---|---|
            | [View](sandbox:/mnt/data/before.png) | [View](sandbox:/mnt/data/after.png) |

            ![Updated](sandbox:/mnt/data/after.png)
            """.trimIndent()
        setContent {
            AndCodeTheme {
                var selected by remember { mutableStateOf<ChatImageSource?>(null) }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 64.dp)) {
                    TimelineEntryRow(TimelineEntry.Body("row", "message", ChatPart.Text("text", text)), onImageClick = { selected = it })
                    selected?.let { ChatImageViewerDialog(it, onDismiss = { selected = null }, onDownload = {}) }
                }
            }
        }
    }
}
