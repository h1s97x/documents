package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PinyinInitialsTest {

    @Test
    fun `maps common level-1 hanzi to initial letters`() {
        assertEquals('z', PinyinInitials.initialOf('周'))
        assertEquals('b', PinyinInitials.initialOf('报'))
        assertEquals('c', PinyinInitials.initialOf('财'))
        assertEquals('w', PinyinInitials.initialOf('务'))
        assertEquals('g', PinyinInitials.initialOf('告'))
        assertEquals('a', PinyinInitials.initialOf('啊'))
        assertEquals('b', PinyinInitials.initialOf('芭'))
        assertEquals('z', PinyinInitials.initialOf('座'))
        // 多音字按 GB2312 一级汉字排序归类
        assertEquals('z', PinyinInitials.initialOf('重'))
        assertEquals('x', PinyinInitials.initialOf('行'))
    }

    @Test
    fun `passes ascii through and drops symbols and rare hanzi`() {
        assertEquals('a', PinyinInitials.initialOf('A'))
        assertEquals('7', PinyinInitials.initialOf('7'))
        assertNull(PinyinInitials.initialOf('/'))
        assertNull(PinyinInitials.initialOf('.'))
        assertNull(PinyinInitials.initialOf(' '))
        // 二级汉字（如「闫」）与扩展区生僻字没有首字母
        assertNull(PinyinInitials.initialOf('闫'))
        assertNull(PinyinInitials.initialOf('龘'))
    }

    @Test
    fun `builds initials for mixed file names`() {
        assertEquals("2026cwbgpdf", PinyinInitials.initials("2026财务报告.pdf"))
        assertEquals("zbpdf", PinyinInitials.initials("周报.PDF"))
        assertEquals("projectplan2026docx", PinyinInitials.initials("ProjectPlan_2026.docx"))
        assertEquals("", PinyinInitials.initials(""))
        assertEquals("", PinyinInitials.initials("——()"))
    }

    @Test
    fun `matches initials by substring and subsequence with source indices`() {
        assertEquals(listOf(4, 5, 6, 7), PinyinInitials.matchIndices("2026财务报告.pdf", "cwbg"))
        assertEquals(listOf(0, 1), PinyinInitials.matchIndices("周报.pdf", "zb"))
        // 首字母子序列：j d z j 命中「季度…结」
        assertEquals(listOf(0, 1, 3, 5), PinyinInitials.matchIndices("季度工作总结.docx", "jdzj"))
        assertTrue(PinyinInitials.matchIndices("周报.pdf", "yb").isEmpty())
        assertTrue(PinyinInitials.matchIndices("周报.pdf", "cwbg").isEmpty())
    }

    @Test
    fun `ignores non pinyin tokens and single characters`() {
        assertTrue(PinyinInitials.matchIndices("周报.pdf", "周").isEmpty())
        assertTrue(PinyinInitials.matchIndices("周报.pdf", "z").isEmpty())
        assertTrue(PinyinInitials.matchIndices("周报.pdf", "").isEmpty())
        assertTrue(PinyinInitials.matchIndices("周报.pdf", "zb.").isEmpty())
        assertFalse(PinyinInitials.isPinyinToken("z"))
        assertFalse(PinyinInitials.isPinyinToken("周报"))
        assertTrue(PinyinInitials.isPinyinToken("zb"))
        assertTrue(PinyinInitials.isPinyinToken("2026"))
        assertTrue(PinyinInitials.matchIndices("2026财务报告.pdf", "2026").isNotEmpty())
    }
}
