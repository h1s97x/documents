package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RtfTextExtractorTest {

    private fun extract(source: String, maxChars: Int = RtfTextExtractor.DEFAULT_MAX_CHARS): ExtractedText =
        RtfTextExtractor.extract(source.toByteArray(Charsets.ISO_8859_1), maxChars)

    @Test
    fun extractsParagraphsTabsAndSkipsNonBodyDestinations() {
        val source = """{\rtf1\ansi\ansicpg1252\deff0{\fonttbl{\f0\fnil Arial;}}{\colortbl;\red0\green0\blue0;}{\stylesheet{\s0 Normal;}}{\*\generator Test;}Hello \b bold\b0\par Second\line line\tab tab\par {\info{\title Hidden}}{\*\custom hidden}Tail}"""
        val result = extract(source)
        assertEquals("Hello bold\nSecond\nline\ttab\nTail", result.text)
        assertFalse(result.truncated)
    }

    @Test
    fun decodesUnicodeEscapesWithFallbackSkipAndSurrogates() {
        // 中文「中文」+ 空格 + 😀（U+1F600 由代理对 \u-10179\u-8704 组成）
        val source = """{\rtf1\ansi\uc1 \u20013?\u25991? \uc0\u-10179\u-8704}"""
        assertEquals("中文 😀", extract(source).text)
    }

    @Test
    fun decodesHexEscapesUsingDeclaredCodePage() {
        // GBK 编码的「中文」
        val gbk = """{\rtf1\ansi\ansicpg936 \'d6\'d0\'ce\'c4\par}"""
        assertEquals("中文", extract(gbk).text)

        val latin = """{\rtf1\ansi\ansicpg1252 caf\'e9}"""
        assertEquals("café", extract(latin).text)
    }

    @Test
    fun keepsFieldResultTextAndDecodesSymbols() {
        val source = """{\rtf1\ansi{\field{\*\fldinst HYPERLINK "https://example.com"}{\fldrslt Link}}Body \{braces\} \\ \~end\-}"""
        assertEquals("LinkBody {braces} \\ \u00A0end", extract(source).text)
    }

    @Test
    fun skipsBinaryPayloadAndTruncatesAtMaxChars() {
        assertEquals("A B", extract("""{\rtf1 A\bin2 xy B}""").text)

        val cut = extract("""{\rtf1 abcdefghij}""", maxChars = 4)
        assertEquals("abcd", cut.text)
        assertTrue(cut.truncated)
    }
}
