package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ExtractedWallpaperResult(
    val id: String,
    val title: String,
    val sourceFileName: String,
    val folderPath: String,
    val entryFile: String,
    val fileCount: Int,
    val sizeBytes: Long,
    val wallpaperType: String
)

data class EditableCodeFile(
    val relativePath: String,
    val displayName: String,
    val extension: String,
    val sizeBytes: Long
)

class ZipWallpaperExtractor(private val context: Context) {

    private val wallpapersRootDir: File
        get() = File(context.filesDir, "wallpapers").apply { mkdirs() }

    fun importZipFromUri(uri: Uri): Result<ExtractedWallpaperResult> {
        val displayName = queryFileName(uri) ?: "wallpaper_${System.currentTimeMillis()}.zip"
        val cleanTitle = displayName
            .substringBeforeLast('.')
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .ifBlank { "কাস্টম ওয়ালপেপার" }

        val packageId = UUID.randomUUID().toString()
        val destDir = File(wallpapersRootDir, packageId)

        return try {
            val inputStream = context.contentResolver.openInputStream(uri)
                ?: return Result.failure(IllegalArgumentException("ফাইলটি পড়া সম্ভব হয়নি"))

            inputStream.use { stream ->
                extractZipStreamSafely(
                    inputStream = stream,
                    packageId = packageId,
                    title = cleanTitle,
                    sourceFileName = displayName,
                    destDir = destDir
                )
            }
        } catch (e: Exception) {
            destDir.deleteRecursively()
            Result.failure(e)
        }
    }

    fun createFromFiles(
        id: String,
        title: String,
        sourceFileName: String,
        files: Map<String, String>
    ): ExtractedWallpaperResult {
        val destDir = File(wallpapersRootDir, id)
        if (destDir.exists()) {
            destDir.deleteRecursively()
        }
        destDir.mkdirs()

        val canonicalBase = destDir.canonicalPath
        var totalBytes = 0L
        var count = 0

        files.forEach { (relativePath, content) ->
            val sanitized = relativePath.trimStart('/').replace('\\', '/')
            val target = File(destDir, sanitized)
            val canonicalTarget = target.canonicalPath
            if (!canonicalTarget.startsWith(canonicalBase + File.separator)) {
                throw SecurityException("অবৈধ ফাইল পাথ শনাক্ত হয়েছে")
            }
            target.parentFile?.mkdirs()
            val bytes = content.toByteArray(Charsets.UTF_8)
            target.writeBytes(bytes)
            totalBytes += bytes.size
            count++
        }

        val resolved = resolveOrSynthesizeEntryPoint(destDir)
        return ExtractedWallpaperResult(
            id = id,
            title = title,
            sourceFileName = sourceFileName,
            folderPath = destDir.absolutePath,
            entryFile = resolved.entryRelativePath,
            fileCount = count,
            sizeBytes = totalBytes,
            wallpaperType = resolved.typeLabel
        )
    }

    fun listEditableFiles(folderPath: String): List<EditableCodeFile> {
        val baseDir = File(folderPath)
        if (!baseDir.exists() || !baseDir.isDirectory) return emptyList()
        val canonicalBase = baseDir.canonicalPath

        return baseDir.walkTopDown()
            .filter { it.isFile }
            .filter { file ->
                val ext = file.extension.lowercase()
                ext in EDITABLE_EXTENSIONS && file.length() <= MAX_EDITOR_FILE_BYTES
            }
            .mapNotNull { file ->
                val canonicalFile = file.canonicalPath
                if (!canonicalFile.startsWith(canonicalBase + File.separator)) return@mapNotNull null
                val rel = canonicalFile.removePrefix(canonicalBase + File.separator).replace('\\', '/')
                EditableCodeFile(
                    relativePath = rel,
                    displayName = file.name,
                    extension = file.extension.lowercase(),
                    sizeBytes = file.length()
                )
            }
            .sortedWith(
                compareBy<EditableCodeFile> {
                    when {
                        it.relativePath.equals("index.html", ignoreCase = true) -> 0
                        it.extension == "html" || it.extension == "htm" -> 1
                        it.extension == "css" -> 2
                        it.extension == "js" -> 3
                        it.extension == "svg" -> 4
                        else -> 5
                    }
                }.thenBy { it.relativePath }
            )
            .toList()
    }

