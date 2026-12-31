package com.zenkit.documents.domain

import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PdfPageAssemblerTest {

    private fun buildPdf(
        pages: List<String>,
        annotate: Boolean = false,
        encrypt: Boolean = false,
    ): ByteArray {
        val pageCount = pages.size
        val contentsStart = 3 + pageCount
        val resourcesNum = contentsStart + pageCount
        val annotNum = resourcesNum + 1
        val objects = LinkedHashMap<Int, String>()
        objects[1] = "<< /Type /Catalog /Pages 2 0 R >>"
        val kids = (0 until pageCount).joinToString(" ") { "${3 + it} 0 R" }
        objects[2] = "<< /Type /Pages /Kids [$kids] /Count $pageCount /MediaBox [0 0 200 300] /Resources $resourcesNum 0 R >>"
        for (i in 0 until pageCount) {
            val annots = if (annotate) " /Annots $annotNum 0 R" else ""
            objects[3 + i] = "<< /Type /Page /Parent 2 0 R /Contents ${contentsStart + i} 0 R$annots >>"
            val content = "BT (${pages[i]}) Tj ET"
            objects[contentsStart + i] = "<< /Length ${content.length} >>\nstream\n$content\nendstream"
        }
        objects[resourcesNum] = "<< /ProcSet [/PDF /Text] >>"
        if (annotate) {
            objects[annotNum] = "<< /Type /Annot /Subtype /Link /Rect [0 0 10 10] /P 3 0 R >>"
        }
        val out = StringBuilder("%PDF-1.4\n")
        for ((num, body) in objects) out.append("$num 0 obj\n$body\nendobj\n")
        val encryptEntry = if (encrypt) " /Encrypt 99 0 R" else ""
        out.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R$encryptEntry >>\n%%EOF\n")
        return out.toString().toByteArray(Charsets.ISO_8859_1)
    }

    private fun buildObjectStreamPdf(): ByteArray {
        val pages = "<< /Type /Pages /Kids [5 0 R] /Count 1 /MediaBox [0 0 100 100] >>"
        val page = "<< /Type /Page /Parent 3 0 R /Contents 6 0 R >>"
        val header = "3 0 5 ${pages.length + 1} "
        val decoded = header + pages + "\n" + page
        val deflater = Deflater()
        deflater.setInput(decoded.toByteArray(Charsets.ISO_8859_1))
        deflater.finish()
        val buffer = ByteArray(decoded.length * 2 + 64)
        val size = deflater.deflate(buffer)
        deflater.end()
        val compressed = buffer.copyOf(size)
        val content = "BT (from-objstm) Tj ET"
        val out = ByteArrayOutputStream()
        fun ascii(text: String) = out.write(text.toByteArray(Charsets.ISO_8859_1))
        ascii("%PDF-1.5\n")
        ascii("1 0 obj\n<< /Type /ObjStm /N 2 /First ${header.length} /Filter /FlateDecode /Length ${compressed.size} >>\nstream\n")
        out.write(compressed)
        ascii("\nendstream\nendobj\n")
        ascii("2 0 obj\n<< /Type /Catalog /Pages 3 0 R >>\nendobj\n")
        ascii("6 0 obj\n<< /Length ${content.length} >>\nstream\n$content\nendstream\nendobj\n")
        ascii("trailer\n<< /Size 7 /Root 2 0 R >>\n%%EOF\n")
        return out.toByteArray()
    }

    private fun asText(bytes: ByteArray): String = String(bytes, Charsets.ISO_8859_1)

    private fun assertValidXref(bytes: ByteArray) {
        val text = asText(bytes)
        assertTrue(text.startsWith("%PDF-1."))
        val startxref = Regex("startxref\\s+(\\d+)").find(text)?.groupValues?.get(1)?.toInt()
        assertTrue(startxref != null && startxref > 0, "缺少 startxref")
        assertTrue(text.startsWith("xref", startxref!!), "startxref 未指向 xref 表")
        val lines = text.substring(startxref).split('\n')
        assertEquals("xref", lines[0])
        val count = lines[1].split(' ')[1].toInt()
        for (num in 1 until count) {
            val entry = lines[2 + num]
            val offset = entry.substring(0, 10).toInt()
            assertTrue(text.startsWith("$num 0 obj", offset), "对象 $num 偏移量 $offset 不正确")
        }
        assertTrue(text.contains("trailer\n<< /Size $count /Root 2 0 R >>"))
    }

    @Test
    fun inspectsPageCountAndRejectsEncryptedOrCorrupt() {
        val pdf = buildPdf(listOf("A1", "A2", "A3"))
        assertEquals(PdfInspection.Ok(3), PdfPageAssembler.inspect(pdf))
        assertEquals(PdfInspection.Encrypted, PdfPageAssembler.inspect(buildPdf(listOf("A1"), encrypt = true)))
        assertEquals(PdfInspection.Invalid, PdfPageAssembler.inspect("not a pdf".toByteArray()))
    }

    @Test
    fun mergesMultipleDocumentsInOrderAndPreservesInheritedAttributes() {
        val a = buildPdf(listOf("A1", "A2"), annotate = true)
        val b = buildPdf(listOf("B1"))
        val result = PdfPageAssembler.build(listOf(PdfPageSource(a), PdfPageSource(b)))
        val success = assertIs<PdfAssembleResult.Success>(result)
        assertEquals(PdfInspection.Ok(3), PdfPageAssembler.inspect(success.bytes))

        val text = asText(success.bytes)
        assertValidXref(success.bytes)
        val first = text.indexOf("(A1)")
        val second = text.indexOf("(A2)")
        val third = text.indexOf("(B1)")
        assertTrue(first in 0 until second && second < third, "合并后页面顺序不对")
        assertTrue(text.contains("/MediaBox [0 0 200 300]"), "继承的 MediaBox 未写到页对象上")
        assertTrue(text.contains("/Resources"), "继承的 Resources 未写到页对象上")
        assertFalse(text.contains("/Annots"), "批注不应保留")
        assertFalse(text.contains("/Link"), "批注对象不应被复制")
    }

    @Test
    fun mergesSelectedPagesInRequestedOrderWithoutUnselectedPages() {
        val a = buildPdf(listOf("A1", "A2", "A3"))
        val result = PdfPageAssembler.build(
            listOf(
                PdfPageSource(a, listOf(2, 0)),
                PdfPageSource(buildPdf(listOf("B1", "B2")), listOf(1)),
            ),
        )
        val success = assertIs<PdfAssembleResult.Success>(result)
        assertEquals(PdfInspection.Ok(3), PdfPageAssembler.inspect(success.bytes))
        val text = asText(success.bytes)
        val order = listOf("(A3)", "(A1)", "(B2)").map { text.indexOf(it) }
        assertTrue(order[0] in 0 until order[1] && order[1] < order[2])
        assertFalse(text.contains("(A2)"), "未选中的页面不应被复制")
        assertFalse(text.contains("(B1)"), "未选中的页面不应被复制")
    }

    @Test
    fun splitsIntoValidIndependentDocuments() {
        val pdf = buildPdf(listOf("P1", "P2", "P3"))
        val result = PdfPageAssembler.split(pdf, listOf(listOf(0, 2), listOf(1)))
        val success = assertIs<PdfSplitAssembleResult.Success>(result)
        assertEquals(2, success.documents.size)

        val first = success.documents[0]
        assertEquals(PdfInspection.Ok(2), PdfPageAssembler.inspect(first))
        assertValidXref(first)
        val firstText = asText(first)
        assertTrue(firstText.indexOf("(P1)") in 0 until firstText.indexOf("(P3)"))
        assertFalse(firstText.contains("(P2)"))

        val second = success.documents[1]
        assertEquals(PdfInspection.Ok(1), PdfPageAssembler.inspect(second))
        assertValidXref(second)
        assertTrue(asText(second).contains("(P2)"))
        assertFalse(asText(second).contains("(P1)"))
    }

    @Test
    fun expandsPagesStoredInsideFlateObjectStream() {
        val pdf = buildObjectStreamPdf()
        assertEquals(PdfInspection.Ok(1), PdfPageAssembler.inspect(pdf))
        val result = PdfPageAssembler.build(listOf(PdfPageSource(pdf)))
        val success = assertIs<PdfAssembleResult.Success>(result)
        assertEquals(PdfInspection.Ok(1), PdfPageAssembler.inspect(success.bytes))
        assertTrue(asText(success.bytes).contains("(from-objstm)"))
        assertTrue(asText(success.bytes).contains("/MediaBox [0 0 100 100]"))
    }

    @Test
    fun reportsChineseMessagesForEncryptedCorruptAndOutOfRange() {
        val encrypted = buildPdf(listOf("E1"), encrypt = true)
        val encryptedResult = assertIs<PdfAssembleResult.Failure>(PdfPageAssembler.build(listOf(PdfPageSource(encrypted))))
        assertTrue(encryptedResult.message.contains("加密"))
        val encryptedSplit = assertIs<PdfSplitAssembleResult.Failure>(PdfPageAssembler.split(encrypted, listOf(listOf(0))))
        assertTrue(encryptedSplit.message.contains("加密"))

        val corrupt = assertIs<PdfAssembleResult.Failure>(
            PdfPageAssembler.build(listOf(PdfPageSource("broken".toByteArray()))),
        )
        assertTrue(corrupt.message.contains("损坏"))

        val pdf = buildPdf(listOf("A1"))
        val outOfRange = assertIs<PdfAssembleResult.Failure>(
            PdfPageAssembler.build(listOf(PdfPageSource(pdf, listOf(4)))),
        )
        assertTrue(outOfRange.message.contains("超出范围"))
        val splitOutOfRange = assertIs<PdfSplitAssembleResult.Failure>(PdfPageAssembler.split(pdf, listOf(listOf(0, 1))))
        assertTrue(splitOutOfRange.message.contains("超出范围"))
    }
}
