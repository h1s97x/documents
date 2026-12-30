package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FavoritesTest {
    @Test
    fun toggleAddsNewestFirstAndRemovesExisting() {
        var entries = emptyList<FavoriteEntry>()
        entries = FavoriteList.toggle(entries, "/a.pdf", 100)
        entries = FavoriteList.toggle(entries, "/b.txt", 200)
        assertEquals(listOf("/b.txt", "/a.pdf"), entries.map { it.path })
        assertTrue(FavoriteList.isFavorite(entries, "/a.pdf"))
        entries = FavoriteList.toggle(entries, "/b.txt", 300)
        assertEquals(listOf("/a.pdf"), entries.map { it.path })
        assertFalse(FavoriteList.isFavorite(entries, "/b.txt"))
        assertEquals(entries, FavoriteList.toggle(entries, "", 400))
    }

    @Test
    fun toggleCapsAtLimitAndDropsOldest() {
        var entries = emptyList<FavoriteEntry>()
        for (i in 0 until FavoriteList.LIMIT + 5) {
            entries = FavoriteList.toggle(entries, "/doc-$i.txt", i.toLong())
        }
        assertEquals(FavoriteList.LIMIT, entries.size)
        assertEquals("/doc-${FavoriteList.LIMIT + 4}.txt", entries.first().path)
        assertFalse(FavoriteList.isFavorite(entries, "/doc-0.txt"))
    }

    @Test
    fun renameRemoveAndPruneKeepEntriesConsistent() {
        val entries = listOf(FavoriteEntry("/a.txt", 10), FavoriteEntry("/b.txt", 20))
        assertEquals(listOf("/new.txt", "/b.txt"), FavoriteList.rename(entries, "/a.txt", "/new.txt").map { it.path })
        assertEquals(listOf("/b.txt"), FavoriteList.remove(entries, "/a.txt").map { it.path })
        assertEquals(listOf("/b.txt"), FavoriteList.prune(entries) { it != "/a.txt" }.map { it.path })
    }

    @Test
    fun codecRoundTripsUnicodePathsAndSkipsCorruptLines() {
        val entries = listOf(
            FavoriteEntry("/storage/我的文档/报告.pdf", 1735603200000L),
            FavoriteEntry("/storage/a\tb.txt", 5L),
        )
        assertEquals(entries, FavoriteCodec.decode(FavoriteCodec.encode(entries)))
        assertEquals(emptyList(), FavoriteCodec.decode(""))
        assertEquals(emptyList(), FavoriteCodec.decode("bad\n/only-path\n123\t"))
        assertEquals(listOf(FavoriteEntry("/ok.txt", 1L)), FavoriteCodec.decode("1\tL29rLnR4dA=="))
    }
}
