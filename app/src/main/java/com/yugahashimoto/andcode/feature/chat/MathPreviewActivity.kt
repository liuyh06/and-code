package com.yugahashimoto.andcode.feature.chat

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.File

class MathPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = File(filesDir, "formula-preview.txt").takeIf { it.exists() }?.readText() ?: return
        val dark = intent.getBooleanExtra("dark", true)
        setContent {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalKatex provides rememberKatexRenderer()) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                            MarkdownText(text)
                        }
                    }
                }
            }
        }
    }
}