    fun readFileSafely(folderPath: String, relativePath: String): Result<String> {
        return runCatching {
            val file = resolveConfinedFile(folderPath, relativePath)
            if (!file.exists() || !file.isFile) {
                throw IllegalArgumentException("ফাইলটি পাওয়া যায়নি")
            }
            if (file.length() > MAX_EDITOR_FILE_BYTES) {
                throw IllegalArgumentException("ফাইলটি এডিটরের জন্য অনেক বড়")
            }
            file.readText(Charsets.UTF_8)
        }
    }

    fun writeFileSafely(folderPath: String, relativePath: String, content: String): Result<Pair<Long, Int>> {
        return runCatching {
            val file = resolveConfinedFile(folderPath, relativePath)
            val ext = file.extension.lowercase()
            if (ext in BLOCKED_EXTENSIONS) {
                throw SecurityException("এই ধরনের ফাইল সংরক্ষণ অনুমোদিত নয়")
            }
            file.parentFile?.mkdirs()
            file.writeText(content, Charsets.UTF_8)

            val baseDir = File(folderPath)
            val allFiles = baseDir.walkTopDown().filter { it.isFile }.toList()
            val totalSize = allFiles.sumOf { it.length() }
            Pair(totalSize, allFiles.size)
        }
    }

    fun exportFolderToZipUri(folderPath: String, targetUri: Uri): Result<Unit> {
        return runCatching {
            val baseDir = File(folderPath)
            if (!baseDir.exists() || !baseDir.isDirectory) {
                throw IllegalArgumentException("সোর্স ফোল্ডার পাওয়া যায়নি")
            }
            val canonicalBase = baseDir.canonicalPath
            val outStream = context.contentResolver.openOutputStream(targetUri)
                ?: throw IllegalStateException("আউটপুট ফাইল খোলা যায়নি")

            outStream.use { rawOut ->
                ZipOutputStream(BufferedOutputStream(rawOut)).use { zos ->
                    baseDir.walkTopDown()
                        .filter { it.isFile }
                        .forEach { file ->
                            val canonicalFile = file.canonicalPath
                            if (canonicalFile.startsWith(canonicalBase + File.separator)) {
                                val relPath = canonicalFile
                                    .removePrefix(canonicalBase + File.separator)
                                    .replace('\\', '/')
                                zos.putNextEntry(ZipEntry(relPath))
                                file.inputStream().use { it.copyTo(zos) }
                                zos.closeEntry()
                            }
                        }
                }
            }
        }
    }

    fun deletePackageFolder(folderPath: String) {
        runCatching {
            val rootCanonical = wallpapersRootDir.canonicalPath
            val target = File(folderPath)
            val targetCanonical = target.canonicalPath
            if (targetCanonical.startsWith(rootCanonical + File.separator)) {
                target.deleteRecursively()
            }
        }
    }

    fun resolveConfinedFile(folderPath: String, relativePath: String): File {
        val baseDir = File(folderPath)
        val canonicalBase = baseDir.canonicalPath
        val cleanRel = relativePath.trimStart('/').replace('\\', '/')
        val candidate = File(baseDir, cleanRel)
        val canonicalCandidate = candidate.canonicalPath
        if (!canonicalCandidate.startsWith(canonicalBase + File.separator)) {
            throw SecurityException("অননুমোদিত ফাইল পাথ অ্যাক্সেস ব্লক করা হয়েছে")
        }
        return candidate
    }

