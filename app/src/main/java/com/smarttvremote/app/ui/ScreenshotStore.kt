package com.smarttvremote.app.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Saves a real TV frame captured in the live screen viewer to the phone as a
 * PNG. On Android 10+ it lands in Pictures/Smart TV Remote through MediaStore
 * (no storage permission needed); older versions use the app's external
 * Pictures folder, which also needs no permission.
 */
object ScreenshotStore {
    private val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

    fun save(context: Context, frame: Bitmap): Result<String> = runCatching {
        val name = "tv-screen-${LocalDateTime.now().format(stamp)}.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveToGallery(context, frame, name)
            "Screenshot saved to Pictures/Smart TV Remote"
        } else {
            val pictures = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                ?: context.filesDir
            val dir = File(pictures, "Smart TV Remote").apply { mkdirs() }
            val file = File(dir, name)
            FileOutputStream(file).use { out ->
                check(frame.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    "Couldn't encode the frame."
                }
            }
            "Screenshot saved to ${file.absolutePath}"
        }
    }

    private fun saveToGallery(context: Context, frame: Bitmap, name: String) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_PICTURES}/Smart TV Remote",
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Gallery is unavailable.")
        try {
            val out = resolver.openOutputStream(uri) ?: error("Couldn't open the gallery.")
            out.use { stream ->
                check(frame.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    "Couldn't encode the frame."
                }
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }
}
