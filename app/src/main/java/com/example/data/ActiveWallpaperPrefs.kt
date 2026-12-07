package com.example.data

import android.content.Context
import android.content.SharedPreferences

data class ActiveLiveWallpaperConfig(
    val id: String,
    val folderPath: String,
    val entryFile: String,
    val revision: Long
)

class ActiveWallpaperPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun setActiveLiveWallpaper(id: String, folderPath: String, entryFile: String) {
        prefs.edit()
            .putString(KEY_ID, id)
            .putString(KEY_FOLDER, folderPath)
            .putString(KEY_ENTRY, entryFile)
            .putLong(KEY_REVISION, System.currentTimeMillis())
            .apply()
    }

    fun bumpRevisionIfActive(id: String) {
        if (prefs.getString(KEY_ID, null) == id) {
            prefs.edit().putLong(KEY_REVISION, System.currentTimeMillis()).apply()
        }
    }

    fun clearIfActive(id: String) {
        if (prefs.getString(KEY_ID, null) == id) {
            prefs.edit().clear().apply()
        }
    }

    fun getActiveConfig(): ActiveLiveWallpaperConfig? {
        val id = prefs.getString(KEY_ID, null) ?: return null
        val folder = prefs.getString(KEY_FOLDER, null) ?: return null
        val entry = prefs.getString(KEY_ENTRY, null) ?: return null
        val rev = prefs.getLong(KEY_REVISION, 0L)
        return ActiveLiveWallpaperConfig(id = id, folderPath = folder, entryFile = entry, revision = rev)
    }

    fun getActiveId(): String? = prefs.getString(KEY_ID, null)

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    companion object {
        private const val PREFS_NAME = "zippaper_active_live_prefs"
        private const val KEY_ID = "active_wallpaper_id"
        private const val KEY_FOLDER = "active_folder_path"
        private const val KEY_ENTRY = "active_entry_file"
        private const val KEY_REVISION = "active_revision"
    }
}
