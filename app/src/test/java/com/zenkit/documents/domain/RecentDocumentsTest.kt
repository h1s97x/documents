package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecentDocumentsTest {

    @Test
    fun codecRoundTripsUnicodePaths() {
        val entries = listOf(
            RecentEntry("/storage/emulated/0/Documents/合同 2026.pdf", 1735382400000L),
            RecentEntry("/storage/emulated/0/Download/README.md", 1735382500000L),
        )
        val encoded = RecentCodec.encode(entries)
        assertEquals(2, encoded.lines().size)
        assertEquals(entries, RecentCodec.decode(encoded))
    }

    @Test
    fun codecSkipsMalformedLines() {
        val good = RecentCodec.encode(listOf(RecentEntry("/a/b.txt", 42L)))
        val text = "garbage\n\n12\t!!!not-base64!!!\n\t$good\n$good"
        assertEquals(listOf(RecentEntry("/a/b.txt", 42L)), RecentCodec.decode(text))
        assertTrue(RecentCodec.decode("").isEmpty())
        assertTrue(RecentCodec.decode("   ").isEmpty())
    }

    @Test
    fun recordMovesExistingPathToTopAndRespectsLimit() {
        val existing = listOf(
            RecentEntry("/a.txt", 3L),
            RecentEntry("/b.txt", 2L),
            RecentEntry("/c.txt", 1L),
        )
        val updated = RecentList.record(existing, "/b.txt", now = 9L, limit = 3)
        assertEquals(listOf("/b.txt" to 9L, "/a.txt" to 3L, "/c.txt" to 1L), updated.map { it.path to it.openedAt })

        val capped = RecentList.record(updated, "/d.txt", now = 10L, limit = 3)
        assertEquals(listOf("/d.txt", "/b.txt", "/a.txt"), capped.map { it.path })
    }

    @Test
    fun pruneDropsMissingFiles() {
        val entries = listOf(RecentEntry("/a.txt", 1L), RecentEntry("/b.txt", 2L))
        assertEquals(listOf("/a.txt"), RecentList.prune(entries, setOf("/a.txt", "/c.txt")).map { it.path })
        assertTrue(RecentList.prune(entries, emptySet()).isEmpty())
    }
}
