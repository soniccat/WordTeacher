package com.aglushkov.wordteacher.shared.repository.book

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import okio.Buffer
import okio.Path
import java.io.ByteArrayOutputStream

private const val THUMBNAIL_ID = "\u0000cover"
internal val BOOK_BITMAP_TYPES = setOf("image/png", "image/jpeg", "image/webp", "image/gif", "image/bmp")

internal suspend fun makeBookThumbnail(path: Path, sink: BookImportSink): String? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path.toString(), bounds)
    val largest = maxOf(bounds.outWidth, bounds.outHeight)
    if (minOf(bounds.outWidth, bounds.outHeight) < 1 || largest > 65_536) return null
    var sample = 1
    while (largest / sample > 768) sample *= 2
    val bitmap = BitmapFactory.decodeFile(path.toString(), BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return null
    try {
        val scale = minOf(1f, 256f / maxOf(bitmap.width, bitmap.height))
        val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
        val thumbnail = Bitmap.createScaledBitmap(bitmap, width, height, true)
        try {
            val bytes = ByteArrayOutputStream()
            if (!thumbnail.compress(Bitmap.CompressFormat.PNG, 100, bytes)) return null
            sink.asset(THUMBNAIL_ID, null, "image/png", width, height) { Buffer().write(bytes.toByteArray()) }
            return THUMBNAIL_ID
        } finally {
            if (thumbnail != bitmap) thumbnail.recycle()
        }
    } finally {
        bitmap.recycle()
    }
}

