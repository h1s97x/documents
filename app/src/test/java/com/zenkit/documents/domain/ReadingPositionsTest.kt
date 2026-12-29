package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReadingPositionsTest {

    @Test
    fun codecRoundTripsUnicodePathsAndOffsets() {
        val positions = listOf(
            ReadingPosition("/storage/emulated/0/Documents/合同 2026.pdf", page = 4),
            ReadingPosition("/storage/emulated/0/Download/长篇笔记.md", scroll = 2380),
        )
        val encoded = ReadingPositionCodec.encode(positions)
        assertEquals(2, encoded.lines().size)
        assertEquals(positions, ReadingPositionCodec.decode(encoded))
    }

    @Test
    fun codecSkipsMalformedLinesAndClampsNegatives() {
        val good = ReadingPositionCodec.encode(listOf(ReadingPosition("/a/b.txt", scroll = 120)))
        val text = "garbage\n\n-3\t-9\t!!!bad!!!\nx\ty\t$good\n-1\t-2\tYQ==\n$good"
        assertEquals(
            listOf(ReadingPosition("a", page = 0, scroll = 0), ReadingPosition("/a/b.txt", scroll = 120)),
            ReadingPositionCodec.decode(text),
        )
        assertTrue(ReadingPositionCodec.decode("").isEmpty())
        assertTrue(ReadingPositionCodec.decode("  ").isEmpty())
    }

    @Test
    fun recordMovesPathToTopAndRespectsLimit() {
        val existing = listOf(
            ReadingPosition("/a.pdf", page = 3),
            ReadingPosition("/b.txt", scroll = 400),
            ReadingPosition("/c.pdf", page = 1),
        )
        val updated = ReadingPositionList.record(existing, ReadingPosition("/b.txt", scroll = 900), limit = 3)
        assertEquals(
            listOf("/b.txt" to 900, "/a.pdf" to 3, "/c.pdf" to 1),
            updated.map { it.path to (if (it.path == "/b.txt") it.scroll else it.page) },
        )

        val capped = ReadingPositionList.record(updated, ReadingPosition("/d.pdf", page = 2), limit = 3)
        assertEquals(listOf("/d.pdf", "/b.txt", "/a.pdf"), capped.map { it.path })
    }

    @Test
    fun recordAtOriginRemovesEntry() {
        val existing = listOf(ReadingPosition("/a.txt", scroll = 500), ReadingPosition("/b.pdf", page = 2))
        val updated = ReadingPositionList.record(existing, ReadingPosition("/a.txt", scroll = 0))
        assertEquals(listOf("/b.pdf"), updated.map { it.path })
        assertNull(ReadingPositionList.find(updated, "/a.txt"))
        assertEquals(ReadingPosition("/b.pdf", page = 2), ReadingPositionList.find(updated, "/b.pdf"))
    }
}
