package com.zenkit.documents.domain

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

enum class TextEncoding(val displayName: String, val charsetName: String) {
    UTF_8("UTF-8", "UTF-8"),
    UTF_16_LE("UTF-16 LE", "UTF-16LE"),
    UTF_16_BE("UTF-16 BE", "UTF-16BE"),
    GB18030("GB18030", "GB18030"),
    ISO_8859_1("ISO-8859-1", "ISO-8859-1"),
}

data class TextDoc(
    val text: String,
    val encoding: TextEncoding,
    val truncated: Boolean,
)

/**
 * 轻量文本编码识别：BOM → 无 BOM 的 UTF-16 零字节启发 → UTF-8 严格校验 → GB18030 严格校验 → ISO-8859-1 兜底。
 * 面向国内常见文本文件（UTF-8 无 BOM、GBK/GB18030 记事本文件）。
 */
object EncodingDetector {
    const val DEFAULT_MAX_CHARS = 400_000

    private val GB18030: Charset = Charset.forName("GB18030")
    private val UTF_16LE: Charset = Charset.forName("UTF-16LE")
    private val UTF_16BE: Charset = Charset.forName("UTF-16BE")
    private val UTF_8: Charset = Charsets.UTF_8

    fun detect(bytes: ByteArray): TextEncoding {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return TextEncoding.UTF_8
        }
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return TextEncoding.UTF_16_LE
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return TextEncoding.UTF_16_BE
        }
        detectUtf16WithoutBom(bytes)?.let { return it }
        if (bytes.isEmpty()) return TextEncoding.UTF_8
        if (isValidUtf8(bytes)) return TextEncoding.UTF_8
        if (looksLikeGb18030(bytes)) return TextEncoding.GB18030
        return TextEncoding.ISO_8859_1
    }

    /**
     * 解码文本字节：默认自动识别编码；[forced] 非空时按用户指定的编码强制解码（容忍非法字节，
     * 以替换字符显示），用于自动识别错误时手动切换编码。
     */
    fun decode(
        bytes: ByteArray,
        maxChars: Int = DEFAULT_MAX_CHARS,
        forced: TextEncoding? = null,
    ): TextDoc {
        val encoding = forced ?: detect(bytes)
        val body = stripBom(bytes, encoding)
        val raw = decodeLenient(body, encoding)
        val normalized = normalizeNewlines(raw)
        val limit = maxChars.coerceAtLeast(0)
        val truncated = normalized.length > limit
        val text = if (truncated) safeDropSurrogate(normalized.substring(0, limit)) else normalized
        return TextDoc(text = text, encoding = encoding, truncated = truncated)
    }

    private fun detectUtf16WithoutBom(bytes: ByteArray): TextEncoding? {
        if (bytes.size < 4) return null
        val pairs = bytes.size / 2
        var evenZeros = 0
        var oddZeros = 0
        for (i in 0 until pairs * 2) {
            if (bytes[i] == 0.toByte()) {
                if (i % 2 == 0) evenZeros++ else oddZeros++
            }
        }
        if (oddZeros * 100 >= pairs * 60 && evenZeros * 100 <= pairs * 10) return TextEncoding.UTF_16_LE
        if (evenZeros * 100 >= pairs * 60 && oddZeros * 100 <= pairs * 10) return TextEncoding.UTF_16_BE
        return null
    }

    private fun isValidUtf8(bytes: ByteArray): Boolean {
        if (isStrictDecodable(bytes, UTF_8)) return true
        // 读取上限截断时末尾可能停在多字节字符中间，去掉 1–3 个尾部字节再试
        val trim = utf8TrailingIncompleteBytes(bytes)
        return trim in 1..3 && isStrictDecodable(bytes, UTF_8, bytes.size - trim)
    }

    private fun utf8TrailingIncompleteBytes(bytes: ByteArray): Int {
        val n = bytes.size
        if (n == 0) return 0
        var i = n - 1
        var continuation = 0
        while (i >= 0 && bytes[i].toInt() and 0xC0 == 0x80) {
            continuation++
            i--
            if (continuation > 3) return 0
        }
        if (i < 0) return 0
        val lead = bytes[i].toInt() and 0xFF
        val expected = when {
            lead and 0x80 == 0 -> 1
            lead and 0xE0 == 0xC0 -> 2
            lead and 0xF0 == 0xE0 -> 3
            lead and 0xF8 == 0xF0 -> 4
            else -> return 0
        }
        val actual = continuation + 1
        return if (actual < expected) actual else 0
    }

    private fun looksLikeGb18030(bytes: ByteArray): Boolean {
        val decoder = GB18030.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val text = try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            return false
        }
        if (text.isEmpty()) return true
        var suspicious = 0
        var sampled = 0
        for (ch in text) {
            sampled++
            val code = ch.code
            if (code < 0x20 && ch != '\n' && ch != '\r' && ch != '\t' && ch != '\u000C') suspicious++
            if (code == 0x7F) suspicious++
            if (sampled >= 4000) break
        }
        return suspicious * 50 <= sampled
    }

    private fun isStrictDecodable(bytes: ByteArray, charset: Charset, length: Int = bytes.size): Boolean {
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes, 0, length))
            true
        } catch (_: CharacterCodingException) {
            false
        }
    }

    private fun stripBom(bytes: ByteArray, encoding: TextEncoding): ByteArray {
        val offset = when {
            encoding == TextEncoding.UTF_8 && bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() -> 3

            encoding == TextEncoding.UTF_16_LE && bytes.size >= 2 &&
                bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> 2

            encoding == TextEncoding.UTF_16_BE && bytes.size >= 2 &&
                bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> 2

            else -> 0
        }
        return if (offset == 0) bytes else bytes.copyOfRange(offset, bytes.size)
    }

    private fun decodeLenient(bytes: ByteArray, encoding: TextEncoding): String {
        val charset = when (encoding) {
            TextEncoding.UTF_8 -> UTF_8
            TextEncoding.UTF_16_LE -> UTF_16LE
            TextEncoding.UTF_16_BE -> UTF_16BE
            TextEncoding.GB18030 -> GB18030
            TextEncoding.ISO_8859_1 -> Charsets.ISO_8859_1
        }
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
        return decoder.decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
    }

    private fun normalizeNewlines(text: String): String =
        text.replace("\r\n", "\n").replace('\r', '\n')

    private fun safeDropSurrogate(text: String): String =
        if (text.isNotEmpty() && text.last().isHighSurrogate()) text.dropLast(1) else text
}
