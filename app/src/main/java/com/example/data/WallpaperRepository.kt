package com.example.data

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class WallpaperRepository(
    private val dao: WallpaperDao,
    private val extractor: ZipWallpaperExtractor,
    private val activePrefs: ActiveWallpaperPrefs
) {
    val allWallpapers: Flow<List<WallpaperEntity>> = dao.observeAll()

    suspend fun ensureBuiltInTemplatesSeeded() = withContext(Dispatchers.IO) {
        val accentPalette = listOf("#22D3EE", "#818CF8", "#FBBF24")
        val existingCount = dao.count()
        if (existingCount == 0) {
            BuiltInTemplates.starterPackages.forEachIndexed { idx, spec ->
                val extracted = extractor.createFromFiles(
                    id = spec.id,
                    title = spec.title,
                    sourceFileName = spec.sourceFileName,
                    files = spec.files
                )
                dao.insert(
                    WallpaperEntity(
                        id = extracted.id,
                        title = extracted.title,
                        sourceFileName = extracted.sourceFileName,
                        folderPath = extracted.folderPath,
                        entryFile = extracted.entryFile,
                        fileCount = extracted.fileCount,
                        sizeBytes = extracted.sizeBytes,
                        wallpaperType = extracted.wallpaperType,
                        accentHex = spec.accentHex.ifBlank { accentPalette[idx % accentPalette.size] },
                        isBuiltIn = true,
                        createdAt = System.currentTimeMillis() - (idx * 1000L)
                    )
                )
            }
            // Pre-select first template for live wallpaper service if none set yet
            if (activePrefs.getActiveConfig() == null) {
                val first = dao.getById(BuiltInTemplates.starterPackages.first().id)
                if (first != null) {
                    activePrefs.setActiveLiveWallpaper(first.id, first.folderPath, first.entryFile)
                }
            }
        }
    }

    suspend fun importZip(uri: Uri): Result<WallpaperEntity> = withContext(Dispatchers.IO) {
        val result = extractor.importZipFromUri(uri)
        result.map { extracted ->
            val accents = listOf("#22D3EE", "#818CF8", "#10B981", "#FBBF24", "#FB7185")
            val chosenAccent = accents[Math.abs(extracted.id.hashCode()) % accents.size]
            val entity = WallpaperEntity(
                id = extracted.id,
                title = extracted.title,
                sourceFileName = extracted.sourceFileName,
                folderPath = extracted.folderPath,
                entryFile = extracted.entryFile,
                fileCount = extracted.fileCount,
                sizeBytes = extracted.sizeBytes,
                wallpaperType = extracted.wallpaperType,
                accentHex = chosenAccent,
                isBuiltIn = false,
                createdAt = System.currentTimeMillis()
            )
            dao.insert(entity)
            entity
        }
    }

    suspend fun createCustomCodePackage(title: String): WallpaperEntity = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim().ifBlank { "কাস্টম কোড ওয়ালপেপার" }
        val id = "custom_${UUID.randomUUID()}"
        val extracted = extractor.createFromFiles(
            id = id,
            title = cleanTitle,
            sourceFileName = "${cleanTitle.lowercase().replace(' ', '_')}.zip",
            files = mapOf("index.html" to BuiltInTemplates.createBlankStarterHtml(cleanTitle))
        )
        val entity = WallpaperEntity(
            id = extracted.id,
            title = extracted.title,
            sourceFileName = extracted.sourceFileName,
            folderPath = extracted.folderPath,
            entryFile = extracted.entryFile,
            fileCount = extracted.fileCount,
            sizeBytes = extracted.sizeBytes,
            wallpaperType = extracted.wallpaperType,
            accentHex = "#22D3EE",
            isBuiltIn = false,
            createdAt = System.currentTimeMillis()
        )
        dao.insert(entity)
        entity
    }

    suspend fun listEditableFiles(wallpaper: WallpaperEntity): List<EditableCodeFile> =
        withContext(Dispatchers.IO) {
            extractor.listEditableFiles(wallpaper.folderPath)
        }

    suspend fun readCodeFile(wallpaper: WallpaperEntity, relativePath: String): Result<String> =
        withContext(Dispatchers.IO) {
            extractor.readFileSafely(wallpaper.folderPath, relativePath)
        }

    suspend fun saveCodeFile(
        wallpaper: WallpaperEntity,
        relativePath: String,
        content: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        extractor.writeFileSafely(wallpaper.folderPath, relativePath, content).map { (size, count) ->
            dao.updateStats(wallpaper.id, sizeBytes = size, fileCount = count)
            activePrefs.bumpRevisionIfActive(wallpaper.id)
        }
    }

    suspend fun exportSampleZip(targetUri: Uri, preferredFolderPath: String?): Result<Unit> =
        withContext(Dispatchers.IO) {
            val folder = preferredFolderPath?.takeIf { File(it).exists() }
                ?: dao.getById(BuiltInTemplates.starterPackages.first().id)?.folderPath
                ?: return@withContext Result.failure(IllegalStateException("কোনো স্যাম্পল প্যাকেজ পাওয়া যায়নি"))
            extractor.exportFolderToZipUri(folder, targetUri)
        }

    suspend fun deleteWallpaper(wallpaper: WallpaperEntity) = withContext(Dispatchers.IO) {
        dao.deleteById(wallpaper.id)
        extractor.deletePackageFolder(wallpaper.folderPath)
        activePrefs.clearIfActive(wallpaper.id)
    }

    fun markAsActiveLiveWallpaper(wallpaper: WallpaperEntity) {
        activePrefs.setActiveLiveWallpaper(wallpaper.id, wallpaper.folderPath, wallpaper.entryFile)
    }

    fun getActiveLiveWallpaperId(): String? = activePrefs.getActiveId()
}
