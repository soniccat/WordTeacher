package com.aglushkov.wordteacher.shared.repository.article

import okio.ByteString.Companion.decodeHex
import okio.FileSystem
import okio.Path
import okio.buffer

internal enum class ArticleImageFormat { PNG, JPEG, GIF, WEBP }

internal fun FileSystem.completeImageFormat(path: Path, size: Long): ArticleImageFormat? {
    if (size < 12L) return null
    return openReadOnly(path).use { file ->
        val header = file.source().buffer().use { it.readByteString(12L) }
        val tail = file.source(size - 12L).buffer().use { it.readByteString(12L) }
        when {
            header.startsWith(pngSignature) && tail == pngEnd -> ArticleImageFormat.PNG
            header.startsWith(jpegSignature) && tail.endsWith(jpegEnd) -> ArticleImageFormat.JPEG
            (header.startsWith(gif87Signature) || header.startsWith(gif89Signature)) && tail[11] == 0x3B.toByte() ->
                ArticleImageFormat.GIF
            header.startsWith(riffSignature) && header.endsWith(webpSignature) -> {
                val riffLength = (4..7).fold(0L) { length, i ->
                    length or ((header[i].toLong() and 0xFF) shl ((i - 4) * 8))
                }
                ArticleImageFormat.WEBP.takeIf { riffLength + 8 == size }
            }
            else -> null
        }
    }
}

internal fun validArticleImageDimensions(width: Int, height: Int): Boolean =
    width in 1..8192 && height in 1..8192 && width.toLong() * height <= 24_000_000L

internal const val ARTICLE_IMAGE_DECODE_SIZE = 1536

private val pngSignature = "89504e470d0a1a0a".decodeHex()
private val pngEnd = "0000000049454e44ae426082".decodeHex()
private val jpegSignature = "ffd8ff".decodeHex()
private val jpegEnd = "ffd9".decodeHex()
private val gif87Signature = "474946383761".decodeHex()
private val gif89Signature = "474946383961".decodeHex()
private val riffSignature = "52494646".decodeHex()
private val webpSignature = "57454250".decodeHex()