    private fun extractZipStreamSafely(
        inputStream: InputStream,
        packageId: String,
        title: String,
        sourceFileName: String,
        destDir: File
    ): Result<ExtractedWallpaperResult> {
        destDir.mkdirs()
        val canonicalDestRoot = destDir.canonicalPath

        var extractedCount = 0
        var totalBytes = 0L
        var blockedExecutableFound = false
        val buffer = ByteArray(8192)

        ZipInputStream(BufferedInputStream(inputStream)).use { zis ->
            var entry: ZipEntry? = zis.nextEntry
            while (entry != null) {
                val rawName = entry.name.replace('\\', '/')

                // Skip macOS archive metadata and empty entries
                if (rawName.isBlank() ||
                    rawName.startsWith("__MACOSX/") ||
                    rawName.contains("/__MACOSX/") ||
                    rawName.endsWith(".DS_Store")
                ) {
                    zis.closeEntry()
                    entry = zis.nextEntry
                    continue
                }

                if (extractedCount >= MAX_ENTRIES) {
                    destDir.deleteRecursively()
                    return Result.failure(
                        IllegalArgumentException("ZIP ফাইলে সর্বাধিক ${MAX_ENTRIES}টির বেশি ফাইল অনুমোদিত নয়")
                    )
                }

                val outFile = File(destDir, rawName)
                val canonicalOut = outFile.canonicalPath
                if (!canonicalOut.startsWith(canonicalDestRoot + File.separator)) {
                    destDir.deleteRecursively()
                    return Result.failure(
                        SecurityException("অনিরাপদ পাথ (Zip Slip) শনাক্ত হওয়ায় ইম্পোর্ট বাতিল করা হয়েছে")
                    )
                }

                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    val ext = outFile.extension.lowercase()
                    if (ext in BLOCKED_EXTENSIONS) {
                        blockedExecutableFound = true
                        zis.closeEntry()
                        entry = zis.nextEntry
                        continue
                    }

                    outFile.parentFile?.mkdirs()
                    var entryBytes = 0L
                    BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
                        while (true) {
                            val read = zis.read(buffer)
                            if (read == -1) break
                            entryBytes += read
                            totalBytes += read
                            if (entryBytes > MAX_SINGLE_FILE_BYTES || totalBytes > MAX_TOTAL_BYTES) {
                                destDir.deleteRecursively()
                                return Result.failure(
                                    IllegalArgumentException("ZIP ফাইলের আনকম্প্রেসড সাইজ সীমা (২৫ MB) অতিক্রম করেছে")
                                )
                            }
                            bos.write(buffer, 0, read)
                        }
                    }
                    extractedCount++
                }

                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (extractedCount == 0) {
            destDir.deleteRecursively()
            val msg = if (blockedExecutableFound) {
                "নিরাপত্তার কারণে এক্সিকিউটেবল ফাইল (.dex/.jar/.so) সমর্থিত নয়। অনুগ্রহ করে HTML/CSS/JS/SVG যুক্ত ZIP দিন।"
            } else {
                "এই ZIP ফাইলে কোনো বৈধ কোড বা ওয়ালপেপার ফাইল পাওয়া যায়নি"
            }
            return Result.failure(IllegalArgumentException(msg))
        }

        // Unwrap single top-level directory if the user zipped a folder directly
        flattenSingleTopFolderIfNeeded(destDir)

        val resolved = try {
            resolveOrSynthesizeEntryPoint(destDir)
        } catch (e: Exception) {
            destDir.deleteRecursively()
            return Result.failure(e)
        }

        val finalFiles = destDir.walkTopDown().filter { it.isFile }.toList()
        return Result.success(
            ExtractedWallpaperResult(
                id = packageId,
                title = title,
                sourceFileName = sourceFileName,
                folderPath = destDir.absolutePath,
                entryFile = resolved.entryRelativePath,
                fileCount = finalFiles.size,
                sizeBytes = finalFiles.sumOf { it.length() },
                wallpaperType = resolved.typeLabel
            )
        )
    }

