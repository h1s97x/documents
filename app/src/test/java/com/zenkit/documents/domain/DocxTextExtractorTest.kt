package com.zenkit.documents.domain

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DocxTextExtractorTest {

    private val sampleXml = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
          <w:body>
            <w:p><w:r><w:t>第一段</w:t></w:r><w:r><w:t xml:space="preserve"> 加粗</w:t></w:r></w:p>
            <w:p><w:r><w:t>A</w:t><w:tab/><w:t>B</w:t><w:br/><w:t>C&amp;D &lt;x&gt; &#20013;</w:t></w:r></w:p>
            <w:p/>
            <w:p><w:r><w:t>尾</w:t></w:r></w:p>
          </w:body>
        </w:document>
    """.trimIndent()

    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, content) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun extractsParagraphsTabsBreaksAndEntities() {
        val bytes = zip(
            "[Content_Types].xml" to "<Types/>",
            "word/document.xml" to sampleXml,
        )
        val result = DocxTextExtractor.extract(ByteArrayInputStream(bytes))
        assertEquals("第一段 加粗\nA\tB\nC&D <x> 中\n\n尾", result.text)
        assertEquals(false, result.truncated)
    }

    @Test
    fun throwsWhenDocumentXmlMissing() {
        val bytes = zip("[Content_Types].xml" to "<Types/>")
        assertFailsWith<DocxFormatException> {
            DocxTextExtractor.extract(ByteArrayInputStream(bytes))
        }
    }

    @Test
    fun throwsWhenZipIsInvalid() {
        assertFailsWith<Exception> {
            DocxTextExtractor.extract(ByteArrayInputStream("not a zip".toByteArray()))
        }
    }

    @Test
    fun rejectsOversizedDocumentXml() {
        val bytes = zip("word/document.xml" to sampleXml)
        assertFailsWith<DocxFormatException> {
            DocxTextExtractor.extract(ByteArrayInputStream(bytes), maxXmlBytes = 32)
        }
    }

    @Test
    fun truncatesAtMaxChars() {
        val xml = "<w:document><w:body><w:p><w:r><w:t>0123456789</w:t></w:r></w:p></w:body></w:document>"
        val result = DocxTextExtractor.extractXml(xml, maxChars = 4)
        assertEquals("0123", result.text)
        assertTrue(result.truncated)

        val full = DocxTextExtractor.extractXml(xml, maxChars = 100)
        assertEquals("0123456789", full.text)
        assertEquals(false, full.truncated)
    }

    @Test
    fun ignoresUnknownNamespacesAndComments() {
        val xml = """
            <w:document xmlns:w="w"><w:body>
            <!-- 注释里的 <w:t>假文本</w:t> -->
            <w:p><w:r><w:t>保留</w:t></w:r><w:r><w:instrText>跳过</w:instrText></w:r><w:r><w:t>文字</w:t></w:r></w:p>
            </w:body></w:document>
        """.trimIndent()
        val result = DocxTextExtractor.extractXml(xml)
        assertEquals("保留文字", result.text)
    }

    @Test
    fun decodesNamedAndNumericEntities() {
        assertEquals("a & b < c > d \" e ' f 中 A", DocxTextExtractor.decodeEntities("a &amp; b &lt; c &gt; d &quot; e &apos; f &#20013; &#x41;"))
        assertEquals("原样 & 未知 &foo; 保留", DocxTextExtractor.decodeEntities("原样 & 未知 &foo; 保留"))
    }
}
