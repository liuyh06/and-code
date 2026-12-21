package com.yugahashimoto.andcode.feature.chat

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isUnspecified
import androidx.compose.ui.unit.sp

@Composable
private fun typeset(tex: String, display: Boolean, style: TextStyle): ImageBitmap? {
    val renderer = LocalKatex.current ?: return null
    val font = if (style.fontSize.isUnspecified) 16.sp else style.fontSize
    val request = Formula(tex, display, with(LocalDensity.current) { font.roundToPx() })
    return key(renderer, request) {
        val image by produceState<ImageBitmap?>(null) {
            value = renderer.render(request)?.asImageBitmap()
        }
        image
    }
}

@Composable
private fun EquationImage(image: ImageBitmap, source: String, style: TextStyle) {
    val clipboard = LocalClipboardManager.current
    val color = style.color.takeOrElse { LocalContentColor.current }
    Image(
        bitmap = image,
        contentDescription = source,
        colorFilter = ColorFilter.tint(color),
        modifier = with(LocalDensity.current) {
            Modifier.size(image.width.toDp(), image.height.toDp())
                .clickable { clipboard.setText(AnnotatedString(source)) }
        },
    )
}

@Composable
internal fun DisplayEquation(block: MarkdownBlock.DisplayMath, style: TextStyle) {
    val image = typeset(block.formula, true, style)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        // Center the scroll viewport, so wide equations still start at their left edge.
        Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.horizontalScroll(rememberScrollState())) {
                if (image != null) {
                    EquationImage(image, block.source, style)
                } else {
                    SelectionContainer { Text(block.source, style = style.copy(textDirection = TextDirection.Ltr)) }
                }
            }
        }
    }
}

@Composable
internal fun TextWithEquations(text: AnnotatedString, style: TextStyle) {
    val content = mutableMapOf<String, InlineTextContent>()
    val density = LocalDensity.current
    for (range in text.getStringAnnotations("math", 0, text.length)) {
        val source = range.item
        if (source in content || range.end - range.start != source.length) continue
        val image = typeset(source.drop(2).dropLast(2), false, style) ?: continue
        val placeholder = with(density) {
            Placeholder(image.width.toSp(), image.height.toSp(), PlaceholderVerticalAlign.TextCenter)
        }
        content[source] = InlineTextContent(placeholder) { EquationImage(image, source, style) }
    }
    Text(text = text, inlineContent = content, style = style.copy(textDirection = TextDirection.Content))
}
