package com.example.wallpaper

import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.View
import android.webkit.WebView
import com.example.data.ActiveLiveWallpaperConfig
import com.example.data.ActiveWallpaperPrefs
import java.io.File

class ZipLiveWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = ZipWallpaperEngine()

    inner class ZipWallpaperEngine : Engine() {

        private val mainHandler = Handler(Looper.getMainLooper())
        private val activePrefs by lazy { ActiveWallpaperPrefs(applicationContext) }

        private var webView: WebView? = null
        private var currentConfig: ActiveLiveWallpaperConfig? = null
        private var surfaceWidth = 0
        private var surfaceHeight = 0
        private var isEngineVisible = false
        private var isDestroyed = false

        private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            mainHandler.post {
                if (!isDestroyed) {
                    loadActiveWallpaperIntoWebView()
                }
            }
        }

        private val drawFrameRunnable = object : Runnable {
            override fun run() {
                if (isDestroyed || !isEngineVisible) return
                drawFrame()
                mainHandler.postDelayed(this, FRAME_INTERVAL_MS)
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder?) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(true)
            activePrefs.registerListener(prefListener)
        }

        override fun onSurfaceChanged(
            holder: SurfaceHolder?,
            format: Int,
            width: Int,
            height: Int
        ) {
            super.onSurfaceChanged(holder, format, width, height)
            surfaceWidth = width.coerceAtLeast(1)
            surfaceHeight = height.coerceAtLeast(1)

            mainHandler.post {
                if (!isDestroyed) {
                    ensureWebViewPrepared()
                    layoutWebView(surfaceWidth, surfaceHeight)
                    if (isEngineVisible) {
                        scheduleNextFrame()
                    } else {
                        drawFrame()
                    }
                }
            }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            isEngineVisible = visible
            mainHandler.post {
                if (isDestroyed) return@post
                if (visible) {
                    webView?.onResume()
                    webView?.resumeTimers()
                    ensureWebViewPrepared()
                    scheduleNextFrame()
                } else {
                    mainHandler.removeCallbacks(drawFrameRunnable)
                    webView?.onPause()
                }
            }
        }

        override fun onTouchEvent(event: MotionEvent?) {
            super.onTouchEvent(event)
            if (event == null || isDestroyed) return
            val copied = MotionEvent.obtain(event)
            mainHandler.post {
                try {
                    if (!isDestroyed) {
                        webView?.dispatchTouchEvent(copied)
                    }
                } finally {
                    copied.recycle()
                }
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder?) {
            super.onSurfaceDestroyed(holder)
            isEngineVisible = false
            mainHandler.removeCallbacks(drawFrameRunnable)
        }

        override fun onDestroy() {
            isDestroyed = true
            isEngineVisible = false
            activePrefs.unregisterListener(prefListener)
            mainHandler.removeCallbacksAndMessages(null)
            val wv = webView
            webView = null
            if (wv != null) {
                mainHandler.post {
                    runCatching {
                        wv.stopLoading()
                        wv.destroy()
                    }
                }
            }
            super.onDestroy()
        }

        private fun ensureWebViewPrepared() {
            val desired = activePrefs.getActiveConfig()
            if (webView == null || desired != currentConfig) {
                loadActiveWallpaperIntoWebView()
            }
        }

        private fun loadActiveWallpaperIntoWebView() {
            val config = activePrefs.getActiveConfig() ?: return
            val folder = File(config.folderPath)
            if (!folder.exists() || !folder.isDirectory) return

            currentConfig = config
            val existing = webView
            if (existing == null) {
                val created = SandboxedWebViewFactory.createSandboxedWebView(
                    context = applicationContext,
                    folderPath = config.folderPath
                )
                // Software layer ensures clean canvas drawing onto WallpaperService SurfaceHolder
                created.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                webView = created
                if (surfaceWidth > 0 && surfaceHeight > 0) {
                    layoutWebView(surfaceWidth, surfaceHeight)
                }
                created.loadUrl(SandboxedWebViewFactory.buildEntryUrl(config.entryFile, config.revision))
            } else {
                if (surfaceWidth > 0 && surfaceHeight > 0) {
                    layoutWebView(surfaceWidth, surfaceHeight)
                }
                SandboxedWebViewFactory.rebindFolder(
                    webView = existing,
                    folderPath = config.folderPath,
                    entryFile = config.entryFile,
                    revision = config.revision
                )
            }
        }

        private fun layoutWebView(width: Int, height: Int) {
            val wv = webView ?: return
            val wSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
            val hSpec = View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            wv.measure(wSpec, hSpec)
            wv.layout(0, 0, width, height)
        }

        private fun scheduleNextFrame() {
            mainHandler.removeCallbacks(drawFrameRunnable)
            mainHandler.post(drawFrameRunnable)
        }

        private fun drawFrame() {
            val holder = surfaceHolder ?: return
            val canvas = try {
                holder.lockCanvas()
            } catch (_: Exception) {
                null
            } ?: return

            try {
                val wv = webView
                if (wv != null && surfaceWidth > 0 && surfaceHeight > 0) {
                    if (wv.width != surfaceWidth || wv.height != surfaceHeight) {
                        layoutWebView(surfaceWidth, surfaceHeight)
                    }
                    canvas.drawColor(Color.parseColor("#0A0D14"))
                    wv.draw(canvas)
                } else {
                    drawFallbackBackdrop(canvas)
                }
            } catch (_: Exception) {
                drawFallbackBackdrop(canvas)
            } finally {
                runCatching { holder.unlockCanvasAndPost(canvas) }
            }
        }

        private fun drawFallbackBackdrop(canvas: android.graphics.Canvas) {
            val paint = Paint().apply {
                shader = LinearGradient(
                    0f,
                    0f,
                    canvas.width.toFloat(),
                    canvas.height.toFloat(),
                    intArrayOf(
                        Color.parseColor("#0A0D14"),
                        Color.parseColor("#111F38"),
                        Color.parseColor("#0A0D14")
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat(), paint)
        }
    }

    companion object {
        private const val FRAME_INTERVAL_MS = 33L
    }
}
