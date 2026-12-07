package com.example.wallpaper

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.net.URLDecoder

object SandboxedWebViewFactory {

    private const val VIRTUAL_HOST = "zippaper.local"
    private const val VIRTUAL_ORIGIN = "https://$VIRTUAL_HOST"

    fun buildEntryUrl(entryFile: String, cacheBuster: Long = 0L): String {
        val cleanEntry = entryFile.trimStart('/')
        return if (cacheBuster > 0L) {
            "$VIRTUAL_ORIGIN/$cleanEntry?v=$cacheBuster"
        } else {
            "$VIRTUAL_ORIGIN/$cleanEntry"
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun createSandboxedWebView(
        context: Context,
        folderPath: String,
        onPageReady: (() -> Unit)? = null
    ): WebView {
        val webView = WebView(context)
        configureSettings(webView)
        webView.setBackgroundColor(Color.parseColor("#0A0D14"))
        webView.isVerticalScrollBarEnabled = false
        webView.isHorizontalScrollBarEnabled = false
        webView.overScrollMode = WebView.OVER_SCROLL_NEVER
        webView.webViewClient = createConfinedClient(folderPath, onPageReady)
        return webView
    }

    fun rebindFolder(
        webView: WebView,
        folderPath: String,
        entryFile: String,
        revision: Long = System.currentTimeMillis(),
        onPageReady: (() -> Unit)? = null
    ) {
        webView.webViewClient = createConfinedClient(folderPath, onPageReady)
        webView.loadUrl(buildEntryUrl(entryFile, revision))
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Suppress("DEPRECATION")
    private fun configureSettings(webView: WebView) {
        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            allowFileAccessFromFileURLs = false
            allowUniversalAccessFromFileURLs = false
            setGeolocationEnabled(false)
            databaseEnabled = false
            builtInZoomControls = false
            displayZoomControls = false
            setSupportZoom(false)
            loadWithOverviewMode = true
            useWideViewPort = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
    }

    private fun createConfinedClient(
        folderPath: String,
        onPageReady: (() -> Unit)?
    ): WebViewClient {
        val baseDir = File(folderPath)
        val canonicalBase = runCatching { baseDir.canonicalPath }.getOrDefault(baseDir.absolutePath)

        return object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                // Keep all rendering strictly confined; block navigation to external URLs
                return true
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse {
                val url: Uri = request?.url ?: return blockedResponse()
                if (!url.scheme.equals("https", ignoreCase = true) ||
                    !url.host.equals(VIRTUAL_HOST, ignoreCase = true)
                ) {
                    return blockedResponse()
                }

                val rawPath = url.encodedPath?.trimStart('/') ?: return notFoundResponse()
                val decodedPath = runCatching {
                    URLDecoder.decode(rawPath, "UTF-8")
                }.getOrDefault(rawPath).replace('\\', '/')

                val candidate = File(baseDir, decodedPath)
                val canonicalCandidate = runCatching { candidate.canonicalPath }.getOrNull()
                    ?: return blockedResponse()

                if (!canonicalCandidate.startsWith(canonicalBase + File.separator)) {
                    return blockedResponse()
                }
                if (!candidate.exists() || !candidate.isFile) {
                    return notFoundResponse()
                }

                return try {
                    val mime = guessMimeType(candidate.extension.lowercase())
                    val encoding = if (isTextMime(mime)) "UTF-8" else null
                    val headers = mapOf(
                        "Cache-Control" to "no-store",
                        "X-Content-Type-Options" to "nosniff",
                        "Content-Security-Policy" to "default-src 'self' 'unsafe-inline' 'unsafe-eval' data: blob:; connect-src 'self' data: blob:;"
                    )
                    WebResourceResponse(
                        mime,
                        encoding,
                        200,
                        "OK",
                        headers,
                        FileInputStream(candidate)
                    )
                } catch (_: Exception) {
                    notFoundResponse()
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                onPageReady?.invoke()
            }
        }
    }

    private fun blockedResponse(): WebResourceResponse = WebResourceResponse(
        "text/plain",
        "UTF-8",
        403,
        "Forbidden",
        mapOf("Cache-Control" to "no-store"),
        ByteArrayInputStream(ByteArray(0))
    )

    private fun notFoundResponse(): WebResourceResponse = WebResourceResponse(
        "text/plain",
        "UTF-8",
        404,
        "Not Found",
        mapOf("Cache-Control" to "no-store"),
        ByteArrayInputStream(ByteArray(0))
    )

    private fun isTextMime(mime: String): Boolean {
        return mime.startsWith("text/") ||
            mime == "application/javascript" ||
            mime == "application/json" ||
            mime == "image/svg+xml"
    }

    private fun guessMimeType(extension: String): String = when (extension) {
        "html", "htm" -> "text/html"
        "css" -> "text/css"
        "js", "mjs" -> "application/javascript"
        "json" -> "application/json"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "bmp" -> "image/bmp"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        "mp4" -> "video/mp4"
        "webm" -> "video/webm"
        "glsl", "frag", "vert", "txt" -> "text/plain"
        else -> "application/octet-stream"
    }
}