    private fun flattenSingleTopFolderIfNeeded(destDir: File) {
        val children = destDir.listFiles() ?: return
        if (children.size == 1 && children[0].isDirectory) {
            val singleDir = children[0]
            val innerFiles = singleDir.listFiles() ?: return
            for (child in innerFiles) {
                val target = File(destDir, child.name)
                if (!target.exists()) {
                    child.renameTo(target)
                }
            }
            if (singleDir.listFiles().isNullOrEmpty()) {
                singleDir.delete()
            }
        }
    }

    private data class EntryResolution(val entryRelativePath: String, val typeLabel: String)

    private fun resolveOrSynthesizeEntryPoint(destDir: File): EntryResolution {
        val canonicalBase = destDir.canonicalPath
        val files = destDir.walkTopDown()
            .filter { it.isFile }
            .map { file ->
                val rel = file.canonicalPath
                    .removePrefix(canonicalBase + File.separator)
                    .replace('\\', '/')
                rel to file
            }
            .toList()

        // 1. Exact root index.html / index.htm
        files.firstOrNull { (rel, _) ->
            rel.equals("index.html", ignoreCase = true) || rel.equals("index.htm", ignoreCase = true)
        }?.let { (rel, _) ->
            return EntryResolution(rel, TYPE_HTML_LIVE)
        }

        // 2. Any nested index.html
        files.firstOrNull { (rel, _) ->
            rel.endsWith("/index.html", ignoreCase = true) || rel.endsWith("/index.htm", ignoreCase = true)
        }?.let { (rel, _) ->
            return EntryResolution(rel, TYPE_HTML_LIVE)
        }

        // 3. Any .html or .htm file
        files.firstOrNull { (rel, _) ->
            rel.endsWith(".html", ignoreCase = true) || rel.endsWith(".htm", ignoreCase = true)
        }?.let { (rel, _) ->
            return EntryResolution(rel, TYPE_HTML_LIVE)
        }

        // 4. Standalone SVG artwork
        val svgFiles = files.filter { (rel, _) -> rel.endsWith(".svg", ignoreCase = true) }
        if (svgFiles.isNotEmpty()) {
            val primarySvg = svgFiles.first().first
            val shellHtml = buildSvgWrapperHtml(primarySvg)
            File(destDir, GENERATED_ENTRY_NAME).writeText(shellHtml, Charsets.UTF_8)
            return EntryResolution(GENERATED_ENTRY_NAME, TYPE_SVG_ART)
        }

        // 5. Standalone JS and/or CSS files (auto-wrap into a canvas/DOM runner!)
        val cssFiles = files.filter { (rel, _) -> rel.endsWith(".css", ignoreCase = true) }
        val jsFiles = files.filter { (rel, _) -> rel.endsWith(".js", ignoreCase = true) }
        if (cssFiles.isNotEmpty() || jsFiles.isNotEmpty()) {
            val shellHtml = buildScriptStyleWrapperHtml(
                cssFiles = cssFiles.map { it.first },
                jsFiles = jsFiles.map { it.first }
            )
            File(destDir, GENERATED_ENTRY_NAME).writeText(shellHtml, Charsets.UTF_8)
            return EntryResolution(GENERATED_ENTRY_NAME, TYPE_JS_CANVAS)
        }

        // 6. Image-only ZIP -> animated subtle Ken Burns wallpaper gallery
        val imageFiles = files.filter { (rel, _) ->
            val ext = rel.substringAfterLast('.', "").lowercase()
            ext in IMAGE_EXTENSIONS
        }
        if (imageFiles.isNotEmpty()) {
            val shellHtml = buildImageSlideshowHtml(imageFiles.map { it.first })
            File(destDir, GENERATED_ENTRY_NAME).writeText(shellHtml, Charsets.UTF_8)
            return EntryResolution(GENERATED_ENTRY_NAME, TYPE_MEDIA_PACK)
        }

        throw IllegalArgumentException(
            "ZIP-এর ভেতরে index.html, CSS, JS, SVG অথবা কোনো ছবি পাওয়া যায়নি"
        )
    }

