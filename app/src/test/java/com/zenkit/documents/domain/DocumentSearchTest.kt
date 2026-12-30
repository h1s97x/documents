package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DocumentSearchTest {

    private fun doc(name: String, size: Long = 1L, modifiedAt: Long = 0L, path: String = "/storage/emulated/0/$name") =
        DocumentEntry(path = path, name = name, size = size, modifiedAt = modifiedAt)

    @Test
    fun tokensSplitOnWhitespaceAndLowercase() {
        assertEquals(listOf("周报", "2026", ".pdf"), DocumentSearch.tokens("  周报   2026\u3000.PDF "))
        assertTrue(DocumentSearch.tokens("   ").isEmpty())
    }

    @Test
    fun matchesAllTokensIgnoringCase() {
        assertTrue(DocumentSearch.matches("2026年周报.PDF", "周报 pdf"))
        assertFalse(DocumentSearch.matches("2026年周报.PDF", "月报"))
        assertTrue(DocumentSearch.matches("anything.txt", ""))
        assertTrue(DocumentSearch.matches("anything.txt", "   "))
    }

    @Test
    fun filterKeepsOrderAndReturnsAllForBlankQuery() {
        val docs = listOf(doc("合同.pdf"), doc("周报.docx"), doc("合同附件.pdf"))
        assertEquals(listOf("合同.pdf", "合同附件.pdf"), DocumentSearch.filter(docs, "合同").map { it.name })
        assertEquals(docs, DocumentSearch.filter(docs, " "))
        assertTrue(DocumentSearch.filter(docs, "不存在").isEmpty())
    }

    @Test
    fun fuzzyMatchesSubsequenceCharactersInOrder() {
        // 关键词字符按顺序出现在文件名中即命中（忽略大小写与分隔符）
        assertTrue(DocumentSearch.matches("2026-Annual-Report.pdf", "ar"))
        assertTrue(DocumentSearch.matches("ProjectPlan_2026.docx", "pp26"))
        // 顺序相反不命中
        assertFalse(DocumentSearch.matches("ProjectPlan_2026.docx", "62"))
        // 拼音首字母：zb 命中「周报」，顺序相反或不相关不命中
        assertTrue(DocumentSearch.matches("周报.pdf", "zb"))
        assertFalse(DocumentSearch.matches("周报.pdf", "yb"))
        // 多关键词时子串与模糊可混用
        assertTrue(DocumentSearch.matches("2026年周报.pdf", "周报 26"))
    }

    @Test
    fun matchesPinyinInitialsAndMixedTokens() {
        assertTrue(DocumentSearch.matches("2026财务报告.pdf", "cwbg"))
        assertTrue(DocumentSearch.matches("建筑工作报告.docx", "jzBG 报告"))
        assertTrue(DocumentSearch.matches("季度总结.docx", "jdzj"))
        assertFalse(DocumentSearch.matches("2026财务报告.pdf", "cwgg"))
        assertFalse(DocumentSearch.matches("2026财务报告.pdf", "cwbgx"))
        // 单字符不做拼音匹配，避免噪声
        assertFalse(DocumentSearch.matches("周报.pdf", "z"))
        assertEquals(
            listOf("2026财务报告.pdf"),
            DocumentSearch.filter(
                listOf(doc("周报.pdf"), doc("2026财务报告.pdf"), doc("季度总结.docx")),
                "cwbg 2026",
            ).map { it.name },
        )
        assertEquals(
            listOf("季度总结.docx"),
            DocumentSearch.filter(
                listOf(doc("周报.pdf"), doc("2026财务报告.pdf"), doc("季度总结.docx")),
                "jdzj",
            ).map { it.name },
        )
    }

    @Test
    fun filterSupportsFuzzySubsequence() {
        val docs = listOf(doc("ProjectPlan.docx"), doc("plan.md"), doc("report.pdf"), doc("合同.pdf"))
        assertEquals(
            listOf("ProjectPlan.docx", "plan.md"),
            DocumentSearch.filter(docs, "pln").map { it.name },
        )
        assertEquals(
            listOf("ProjectPlan.docx"),
            DocumentSearch.filter(docs, "ppln").map { it.name },
        )
    }
}
