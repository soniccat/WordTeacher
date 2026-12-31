package com.aglushkov.wordteacher.shared.repository.book

import okio.BufferedSink
import okio.FileSystem
import okio.Path
import okio.buffer
import okio.source
import org.xml.sax.Attributes
import java.util.Base64

/** Keeps one decoded image stream in flight when publishing embedded binaries. */
internal class Fb2Assets(path: Path) {
    private data class Image(val id: String, val mime: String, val encodedFile: Path)

    private val directory = checkNotNull(path.parent) / "fb2-binaries"
    private val fs = FileSystem.SYSTEM
    private val images = linkedMapOf<String, Image>()
    private var output: BufferedSink? = null
    private var length = 0

    fun start(attributes: Attributes) {
        val mime = attributes.getValue("content-type")?.substringBefore(';')?.trim()?.lowercase() ?: return
        if (mime !in BOOK_BITMAP_TYPES && mime != "image/svg+xml") return
        val id = attributes.getValue("id")?.takeIf { it.length in 1..2048 }?.let(::fb2AssetId) ?: return
        if (id in images) corruptFb2("Duplicate FictionBook image ID")
        if (images.size >= 1024) fb2Limit("Too many FictionBook images")
        fs.createDirectories(directory)
        val file = directory / images.size.toString()
        output = fs.sink(file, mustCreate = true).buffer()
        length = 0
        images[id] = Image(id, mime, file)
    }

    fun text(chars: CharArray, start: Int, count: Int) {
        val sink = output ?: return
        length += count
        if (length > 32 * 1024 * 1024) fb2Limit("A FictionBook image exceeds the size limit")
        for (index in start until start + count) {
            val char = chars[index]
            if (char in 'A'..'Z' || char in 'a'..'z' || char in '0'..'9' || char == '+' || char == '/' || char == '=') {
                sink.writeByte(char.code)
            } else if (char != ' ' && char != '\t' && char != '\r' && char != '\n') {
                corruptFb2("Invalid FictionBook image encoding")
            }
        }
    }

    fun end() {
        output?.close()
        output = null
    }

    suspend fun publish(coverId: String?, sink: BookImportSink): String? {
        var cover: String? = null
        for ((index, image) in images.values.withIndex()) {
            val staged = sink.asset(image.id, null, image.mime) {
                Base64.getDecoder().wrap(image.encodedFile.toFile().inputStream().buffered()).source()
            }
            fs.delete(image.encodedFile)
            if (image.id == coverId) {
                cover = if (image.mime in BOOK_BITMAP_TYPES) makeBookThumbnail(staged, sink) ?: image.id else image.id
            }
            sink.progress(0.75f + 0.24f * (index + 1) / images.size)
        }
        return cover
    }

    fun close() {
        try {
            end()
        } finally {
            fs.deleteRecursively(directory)
        }
    }
}
