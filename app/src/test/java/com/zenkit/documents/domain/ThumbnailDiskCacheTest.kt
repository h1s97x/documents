package com.zenkit.documents.domain

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThumbnailDiskCacheTest {

    private val createdDirs = mutableListOf<File>()

    @AfterTest
    fun cleanup() {
        createdDirs.forEach { it.deleteRecursively() }
    }

    private fun tempDir(): File = Files.createTempDirectory("zenkit-thumbs").toFile().also { createdDirs += it }

    private fun key(n: Int): String = "%064x".format(n)

    private fun png(dir: File, key: String): File = File(dir, "$key.png")

    @Test
    fun keyIsStableAndSensitiveToPathSizeAndModifiedAt() {
        val cache = ThumbnailDiskCache(tempDir())
        val base = cache.keyFor("/storage/report.pdf", 1024, 5_000)
        assertEquals(64, base.length)
        assertTrue(base.all { it in '0'..'9' || it in 'a'..'f' })
        assertEquals(base, cache.keyFor("/storage/report.pdf", 1024, 5_000))
        assertFalse(base == cache.keyFor("/storage/other.pdf", 1024, 5_000))
        assertFalse(base == cache.keyFor("/storage/report.pdf", 1025, 5_000))
        assertFalse(base == cache.keyFor("/storage/report.pdf", 1024, 5_001))
    }

    @Test
    fun storesAndFindsCachedFiles() {
        val dir = tempDir()
        val cache = ThumbnailDiskCache(dir)
        val k = cache.keyFor("/storage/report.pdf", 10, 20)
        assertNull(cache.cachedFile(k))

        val bytes = byteArrayOf(1, 2, 3, 4)
        val written = cache.put(k, bytes)
        assertNotNull(written)
        assertTrue(written.isFile)
        assertEquals(written.absolutePath, cache.cachedFile(k)?.absolutePath)
        assertTrue(bytes.contentEquals(written.readBytes()))
        assertNull(cache.cachedFile(cache.keyFor("/storage/missing.pdf", 1, 1)))
    }

    @Test
    fun rejectsEmptyOversizedAndInvalidKeys() {
        val dir = tempDir()
        val cache = ThumbnailDiskCache(dir, maxBytes = 4)
        assertNull(cache.put(key(1), ByteArray(0)))
        assertNull(cache.put(key(2), ByteArray(5)))
        assertFalse(png(dir, key(2)).exists())
        assertNotNull(cache.put(key(3), ByteArray(4)))
        assertNull(cache.put("not-a-key", byteArrayOf(1)))
        assertNull(cache.put("../evil", byteArrayOf(1)))
        assertNull(cache.cachedFile("missing"))

        // 空文件不算有效命中
        val empty = png(dir, key(9))
        empty.writeBytes(ByteArray(0))
        assertNull(cache.cachedFile(key(9)))
    }

    @Test
    fun evictsOldestEntriesBeyondCountLimit() {
        val dir = tempDir()
        val cache = ThumbnailDiskCache(dir, maxEntries = 2)
        cache.put(key(1), byteArrayOf(1))
        png(dir, key(1)).setLastModified(1_000_000_000_000L)
        cache.put(key(2), byteArrayOf(2))
        png(dir, key(2)).setLastModified(1_100_000_000_000L)
        cache.put(key(3), byteArrayOf(3))

        assertFalse(png(dir, key(1)).exists())
        assertTrue(png(dir, key(2)).isFile)
        assertTrue(png(dir, key(3)).isFile)
    }

    @Test
    fun evictsOldestEntriesBeyondByteLimit() {
        val dir = tempDir()
        val cache = ThumbnailDiskCache(dir, maxEntries = 10, maxBytes = 10)
        cache.put(key(1), ByteArray(6))
        png(dir, key(1)).setLastModified(1_000_000_000_000L)
        cache.put(key(2), ByteArray(6))

        assertFalse(png(dir, key(1)).exists())
        assertTrue(png(dir, key(2)).isFile)
    }

    @Test
    fun cacheHitRefreshesLastUsedTimeForLru() {
        val dir = tempDir()
        val cache = ThumbnailDiskCache(dir, maxEntries = 2)
        cache.put(key(1), byteArrayOf(1))
        png(dir, key(1)).setLastModified(1_000_000_000_000L)
        cache.put(key(2), byteArrayOf(2))
        png(dir, key(2)).setLastModified(1_100_000_000_000L)

        // 命中 key(1) 后其访问时间晚于 key(2)，新增条目时应淘汰 key(2)
        assertNotNull(cache.cachedFile(key(1)))
        cache.put(key(3), byteArrayOf(3))

        assertTrue(png(dir, key(1)).isFile)
        assertFalse(png(dir, key(2)).exists())
        assertTrue(png(dir, key(3)).isFile)
    }

    @Test
    fun clearRemovesAllThumbnails() {
        val dir = tempDir()
        val cache = ThumbnailDiskCache(dir)
        cache.put(key(1), byteArrayOf(1))
        cache.put(key(2), byteArrayOf(2))
        cache.clear()
        assertEquals(0, dir.listFiles()?.count { it.isFile } ?: 0)
        // 目录不存在时清空也不报错
        ThumbnailDiskCache(File(dir, "missing")).clear()
    }
}
