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
            root.addView(this, 1, 1)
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
            val args = JSONArray().put(formula.tex).put(formula.display).put(formula.pixels)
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
            if (targetWidth !in 1..8192 || targetHeight !in 1..2048 || targetWidth * targetHeight > 1500000) return@withTimeoutOrNull null
            web.layoutParams = web.layoutParams.apply {
                this.width = targetWidth
                this.height = targetHeight
            }
            val drawn = CompletableDeferred<Unit>()
            web.postVisualStateCallback(0L, object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) { drawn.complete(Unit) }
            })
            drawn.await()
            while (web.width != targetWidth || web.height != targetHeight) delay(16)
            val image = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            web.draw(Canvas(image))
            cache.put(formula, image)
            image
        }
    }

    private companion object {
        const val BASE = "https://math.invalid/"
        val FONT = Regex("fonts/KaTeX_[a-zA-Z0-9_-]+[.]woff2")
    }
}
