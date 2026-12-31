package com.aglushkov.wordteacher.shared.repository.book

import okio.Path
import java.io.InputStreamReader
import java.io.PushbackInputStream
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

internal fun textBookReader(path: Path, charsetName: String?): InputStreamReader {
    val stream = PushbackInputStream(path.toFile().inputStream().buffered(), 4)
    try {
        val prefix = ByteArray(4)
        val count = stream.read(prefix).coerceAtLeast(0)
        fun startsWith(vararg signature: Int) = count >= signature.size &&
            signature.indices.all { (prefix[it].toInt() and 0xff) == signature[it] }
        val (encoding, skip) = when {
            startsWith(0x00, 0x00, 0xfe, 0xff) -> "UTF-32BE" to 4
            startsWith(0xff, 0xfe, 0x00, 0x00) -> "UTF-32LE" to 4
            startsWith(0xef, 0xbb, 0xbf) -> "UTF-8" to 3
            startsWith(0xfe, 0xff) -> "UTF-16BE" to 2
            startsWith(0xff, 0xfe) -> "UTF-16LE" to 2
            else -> (charsetName ?: "UTF-8") to 0
        }
        stream.unread(prefix, skip, count - skip)
        val charset = try {
            Charset.forName(encoding)
        } catch (_: IllegalArgumentException) {
            textEncodingError()
        }
        val decoder = charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return InputStreamReader(stream, decoder)
    } catch (error: Exception) {
        stream.close()
        throw error
    }
}

internal fun checkTextBookCharacter(character: Char) {
    if (character < ' ' && character !in "\t\r\n\u000c") {
        throw BookImportException(BookImportException.Reason.CORRUPT, "The book contains invalid text characters")
    }
}

internal fun textEncodingError(cause: CharacterCodingException? = null): Nothing =
    throw BookImportException(BookImportException.Reason.TEXT_ENCODING, "Could not decode the book text", cause)

internal fun textBookLimit(message: String): Nothing =
    throw BookImportException(BookImportException.Reason.LIMIT_EXCEEDED, message)
