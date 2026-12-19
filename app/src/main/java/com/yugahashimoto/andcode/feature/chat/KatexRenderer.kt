package com.yugahashimoto.andcode.feature.chat

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray

internal val LocalKatex = staticCompositionLocalOf<KatexRenderer?> { null }

@Composable
internal fun rememberKatexRenderer(): KatexRenderer {
    val host = LocalView.current
    val renderer = remember(host) { KatexRenderer(host) }
    DisposableEffect(renderer) { onDispose { renderer.close() } }
    return renderer
}

internal data class Formula(val tex: String, val display: Boolean, val pixels: Int)

// One lazy, non-interactive WebView per chat. Only alpha is used when painting the
// bitmaps, so changing themes does not invalidate previously typeset equations.
internal class KatexRenderer(private val host: View) {
    private val queue = Mutex()
    private var browser: WebView? = null
    private val ready = CompletableDeferred<Unit>()
    private val cache = object : LruCache<Formula, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: Formula, value: Bitmap) = value.allocationByteCount
    }

    fun close() {
        browser?.let {
            (it.parent as? ViewGroup)?.removeView(it)
            it.destroy()
        }
        browser = null
        cache.evictAll()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun open(): WebView {
        val root = host.rootView as ViewGroup
        val assets = host.context.assets
        return WebView(host.context).apply {
            alpha = 0f
            isFocusable = false
            isClickable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            settings.apply {
                allowFileAccess = false
                allowContentAccess = false
                blockNetworkLoads = true
                javaScriptEnabled = true
                textZoom = 100
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                    val path = request.url.toString().removePrefix(BASE)
                    val mime = when (path) {
                        "index.html" -> "text/html"
                        "katex.min.css" -> "text/css"
                        "render.js", "katex.min.js" -> "application/javascript"
                        else -> if (FONT.matches(path)) "font/woff2" else return WebResourceResponse(null, null, null)
                    }
                    return WebResourceResponse(mime, null, runCatching { assets.open("katex/" + path) }.getOrNull())
                }

                override fun onPageFinished(view: WebView, url: String) {
                    if (url == BASE + "index.html") ready.complete(Unit)
                }
            }
            // Keep the renderer off the touch surface while it is attached for layout.
            translationX = -10000f
            // Never resize between measurement and capture. A 1px startup viewport can
            // leave Chromium zoomed in even after the native view has grown.
            setInitialScale(100)
            root.addView(this, VIEW_WIDTH, VIEW_HEIGHT)
            loadUrl(BASE + "index.html")
        }
    }

    private suspend fun WebView.evaluate(script: String): String {
        val reply = CompletableDeferred<String>()
        evaluateJavascript(script) { reply.complete(it ?: "null") }
        return reply.await()
    }

    suspend fun render(formula: Formula): Bitmap? = queue.withLock {
        cache.get(formula)?.let { return@withLock it }
        if (formula.tex.length !in 1..4096) return@withLock null
        withTimeoutOrNull(5000) {
            val web = browser ?: runCatching { open() }.getOrNull()?.also { browser = it } ?: return@withTimeoutOrNull null
            ready.await()
            while (web.width != VIEW_WIDTH || web.height != VIEW_HEIGHT) delay(16)
            val args = JSONArray().put(formula.tex).put(formula.display).put(formula.pixels).put(web.width)
            web.evaluate("typeset.apply(null," + args + ")")
            var value = web.evaluate("window.katex ? result : false")
            while (value == "null") {
                delay(16)
                value = web.evaluate("result")
            }
            if (!value.startsWith("[")) return@withTimeoutOrNull null
            val size = JSONArray(value)
            val targetWidth = size.optInt(0)
            val targetHeight = size.optInt(1)
            if (targetWidth !in 1..VIEW_WIDTH || targetHeight !in 1..VIEW_HEIGHT || targetWidth * targetHeight > 1500000) return@withTimeoutOrNull null
            val drawn = CompletableDeferred<Unit>()
            web.postVisualStateCallback(0L, object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) { drawn.complete(Unit) }
            })
            drawn.await()
            val image = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            web.draw(Canvas(image))
            if (!hasUnclippedInk(image)) return@withTimeoutOrNull null
            cache.put(formula, image)
            image
        }
    }

    // The page supplies transparent padding. Blank or edge-touching captures
    // must fall back to selectable TeX instead of masking the source.
    private fun hasUnclippedInk(image: Bitmap): Boolean {
        val row = IntArray(image.width)
        var ink = false
        for (y in 0 until image.height) {
            image.getPixels(row, 0, row.size, 0, y, row.size, 1)
            if (row.first() ushr 24 != 0 || row.last() ushr 24 != 0) return false
            val edge = y == 0 || y == image.height - 1
            if ((!ink || edge) && row.any { it ushr 24 != 0 }) {
                if (edge) return false
                ink = true
            }
        }
        return ink
    }

    private companion object {
        const val VIEW_WIDTH = 4096
        const val VIEW_HEIGHT = 1024
        const val BASE = "https://math.invalid/"
        val FONT = Regex("fonts/KaTeX_[a-zA-Z0-9_-]+[.]woff2")
    }
}
