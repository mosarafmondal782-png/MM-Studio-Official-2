package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "wallpapers")
data class WallpaperEntity(
    @PrimaryKey val id: String,
    val title: String,
    val sourceFileName: String,
    val folderPath: String,
    val entryFile: String,
    val fileCount: Int,
    val sizeBytes: Long,
    val wallpaperType: String,
    val accentHex: String,
    val isBuiltIn: Boolean,
    val createdAt: Long = System.currentTimeMillis()
)
