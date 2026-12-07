package com.example.wallpaper

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.webkit.WebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class StaticWallpaperTarget {
    HOME,
    LOCK,
    BOTH
}

object WallpaperApplier {

    fun launchLiveWallpaperPicker(context: Context): Result<Unit> {
        val component = ComponentName(context, ZipLiveWallpaperService::class.java)
        val directIntent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
            putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            if (directIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(directIntent)
            } else {
                val chooser = Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
        }
    }

    suspend fun applyStaticWallpaperFromWebView(
        context: Context,
        webView: WebView,
        target: StaticWallpaperTarget
    ): Result<Unit> {
        return try {
            val bitmap = withContext(Dispatchers.Main) {
                val width = webView.width.coerceAtLeast(1)
                val height = webView.height.coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                webView.draw(canvas)
                bmp
            }

            withContext(Dispatchers.IO) {
                try {
                    val manager = WallpaperManager.getInstance(context.applicationContext)
                    val flags = when (target) {
                        StaticWallpaperTarget.HOME -> WallpaperManager.FLAG_SYSTEM
                        StaticWallpaperTarget.LOCK -> WallpaperManager.FLAG_LOCK
                        StaticWallpaperTarget.BOTH ->
                            WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                    }
                    manager.setBitmap(bitmap, null, true, flags)
                    Result.success(Unit)
                } finally {
                    bitmap.recycle()
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
