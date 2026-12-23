package com.nexusforge.studio

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import com.nexusforge.studio.attachments.AttachmentStore
import com.nexusforge.studio.attachments.ImageRules
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * Regression test for "images can't be attached": imports a real picture through the real importer on a device.
 * (An earlier version treated the null result of a bounds-only BitmapFactory decode as "couldn't open it", so
 * EVERY picture failed.)
 */
class AttachmentStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = AttachmentStore(context)

    private fun source(w: Int, h: Int, format: Bitmap.CompressFormat, ext: String, transparent: Boolean = false): Uri {
        val f = File.createTempFile("src", ".$ext", context.cacheDir)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(if (transparent) Color.TRANSPARENT else Color.rgb(200, 30, 30)) }
        FileOutputStream(f).use { bmp.compress(format, 90, it) }
        return Uri.fromFile(f)
    }

    private fun import(uri: Uri) = runBlocking { store.importImage(uri) }

    @Test fun aNormalPictureImports() {
        val r = import(source(800, 600, Bitmap.CompressFormat.JPEG, "jpg"))
        assertTrue(r.exceptionOrNull()?.message ?: "", r.isSuccess)
        val a = r.getOrThrow()
        assertTrue(File(a.path).exists())
        assertEquals("image/jpeg", a.mime)
        assertEquals(800, a.width); assertEquals(600, a.height)
        assertTrue(a.bytes in 1..ImageRules.MAX_BYTES)
    }

    @Test fun aLargePictureIsDownscaledToTheLongEdge() {
        val a = import(source(4000, 3000, Bitmap.CompressFormat.JPEG, "jpg")).getOrThrow()
        assertEquals(ImageRules.MAX_EDGE, maxOf(a.width, a.height))
        assertTrue(a.bytes <= ImageRules.MAX_BYTES)
    }

    @Test fun aPngWithTransparencyBecomesAnOpaqueJpeg() {
        val a = import(source(300, 300, Bitmap.CompressFormat.PNG, "png", transparent = true)).getOrThrow()
        assertTrue(a.name.endsWith(".jpg"))
        val back = android.graphics.BitmapFactory.decodeFile(a.path)
        assertFalse(back.hasAlpha() && back.getPixel(10, 10) == Color.TRANSPARENT)
    }

    @Test fun webpImports() {
        val fmt = if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
        assertTrue(import(source(200, 200, fmt, "webp")).isSuccess)
    }

    @Test fun metadataIsStripped() {
        val uri = source(400, 300, Bitmap.CompressFormat.JPEG, "jpg")
        ExifInterface(uri.path!!).apply { setAttribute(ExifInterface.TAG_GPS_LATITUDE, "1/1,2/1,3/1"); setAttribute(ExifInterface.TAG_MAKE, "TestCam"); saveAttributes() }
        val a = import(uri).getOrThrow()
        val exif = ExifInterface(a.path)
        assertNull(exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
        assertNull(exif.getAttribute(ExifInterface.TAG_MAKE))
    }

    @Test fun exifRotationIsApplied() {
        val uri = source(400, 200, Bitmap.CompressFormat.JPEG, "jpg")
        ExifInterface(uri.path!!).apply { setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString()); saveAttributes() }
        val a = import(uri).getOrThrow()
        assertEquals(200, a.width); assertEquals(400, a.height)
    }

    @Test fun aNonImageFailsWithAReadableReason() {
        val f = File.createTempFile("notimg", ".jpg", context.cacheDir).apply { writeText("this is not a picture") }
        val r = import(Uri.fromFile(f))
        assertTrue(r.isFailure)
        assertTrue(r.exceptionOrNull()!!.message!!.isNotBlank())
    }

    @Test fun deleteRemovesOnlyFilesInsideTheStore() {
        val a = import(source(100, 100, Bitmap.CompressFormat.JPEG, "jpg")).getOrThrow()
        val outside = File.createTempFile("keep", ".jpg", context.cacheDir)
        store.delete(a.copy(path = outside.absolutePath))
        assertTrue(outside.exists())
        store.delete(a)
        assertFalse(File(a.path).exists())
    }

    @Test fun textFilesImportAsCleanUtf8() {
        val f = File.createTempFile("T", ".kt", context.cacheDir).apply { writeText("\uFEFFfun main() {\r\n}\r\n") }
        val att = runBlocking { store.importText(Uri.fromFile(f), "Main.kt") }.getOrThrow()
        assertEquals("kotlin", att.language)
        assertEquals("fun main() {\n}\n", store.loadText(att))
    }

    @Test fun binaryFilesAreRefused() {
        val f = File.createTempFile("B", ".dat", context.cacheDir).apply { writeBytes(byteArrayOf(0, 1, 2, 3, 0, 5)) }
        assertTrue(runBlocking { store.importText(Uri.fromFile(f), "B.dat") }.isFailure)
    }
}
