package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.ZipWallpaperExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("ZipPaper", appName)
    }

    @Test
    fun `zip extractor imports html package and blocks zip slip`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val extractor = ZipWallpaperExtractor(context)

        // 1. Valid HTML ZIP
        val validZip = File(context.cacheDir, "sample_valid.zip")
        ZipOutputStream(FileOutputStream(validZip)).use { zos ->
            zos.putNextEntry(ZipEntry("my_theme/index.html"))
            zos.write("<html><body>Hello Wallpaper</body></html>".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("my_theme/style.css"))
            zos.write("body { background: #000; }".toByteArray())
            zos.closeEntry()
        }

        val okResult = extractor.importZipFromUri(Uri.fromFile(validZip))
        assertTrue("Valid ZIP should import cleanly", okResult.isSuccess)
        val extracted = okResult.getOrThrow()
        assertEquals("index.html", extracted.entryFile)
        assertEquals(2, extracted.fileCount)

        // 2. Malicious Zip Slip archive should fail
        val evilZip = File(context.cacheDir, "evil_slip.zip")
        ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../../escaped.html"))
            zos.write("bad".toByteArray())
            zos.closeEntry()
        }

        val slipResult = extractor.importZipFromUri(Uri.fromFile(evilZip))
        assertTrue("Zip Slip archive must be rejected", slipResult.isFailure)

        // 3. Executable-only (.dex) archive should be blocked
        val dexZip = File(context.cacheDir, "blocked_dex.zip")
        ZipOutputStream(FileOutputStream(dexZip)).use { zos ->
            zos.putNextEntry(ZipEntry("classes.dex"))
            zos.write(byteArrayOf(1, 2, 3, 4))
            zos.closeEntry()
        }

        val dexResult = extractor.importZipFromUri(Uri.fromFile(dexZip))
        assertTrue("Executable-only ZIP must be rejected", dexResult.isFailure)
    }
}
