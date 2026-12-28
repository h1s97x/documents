package com.zenkit.documents.domain

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/** DOCX 结构异常（不是 zip、缺少正文、正文过大等），由 UI 层转换为「无法读取」。 */
class DocxFormatException(message: String) : Exception(message)

data class ExtractedText(
    val text: String,
    val truncated: Boolean,
)

/**
 * 从 .docx（OOXML）中提取纯文本：读取 word/document.xml，按段落换行、制表符与换行符还原，
 * 解码 XML 实体。表格单元格合并为空格分隔、行按段落换行，不保留样式、图片与表格结构。
 */
object DocxTextExtractor {
    const val MAX_XML_BYTES = 8 * 1024 * 1024
    const val DEFAULT_MAX_CHARS = 400_000

    fun extract(
        input: InputStream,
        maxChars: Int = DEFAULT_MAX_CHARS,
        maxXmlBytes: Int = MAX_XML_BYTES,
    ): ExtractedText {
        val xml = readDocumentXml(input, maxXmlBytes) ?: throw DocxFormatException("缺少 word/document.xml")
        return extractXml(xml, maxChars)
    }

    private fun readDocumentXml(input: InputStream, maxXmlBytes: Int): String? {
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.name.equals("word/document.xml", ignoreCase = true)) {
                    val buffer = ByteArray(16 * 1024)
                    val out = ByteArrayOutputStream()
                    var total = 0
                    while (true) {
                        val read = zip.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > maxXmlBytes) throw DocxFormatException("文档正文过大")
                        out.write(buffer, 0, read)
                    }
                    return out.toString(Charsets.UTF_8.name())
                }
                entry = zip.nextEntry
            }
        }
        return null
    }

    fun extractXml(xml: String, maxChars: Int = DEFAULT_MAX_CHARS): ExtractedText {
        val out = StringBuilder()
        var truncated = false

        fun append(text: String) {
            if (truncated) return
            val remaining = maxChars - out.length
            if (remaining <= 0) {
                truncated = true
                return
            }
            if (text.length > remaining) {
                out.append(text, 0, remaining)
                truncated = true
            } else {
                out.append(text)
            }
        }

        var inText = false
        var i = 0
        val n = xml.length
        while (i < n && !truncated) {
            val lt = xml.indexOf('<', i)
            if (lt < 0) {
                if (inText) append(decodeEntities(xml.substring(i)))
                break
            }
            if (lt > i && inText) {
                append(decodeEntities(xml.substring(i, lt)))
            }
            val gt = findTagEnd(xml, lt + 1)
            if (gt < 0) break
            val rawTag = xml.substring(lt + 1, gt).trim()
            if (rawTag.startsWith("!--") || rawTag.startsWith("?") || rawTag.startsWith("!")) {
                i = gt + 1
                continue
            }
            val closing = rawTag.startsWith("/")
            val selfClosing = rawTag.endsWith("/")
            val name = rawTag.removePrefix("/").trimEnd('/').substringBefore(' ').substringBefore('\n').substringBefore('\t').trim()
            val isWord = !name.contains(':') || name.startsWith("w:")
            if (isWord) {
                when (name.substringAfter(':')) {
                    "t" -> if (!selfClosing) inText = !closing
                    "p" -> if (closing || selfClosing) append("\n")
                    // w:tab / w:br / w:cr 通常写作自闭合标签，例如 <w:tab/>
                    "tab" -> if (!closing) append("\t")
                    "br", "cr" -> if (!closing) append("\n")
                }
            }
            i = gt + 1
        }
        val text = out.toString().trimEnd('\n')
        return ExtractedText(text = text, truncated = truncated)
    }

    /** 找到标签结束的 '>'，跳过引号内的内容（属性值里可能出现 '>'）。 */
    private fun findTagEnd(xml: String, from: Int): Int {
        var quote = '\u0000'
        var i = from
        while (i < xml.length) {
            val c = xml[i]
            if (quote != '\u0000') {
                if (c == quote) quote = '\u0000'
            } else if (c == '"' || c == '\'') {
                quote = c
            } else if (c == '>') {
                return i
            }
            i++
        }
        return -1
    }

    fun decodeEntities(text: String): String {
        if ('&' !in text) return text
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c != '&') {
                out.append(c)
                i++
                continue
            }
            val semi = text.indexOf(';', i + 1)
            if (semi < 0 || semi - i > 10) {
                out.append(c)
                i++
                continue
            }
            val entity = text.substring(i + 1, semi)
            val decoded = when {
                entity == "amp" -> '&'
                entity == "lt" -> '<'
                entity == "gt" -> '>'
                entity == "quot" -> '"'
                entity == "apos" -> '\''
                entity.startsWith("#x") || entity.startsWith("#X") -> entity.substring(2).toIntOrNull(16)?.toCharOrNull()
                entity.startsWith("#") -> entity.substring(1).toIntOrNull()?.toCharOrNull()
                else -> null
            }
            if (decoded != null) {
                out.append(decoded)
                i = semi + 1
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    private fun Int.toCharOrNull(): Char? = if (this in 0..0x10FFFF && this !in 0xD800..0xDFFF) toChar() else null
}