    private fun buildSvgWrapperHtml(svgPath: String): String {
        val safeSrc = escapeHtmlAttribute(svgPath)
        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
              <style>
                * { margin: 0; padding: 0; box-sizing: border-box; }
                html, body { width: 100%; height: 100%; overflow: hidden; background: #0A0D14; display: flex; align-items: center; justify-content: center; }
                img { width: 100vw; height: 100vh; object-fit: cover; }
              </style>
            </head>
            <body>
              <img src="$safeSrc" alt="SVG Wallpaper" />
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildScriptStyleWrapperHtml(cssFiles: List<String>, jsFiles: List<String>): String {
        val cssLinks = cssFiles.joinToString("\n") { path ->
            """  <link rel="stylesheet" href="${escapeHtmlAttribute(path)}" />"""
        }
        val jsScripts = jsFiles.joinToString("\n") { path ->
            """  <script src="${escapeHtmlAttribute(path)}"></script>"""
        }
        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
              <style>
                * { margin: 0; padding: 0; box-sizing: border-box; }
                html, body { width: 100%; height: 100%; overflow: hidden; background: #0A0D14; }
                canvas { display: block; width: 100vw; height: 100vh; }
              </style>
            $cssLinks
            </head>
            <body>
              <canvas id="canvas"></canvas>
              <div id="app"></div>
            $jsScripts
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildImageSlideshowHtml(imagePaths: List<String>): String {
        val jsonArray = imagePaths.joinToString(",") { path ->
            "\"${path.replace("\\", "\\\\").replace("\"", "\\\"")}\""
        }
        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
              <style>
                * { margin: 0; padding: 0; box-sizing: border-box; }
                html, body { width: 100%; height: 100%; overflow: hidden; background: #0A0D14; }
                .slide { position: fixed; inset: 0; background-size: cover; background-position: center; opacity: 0; transform: scale(1.04); transition: opacity 1.4s ease, transform 7s ease; }
                .slide.active { opacity: 1; transform: scale(1.12); }
              </style>
            </head>
            <body>
              <div id="stage"></div>
              <script>
                const images = [$jsonArray];
                const stage = document.getElementById('stage');
                const nodes = images.map(src => {
                  const el = document.createElement('div');
                  el.className = 'slide';
                  el.style.backgroundImage = 'url("' + src + '")';
                  stage.appendChild(el);
                  return el;
                });
                let idx = 0;
                if (nodes.length > 0) {
                  nodes[0].classList.add('active');
                  if (nodes.length > 1) {
                    setInterval(() => {
                      nodes[idx].classList.remove('active');
                      idx = (idx + 1) % nodes.length;
                      nodes[idx].classList.add('active');
                    }, 6000);
                  }
                }
              </script>
            </body>
            </html>
        """.trimIndent()
    }

    private fun escapeHtmlAttribute(value: String): String {
        return value
            .replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
    }

    private fun queryFileName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    companion object {
        const val TYPE_HTML_LIVE = "HTML5 / JS"
        const val TYPE_SVG_ART = "SVG Vector"
        const val TYPE_JS_CANVAS = "JS / CSS"
        const val TYPE_MEDIA_PACK = "Image Pack"

        private const val GENERATED_ENTRY_NAME = "_zippaper_entry.html"
        private const val MAX_ENTRIES = 300
        private const val MAX_TOTAL_BYTES = 25L * 1024L * 1024L
        private const val MAX_SINGLE_FILE_BYTES = 10L * 1024L * 1024L
        private const val MAX_EDITOR_FILE_BYTES = 512L * 1024L

        private val BLOCKED_EXTENSIONS = setOf(
            "dex", "jar", "apk", "so", "class", "odex", "vdex", "elf", "exe", "dll", "sh"
        )

        private val EDITABLE_EXTENSIONS = setOf(
            "html", "htm", "css", "js", "svg", "json", "glsl", "frag", "vert", "txt"
        )

        private val IMAGE_EXTENSIONS = setOf(
            "png", "jpg", "jpeg", "webp", "gif", "bmp"
        )
    }
}
