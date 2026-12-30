package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SearchHistoryTest {
    @Test
    fun addNormalizesDedupesAndMovesToFront() {
        var entries = SearchHistory.add(emptyList(), "  财务\u3000 报告 ")
        assertEquals(listOf("财务 报告"), entries)
        entries = SearchHistory.add(entries, "plan")
        entries = SearchHistory.add(entries, "财务 报告")
        assertEquals(listOf("财务 报告", "plan"), entries)
        entries = SearchHistory.add(entries, "PLAN")
        assertEquals(listOf("PLAN", "财务 报告"), entries)
        assertEquals(entries, SearchHistory.add(entries, "   "))
    }

    @Test
    fun addKeepsAtMostLimitAndRemovesCaseInsensitively() {
        var entries = emptyList<String>()
        for (i in 1..12) entries = SearchHistory.add(entries, "q$i")
        assertEquals(SearchHistory.LIMIT, entries.size)
        assertEquals("q12", entries.first())
        assertEquals("q3", entries.last())
        assertEquals(entries.filterNot { it.equals("Q6", ignoreCase = true) }, SearchHistory.remove(entries, " q6 "))
        assertEquals(entries, SearchHistory.remove(entries, " "))
    }

    @Test
    fun codecRoundTripsUnicodeAndSkipsBrokenLines() {
        val entries = listOf("财务报告", "hello world", "a\tb")
        val encoded = SearchHistoryCodec.encode(entries)
        assertEquals(entries, SearchHistoryCodec.decode(encoded))
        assertTrue(SearchHistoryCodec.decode("").isEmpty())
        assertTrue(SearchHistoryCodec.decode("!!!not-base64!!!").isEmpty())
        assertEquals(listOf("ok"), SearchHistoryCodec.decode("!!!not-base64!!!\n${SearchHistoryCodec.encode(listOf("ok"))}"))
    }
}
