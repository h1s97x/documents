package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MarkdownParserTest {

    private val text = { s: String -> MdInline.Text(s) }

    @Test
    fun parsesHeadingsAndStripsClosingHashes() {
        val blocks = MarkdownParser.parse("# 一级标题\n\n### 三级标题 ###\n\n###### 六级标题")
        assertEquals(
            listOf(
                MdBlock.Heading(1, listOf(text("一级标题"))),
                MdBlock.Heading(3, listOf(text("三级标题"))),
                MdBlock.Heading(6, listOf(text("六级标题"))),
            ),
            blocks,
        )
    }

    @Test
    fun paragraphsJoinCjkWithoutSpaceAndLatinWithSpace() {
        val cjk = MarkdownParser.parse("第一行中文\n第二行中文")
        assertEquals(listOf(MdBlock.Paragraph(listOf(text("第一行中文第二行中文")))), cjk)

        val latin = MarkdownParser.parse("hello\nworld")
        assertEquals(listOf(MdBlock.Paragraph(listOf(text("hello world")))), latin)

        val mixed = MarkdownParser.parse("中文结尾\nEnglish start")
        assertEquals(listOf(MdBlock.Paragraph(listOf(text("中文结尾 English start")))), mixed)
    }

    @Test
    fun supportsHardLineBreak() {
        val blocks = MarkdownParser.parse("第一行  \n第二行")
        assertEquals(
            listOf(MdBlock.Paragraph(listOf(text("第一行"), MdInline.LineBreak, text("第二行")))),
            blocks,
        )
    }

    @Test
    fun parsesBulletAndOrderedLists() {
        val blocks = MarkdownParser.parse("- 苹果\n* 香蕉\n+ 橙子\n\n3. 第三步\n4. 第四步")
        assertEquals(
            listOf(
                MdBlock.BulletList(
                    listOf(
                        listOf(text("苹果")),
                        listOf(text("香蕉")),
                        listOf(text("橙子")),
                    ),
                ),
                MdBlock.OrderedList(
                    start = 3,
                    items = listOf(
                        listOf(text("第三步")),
                        listOf(text("第四步")),
                    ),
                ),
            ),
            blocks,
        )
    }

    @Test
    fun parsesFencedCodeBlocksAndUnclosedFence() {
        val blocks = MarkdownParser.parse("```kotlin\nfun main() {\n    println(1)\n}\n```\n~~~\nplain\n~~~")
        assertEquals(2, blocks.size)
        val code = blocks[0] as MdBlock.CodeBlock
        assertEquals("kotlin", code.language)
        assertEquals("fun main() {\n    println(1)\n}", code.code)
        assertEquals("", (blocks[1] as MdBlock.CodeBlock).language)
        assertEquals("plain", (blocks[1] as MdBlock.CodeBlock).code)

        val unclosed = MarkdownParser.parse("```\nline1\nline2")
        assertEquals(listOf(MdBlock.CodeBlock("", "line1\nline2")), unclosed)
    }

    @Test
    fun parsesCodeBlockContentVerbatim() {
        val blocks = MarkdownParser.parse("```md\n# 不解析的标题\n- 不解析的列表\n**不解析的加粗**\n```")
        val code = blocks.single() as MdBlock.CodeBlock
        assertEquals("# 不解析的标题\n- 不解析的列表\n**不解析的加粗**", code.code)
    }

    @Test
    fun parsesQuoteWithNestedBlocks() {
        val blocks = MarkdownParser.parse("> ## 引用标题\n> 引用内容第一行\n> 引用内容第二行")
        assertEquals(
            listOf(
                MdBlock.Quote(
                    listOf(
                        MdBlock.Heading(2, listOf(text("引用标题"))),
                        MdBlock.Paragraph(listOf(text("引用内容第一行引用内容第二行"))),
                    ),
                ),
            ),
            blocks,
        )
    }

    @Test
    fun parsesDividers() {
        val blocks = MarkdownParser.parse("上文\n\n---\n\n***\n\n___")
        assertEquals(4, blocks.size)
        assertEquals(MdBlock.Divider, blocks[1])
        assertEquals(MdBlock.Divider, blocks[2])
        assertEquals(MdBlock.Divider, blocks[3])
    }

    @Test
    fun parsesInlineStyles() {
        val blocks = MarkdownParser.parse("**加粗** 和 *斜体* 与 ~~删除~~ 以及 `code`")
        assertEquals(
            listOf(
                MdBlock.Paragraph(
                    listOf(
                        MdInline.Bold(listOf(text("加粗"))),
                        text(" 和 "),
                        MdInline.Italic(listOf(text("斜体"))),
                        text(" 与 "),
                        MdInline.Strike(listOf(text("删除"))),
                        text(" 以及 "),
                        MdInline.Code("code"),
                    ),
                ),
            ),
            blocks,
        )
    }

    @Test
    fun parsesNestedEmphasis() {
        val blocks = MarkdownParser.parse("**粗 *斜* 粗**")
        assertEquals(
            listOf(
                MdBlock.Paragraph(
                    listOf(
                        MdInline.Bold(listOf(text("粗 "), MdInline.Italic(listOf(text("斜"))), text(" 粗"))),
                    ),
                ),
            ),
            blocks,
        )
    }

    @Test
    fun parsesLinksAndDowngradesImages() {
        val blocks = MarkdownParser.parse("访问 [文档站](https://example.com/doc) 和 ![封面图](https://example.com/cover.png)")
        assertEquals(
            listOf(
                MdBlock.Paragraph(
                    listOf(
                        text("访问 "),
                        MdInline.Link(listOf(text("文档站")), "https://example.com/doc"),
                        text(" 和 "),
                        MdInline.Link(listOf(text("封面图")), "https://example.com/cover.png"),
                    ),
                ),
            ),
            blocks,
        )
    }

    @Test
    fun handlesEscapesUnderscoresAndUnmatchedMarkers() {
        val escaped = MarkdownParser.parse("\\*不是斜体\\* 和 snake_case_name")
        assertEquals(listOf(MdBlock.Paragraph(listOf(text("*不是斜体* 和 snake_case_name")))), escaped)

        val unmatched = MarkdownParser.parse("未闭合 **加粗 和 `代码")
        assertEquals(listOf(MdBlock.Paragraph(listOf(text("未闭合 **加粗 和 `代码")))), unmatched)
    }

    @Test
    fun trimsCodeSpanPaddingAndKeepsSingleSpaces() {
        val blocks = MarkdownParser.parse("` padded ` 与 `a b`")
        val para = blocks.single() as MdBlock.Paragraph
        assertEquals(MdInline.Code("padded"), para.inlines[0])
        assertEquals(MdInline.Code("a b"), para.inlines[2])
    }

    @Test
    fun emptyAndBlankInputProducesNoBlocks() {
        assertTrue(MarkdownParser.parse("").isEmpty())
        assertTrue(MarkdownParser.parse("  \n\n  ").isEmpty())
    }
}
