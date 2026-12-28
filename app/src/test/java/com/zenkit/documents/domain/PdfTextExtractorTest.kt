package com.zenkit.documents.domain

import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PdfTextExtractorTest {

    private fun deflate(data: ByteArray): ByteArray {
        val deflater = Deflater()
        deflater.setInput(data)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (!deflater.finished()) {
            val n = deflater.deflate(buffer)
            if (n > 0) out.write(buffer, 0, n)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun streamBody(content: String, compress: Boolean = false, dictExtra: String = ""): String {
        val raw = content.toByteArray(Charsets.ISO_8859_1)
        val data = if (compress) deflate(raw) else raw
        val filter = if (compress) " /Filter /FlateDecode" else ""
        return "<< /Length ${data.size}$filter$dictExtra >>\nstream\n" + String(data, Charsets.ISO_8859_1) + "\nendstream"
    }

    private fun buildPdf(objects: List<String>, root: Int = 1, encryptObj: Int? = null, withTrailer: Boolean = true): ByteArray {
        val sb = StringBuilder("%PDF-1.4\n")
        objects.forEachIndexed { index, body ->
            sb.append("${index + 1} 0 obj\n").append(body).append("\nendobj\n")
        }
        if (withTrailer) {
            sb.append("trailer\n<< /Root $root 0 R /Size ${objects.size + 1}")
            if (encryptObj != null) sb.append(" /Encrypt $encryptObj 0 R")
            sb.append(" >>\n")
        }
        sb.append("%%EOF\n")
        return sb.toString().toByteArray(Charsets.ISO_8859_1)
    }

    private fun twoPagePdf(p1: String, p2: String, compress: Boolean = false): ByteArray = buildPdf(
        listOf(
            "<< /Type /Catalog /Pages 2 0 R >>",
            "<< /Type /Pages /Kids [3 0 R 5 0 R] /Count 2 /Resources << /Font << /F1 4 0 R >> >> >>",
            "<< /Type /Page /Parent 2 0 R /Contents 6 0 R >>",
            "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>",
            "<< /Type /Page /Parent 2 0 R /Contents 7 0 R >>",
            streamBody(p1, compress),
            streamBody(p2, compress),
        ),
    )

    @Test
    fun extractsTextFromTwoPagesInOrder() {
        val pdf = twoPagePdf(
            p1 = "BT /F1 12 Tf 72 720 Td (Hello World) Tj 0 -14 Td [(Second) -300 (Line)] TJ ET",
            p2 = "BT /F1 12 Tf 14 TL 72 720 Td (Line A) Tj T* (Line B) Tj (Line C) ' ET",
        )
        val pages = PdfTextExtractor.extract(pdf)
        assertEquals(2, pages.size)
        assertEquals("Hello World\nSecond Line", pages[0])
        assertEquals("Line A\nLine B\nLine C", pages[1])
    }

    @Test
    fun decodesFlateCompressedStreams() {
        val pdf = twoPagePdf(
            p1 = "BT /F1 12 Tf 72 720 Td (Compressed Page One) Tj ET",
            p2 = "BT /F1 12 Tf 72 720 Td (Compressed Page Two) Tj ET",
            compress = true,
        )
        assertEquals(listOf("Compressed Page One", "Compressed Page Two"), PdfTextExtractor.extract(pdf))
    }

    @Test
    fun decodesWinAnsiAndOctalEscapes() {
        val pdf = twoPagePdf(
            p1 = "BT /F1 12 Tf 72 720 Td (caf\\351) Tj T* <93> Tj ET",
            p2 = "BT /F1 12 Tf 72 720 Td (plain) Tj ET",
        )
        val pages = PdfTextExtractor.extract(pdf)
        assertEquals("café\n“", pages[0])
    }

    @Test
    fun decodesType0FontWithToUnicodeCMap() {
        val cmap = """
            /CIDInit /ProcSet findresource begin
            12 dict begin
            begincmap
            1 begincodespacerange
            <0000> <FFFF>
            endcodespacerange
            1 beginbfchar
            <0001> <4F60>
            endbfchar
            1 beginbfrange
            <0002> <0003> <597D>
            endbfrange
            endcmap
            end end
        """.trimIndent()
        val pdf = buildPdf(
            listOf(
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 /Resources << /Font << /F1 4 0 R >> >> >>",
                "<< /Type /Page /Parent 2 0 R /Contents 5 0 R >>",
                "<< /Type /Font /Subtype /Type0 /BaseFont /SimSun /Encoding /Identity-H /DescendantFonts [6 0 R] /ToUnicode 7 0 R >>",
                streamBody("BT /F1 12 Tf 72 720 Td <000100020003> Tj ET"),
                "<< /Type /Font /Subtype /CIDFontType2 /BaseFont /SimSun >>",
                streamBody(cmap),
            ),
        )
        val pages = PdfTextExtractor.extract(pdf)
        assertEquals(1, pages.size)
        assertTrue(pages[0].startsWith("你好"), "实际为：${pages[0]}")
        assertEquals(3, pages[0].length)
    }

    @Test
    fun expandsObjectStreams() {
        val fontBody = "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"
        val header = "10 0 "
        val objStmContent = header + fontBody
        val headerObj = streamBody(
            objStmContent,
            compress = true,
            dictExtra = " /Type /ObjStm /N 1 /First ${header.length}",
        )
        val pdf = buildPdf(
            listOf(
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 /Resources << /Font << /F1 10 0 R >> >> >>",
                "<< /Type /Page /Parent 2 0 R /Contents 5 0 R >>",
                headerObj,
                streamBody("BT /F1 12 Tf 72 720 Td (From ObjStm) Tj ET"),
            ),
        )
        assertEquals(listOf("From ObjStm"), PdfTextExtractor.extract(pdf))
    }

    @Test
    fun returnsEmptyForEncryptedPdf() {
        val pdf = buildPdf(
            listOf(
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /Contents 4 0 R >>",
                streamBody("BT /F1 12 Tf (Secret) Tj ET"),
                "<< /Filter /Standard /V 1 >>",
            ),
            encryptObj = 5,
        )
        assertTrue(PdfTextExtractor.extract(pdf).isEmpty())
    }

    @Test
    fun returnsEmptyForCorruptOrTrivialInput() {
        assertTrue(PdfTextExtractor.extract(ByteArray(0)).isEmpty())
        assertTrue(PdfTextExtractor.extract("not a pdf".toByteArray()).isEmpty())
        val noPages = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\ntrailer\n<< /Root 1 0 R >>\n%%EOF".toByteArray()
        assertTrue(PdfTextExtractor.extract(noPages).isEmpty())
    }

    @Test
    fun respectsPageAndCharacterLimits() {
        val pdf = twoPagePdf(
            p1 = "BT /F1 12 Tf 72 720 Td (Hello World) Tj ET",
            p2 = "BT /F1 12 Tf 72 720 Td (Second Page) Tj ET",
        )
        val onePage = PdfTextExtractor.extract(pdf, maxPages = 1)
        assertEquals(listOf("Hello World"), onePage)
        val clipped = PdfTextExtractor.extract(pdf, maxCharsPerPage = 5)
        assertEquals(listOf("Hello", "Secon"), clipped)
    }

    @Test
    fun cleansWhitespaceAndBlankLines() {
        val pdf = twoPagePdf(
            p1 = "BT /F1 12 Tf 72 720 Td (  Too    many   spaces  ) Tj ET",
            p2 = "BT /F1 12 Tf 72 720 Td (   ) Tj ET",
        )
        val pages = PdfTextExtractor.extract(pdf)
        assertEquals("Too many spaces", pages[0])
        assertEquals("", pages[1])
    }

    @Test
    fun fallsBackToCatalogScanWithoutTrailer() {
        val pdf = buildPdf(
            listOf(
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R 5 0 R] /Count 2 /Resources << /Font << /F1 4 0 R >> >> >>",
                "<< /Type /Page /Parent 2 0 R /Contents 6 0 R >>",
                "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
                "<< /Type /Page /Parent 2 0 R /Contents 7 0 R >>",
                streamBody("BT /F1 12 Tf (No Trailer) Tj ET"),
                streamBody("BT /F1 12 Tf (Still Works) Tj ET"),
            ),
            withTrailer = false,
        )
        assertEquals(listOf("No Trailer", "Still Works"), PdfTextExtractor.extract(pdf))
    }
}
