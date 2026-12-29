package com.zenkit.documents.domain

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OfficeTextExtractorTest {

    private fun zipOf(vararg files: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, content) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun extract(
        ext: String,
        vararg files: Pair<String, String>,
        maxChars: Int = OfficeTextExtractor.DEFAULT_MAX_CHARS,
    ): ExtractedText = OfficeTextExtractor.extract(zipOf(*files).inputStream(), ext, maxChars)

    @Test
    fun supportsOnlyPreviewableOfficeAndEbookExtensions() {
        assertTrue(OfficeTextExtractor.supports("XLSX"))
        assertTrue(OfficeTextExtractor.supports("pptx"))
        assertTrue(OfficeTextExtractor.supports("ods"))
        assertTrue(OfficeTextExtractor.supports("odt"))
        assertTrue(OfficeTextExtractor.supports("odp"))
        assertTrue(OfficeTextExtractor.supports("epub"))
        assertFalse(OfficeTextExtractor.supports("xls"))
        assertFalse(OfficeTextExtractor.supports("docx"))
    }

    @Test
    fun xlsxReadsSheetsInWorkbookOrderWithSharedAndInlineStrings() {
        val shared = """<sst><si/><si><t>姓名</t></si><si><r><t>Hello </t></r><r><t>World</t></r></si><si><t>日本語</t><rPh sb="0" eb="3"><t>にほんご</t></rPh></si></sst>"""
        val workbook = """<workbook><sheets><sheet name="成绩 &amp; 名单" sheetId="1" r:id="rId1"/><sheet name="汇总" sheetId="2" r:id="rId2"/></sheets></workbook>"""
        val rels = """<Relationships><Relationship Id="rId1" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Target="/xl/worksheets/sheet2.xml"/></Relationships>"""
        val sheet1 = """<worksheet><sheetData><row r="1"><c r="A1" t="s"><v>1</v></c><c r="B1" t="s"><v>2</v></c><c r="C1" t="s"><v>0</v></c><c r="D1" t="inlineStr"><is><t>备注</t></is></c></row><row r="2"><c r="A2"><v>42</v></c><c r="B2" t="b"><v>1</v></c><c r="C2" t="str"><v>公式 &amp; 结果</v></c><c r="D2"/></row></sheetData></worksheet>"""
        val sheet2 = """<worksheet><sheetData><row r="1"><c r="A1" t="s"><v>3</v></c></row></sheetData></worksheet>"""

        val result = extract(
            "xlsx",
            "xl/sharedStrings.xml" to shared,
            "xl/workbook.xml" to workbook,
            "xl/_rels/workbook.xml.rels" to rels,
            "xl/worksheets/sheet1.xml" to sheet1,
            "xl/worksheets/sheet2.xml" to sheet2,
        )

        assertEquals(
            "[成绩 & 名单]\n姓名\tHello World\t备注\n42\tTRUE\t公式 & 结果\n\n[汇总]\n日本語",
            result.text,
        )
        assertFalse(result.truncated)
    }

    @Test
    fun pptxOutputsSlidesInNumericOrderWithParagraphBreaks() {
        val slide1 = """<p:sld><p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>标题</a:t></a:r></a:p><a:p><a:r><a:t>第一</a:t></a:r><a:br/><a:r><a:t>行</a:t></a:r></a:p><a:p/></p:txBody></p:sp></p:spTree></p:cSld></p:sld>"""
        val slide2 = """<p:sld><a:p><a:r><a:t>A &amp; B</a:t></a:r></a:p></p:sld>"""
        val slide10 = """<p:sld><a:p><a:r><a:t>末页</a:t></a:r></a:p></p:sld>"""

        val result = extract(
            "pptx",
            "ppt/slides/slide10.xml" to slide10,
            "ppt/slides/slide2.xml" to slide2,
            "ppt/slides/slide1.xml" to slide1,
        )

        assertEquals("[幻灯片 1]\n标题\n第一\n行\n\n[幻灯片 2]\nA & B\n\n[幻灯片 10]\n末页", result.text)
    }

    @Test
    fun odsOutputsTableRowsWithCellText() {
        val content = """<office:document-content><office:body><office:spreadsheet><table:table table:name="数据"><table:table-row><table:table-cell><text:p>名称</text:p></table:table-cell><table:table-cell><text:p>数量</text:p></table:table-cell></table:table-row><table:table-row><table:table-cell office:value-type="string"><text:p>苹果<text:s text:c="2"/>派</text:p></table:table-cell><table:table-cell office:value-type="float" office:value="3"><text:p>3</text:p></table:table-cell></table:table-row></table:table></office:spreadsheet></office:body></office:document-content>"""

        val result = extract("ods", "content.xml" to content)

        assertEquals("名称\t数量\n苹果  派\t3", result.text)
    }

    @Test
    fun odtOutputsParagraphsAndHeadings() {
        val content = """<office:document-content><office:body><office:text><text:h text:outline-level="1">标题</text:h><text:p>第一段<text:s/>文字</text:p><text:p>第二段</text:p></office:text></office:body></office:document-content>"""

        val result = extract("odt", "content.xml" to content)

        assertEquals("标题\n第一段 文字\n第二段", result.text)
    }

    @Test
    fun odpOutputsPagesAndStripsInlineSpanTags() {
        val content = """<office:document-content><office:body><office:presentation><draw:page draw:name="p1"><draw:frame><draw:text-box><text:p>封面 <text:span>标题</text:span></text:p></draw:text-box></draw:frame></draw:page><draw:page draw:name="p2"><draw:frame><draw:text-box><text:p>第二页</text:p></draw:text-box></draw:frame></draw:page></office:presentation></office:body></office:document-content>"""

        val result = extract("odp", "content.xml" to content)

        assertEquals("[幻灯片 1]\n封面 标题\n\n[幻灯片 2]\n第二页", result.text)
    }

    @Test
    fun epubJoinsXhtmlPagesSplittingOnBlockTagsAndBreaks() {
        val ch1 = """<html><body><h1>第一章</h1><p>你好<br/>世界 &amp; 朋友</p><script>var x = 1;</script></body></html>"""
        val ch2 = """<html><head><title>T</title><style>p{color:red}</style></head><body><p>第二章</p></body></html>"""

        val result = extract("epub", "OEBPS/ch1.xhtml" to ch1, "OEBPS/ch2.html" to ch2)

        assertEquals("第一章\n你好\n世界 & 朋友\n第二章", result.text)
    }

    @Test
    fun rejectsInvalidArchiveAndMissingParts() {
        assertFailsWith<OfficeFormatException> {
            OfficeTextExtractor.extract("not a zip".byteInputStream(), "xlsx")
        }
        val zip = zipOf("word/document.xml" to "<x/>")
        assertFailsWith<OfficeFormatException> {
            OfficeTextExtractor.extract(zip.inputStream(), "pptx")
        }
        assertFailsWith<OfficeFormatException> {
            OfficeTextExtractor.extract(zipOf("OEBPS/readme.txt" to "x").inputStream(), "epub")
        }
    }

    @Test
    fun truncatesLongOutputAtMaxChars() {
        val sheet = """<worksheet><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>abcdefghij</t></is></c></row></sheetData></worksheet>"""
        val result = extract("xlsx", "xl/worksheets/sheet1.xml" to sheet, maxChars = 4)

        assertEquals("abcd", result.text)
        assertTrue(result.truncated)
    }
}
