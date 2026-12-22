package dev.rankedgym

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

const val MAX_EXCHANGE_INPUT_BYTES25 = 256_000

/** The size reported by a remote document provider is not trusted. Caller owns the stream. */
fun readExchangeInput25(input: InputStream, limit: Int = MAX_EXCHANGE_INPUT_BYTES25): String {
    require(limit in 1..MAX_EXCHANGE_INPUT_BYTES25)
    val out = ByteArrayOutputStream(minOf(8192, limit))
    val chunk = ByteArray(8192)
    while (true) {
        val n = input.read(chunk, 0, minOf(chunk.size, limit + 1 - out.size()))
        if (n < 0) break
        require(n > 0 && n <= limit - out.size()) { "size" }
        out.write(chunk, 0, n)
    }
    return Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(out.toByteArray())).toString()
}

/** No partial text is imported: an oversize paste invalidates any previous preview. */
fun fitsExchangeInput25(text: String): Boolean {
    if (text.length > MAX_EXCHANGE_INPUT_BYTES25) return false
    var bytes = 0
    var i = 0
    while (i < text.length) {
        val ch = text[i++]
        bytes += when {
            ch.code < 128 -> 1
            ch.code < 2048 -> 2
            ch.isHighSurrogate() -> {
                if (i == text.length || !text[i++].isLowSurrogate()) return false
                4
            }
            ch.isLowSurrogate() -> return false
            else -> 3
        }
        if (bytes > MAX_EXCHANGE_INPUT_BYTES25) return false
    }
    return true
}
