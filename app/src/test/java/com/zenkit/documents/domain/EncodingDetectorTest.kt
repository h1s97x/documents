package com.zenkit.documents.domain

import java.nio.charset.Charset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EncodingDetectorTest {

    private val gb18030 = Charset.forName("GB18030")
    private val utf16le = Charset.forName("UTF-16LE")
    private val utf16be = Charset.forName("UTF-16BE")

    @Test
    fun detectsUtf8WithBomAndStripsIt() {
        val content = "文档 UTF-8\r\n第二行"
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + content.toByteArray(Charsets.UTF_8)
        assertEquals(TextEncoding.UTF_8, EncodingDetector.detect(bytes))
        val doc = EncodingDetector.decode(bytes)
        assertEquals("文档 UTF-8\n第二行", doc.text)
        assertEquals(TextEncoding.UTF_8, doc.encoding)
        assertFalse(doc.truncated)
    }

    @Test
    fun plainAsciiAndUtf8AreDetectedWithoutBom() {
        val ascii = "hello world".toByteArray(Charsets.UTF_8)
        assertEquals(TextEncoding.UTF_8, EncodingDetector.detect(ascii))
        val chinese = "今天天气不错，适合看文档。".toByteArray(Charsets.UTF_8)
        assertEquals(TextEncoding.UTF_8, EncodingDetector.detect(chinese))
        assertEquals("今天天气不错，适合看文档。", EncodingDetector.decode(chinese).text)
    }

    @Test
    fun detectsGb18030ForChineseNotepadFiles() {
        val content = "中文记事本内容\r\n第二行：合同"
        val bytes = content.toByteArray(gb18030)
        assertEquals(TextEncoding.GB18030, EncodingDetector.detect(bytes))
        val doc = EncodingDetector.decode(bytes)
        assertEquals(TextEncoding.GB18030, doc.encoding)
        assertEquals("中文记事本内容\n第二行：合同", doc.text)
    }

    @Test
    fun detectsUtf16WithAndWithoutBom() {
        val le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Hello".toByteArray(utf16le)
        assertEquals(TextEncoding.UTF_16_LE, EncodingDetector.detect(le))
        assertEquals("Hello", EncodingDetector.decode(le).text)

        val be = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + "Hello".toByteArray(utf16be)
        assertEquals(TextEncoding.UTF_16_BE, EncodingDetector.detect(be))
        assertEquals("Hello", EncodingDetector.decode(be).text)

        val noBomLe = "Hello world".toByteArray(utf16le)
        assertEquals(TextEncoding.UTF_16_LE, EncodingDetector.detect(noBomLe))
        assertEquals("Hello world", EncodingDetector.decode(noBomLe).text)

        val noBomBe = "Hello world".toByteArray(utf16be)
        assertEquals(TextEncoding.UTF_16_BE, EncodingDetector.detect(noBomBe))
    }

    @Test
    fun toleratesTruncatedUtf8Tail() {
        val bytes = "文档".toByteArray(Charsets.UTF_8)
        // 「文」3 字节 + 「档」的首字节，尾字符不完整
        val cut = bytes.copyOfRange(0, 4)
        assertEquals(TextEncoding.UTF_8, EncodingDetector.detect(cut))
        val doc = EncodingDetector.decode(cut)
        assertEquals(TextEncoding.UTF_8, doc.encoding)
        assertTrue(doc.text.startsWith("文"))
    }

    @Test
    fun fallsBackToLatin1ForUndecodableBytes() {
        val bytes = byteArrayOf(0x81.toByte(), 0x20, 0x81.toByte(), 0x20)
        assertEquals(TextEncoding.ISO_8859_1, EncodingDetector.detect(bytes))
        val doc = EncodingDetector.decode(bytes)
        assertEquals(TextEncoding.ISO_8859_1, doc.encoding)
        assertEquals(4, doc.text.length)
    }

    @Test
    fun decodeTruncatesAndKeepsSurrogatesIntact() {
        val doc = EncodingDetector.decode("abcdef".toByteArray(), maxChars = 3)
        assertEquals("abc", doc.text)
        assertTrue(doc.truncated)

        val emoji = EncodingDetector.decode("ab😀cd".toByteArray(), maxChars = 3)
        assertEquals("ab", emoji.text)
        assertTrue(emoji.truncated)

        val full = EncodingDetector.decode("abc".toByteArray(), maxChars = 10)
        assertFalse(full.truncated)
        assertEquals("abc", full.text)
    }

    @Test
    fun emptyInputIsUtf8() {
        val doc = EncodingDetector.decode(ByteArray(0))
        assertEquals("", doc.text)
        assertEquals(TextEncoding.UTF_8, doc.encoding)
        assertFalse(doc.truncated)
    }

    @Test
    fun forcedEncodingOverridesAutoDetection() {
        val gbBytes = "中文内容".toByteArray(gb18030)
        // 强制按 UTF-8 解码 GB18030 字节：编码标记为用户所选，非法字节替换为 U+FFFD
        val asUtf8 = EncodingDetector.decode(gbBytes, forced = TextEncoding.UTF_8)
        assertEquals(TextEncoding.UTF_8, asUtf8.encoding)
        assertTrue(asUtf8.text.contains('\uFFFD'))
        // 强制按 GB18030 解码同一份字节：原文完整还原
        val asGb = EncodingDetector.decode(gbBytes, forced = TextEncoding.GB18030)
        assertEquals(TextEncoding.GB18030, asGb.encoding)
        assertEquals("中文内容", asGb.text)
    }

    @Test
    fun forcedEncodingStripsMatchingBomAndNormalizesNewlines() {
        val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "a\r\nb".toByteArray()
        val forcedUtf8 = EncodingDetector.decode(utf8Bom, forced = TextEncoding.UTF_8)
        assertEquals("a\nb", forcedUtf8.text)

        val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Hi".toByteArray(utf16le)
        val forced16 = EncodingDetector.decode(utf16, forced = TextEncoding.UTF_16_LE)
        assertEquals("Hi", forced16.text)
        assertEquals(TextEncoding.UTF_16_LE, forced16.encoding)

        val truncated = EncodingDetector.decode("abcdef".toByteArray(), maxChars = 2, forced = TextEncoding.ISO_8859_1)
        assertEquals("ab", truncated.text)
        assertTrue(truncated.truncated)
    }
}
