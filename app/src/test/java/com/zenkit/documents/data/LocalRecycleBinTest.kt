package com.zenkit.documents.data

import com.zenkit.documents.domain.DocumentEntry
import com.zenkit.documents.domain.DocumentPath
import com.zenkit.documents.domain.RecycleEntry
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalRecycleBinTest {

    private fun tempRoot(): File = Files.createTempDirectory("documents-recycle-test").toFile()

    private fun entryOf(file: File, size: Long = file.length()): DocumentEntry =
        DocumentEntry(path = DocumentPath.normalize(file.absolutePath), name = file.name, size = size, modifiedAt = 0L)

    @Test
    fun moveToRecycleStoresFileAndMetadata() {
        val root = tempRoot()
        try {
            val source = File(root, "报告.pdf")
            source.writeText("content-123")
            val bin = LocalRecycleBin(root.absolutePath)
            val record = bin.moveToRecycle(entryOf(source), deletedAt = 1_000L)
            assertNotNull(record)
            assertEquals("item_1000", record.id)
            assertEquals(DocumentPath.normalize(source.absolutePath), record.originalPath)
            assertEquals("报告.pdf", record.name)
            assertEquals(11L, record.size)
            assertEquals(1_000L, record.deletedAt)
            assertFalse(source.exists())
            val stored = File(File(root, LocalRecycleBin.RECYCLE_DIR_NAME), record.id)
            assertTrue(stored.isFile)
            assertEquals("content-123", stored.readText())
            assertTrue(bin.exists(record))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun moveToRecycleReturnsNullForMissingSourceAndUsesUniqueIds() {
        val root = tempRoot()
        try {
            val bin = LocalRecycleBin(root.absolutePath)
            val missing = File(root, "missing.txt")
            assertNull(bin.moveToRecycle(entryOf(missing), deletedAt = 1L))

            val first = File(root, "a.txt").apply { writeText("a") }
            val second = File(root, "b.txt").apply { writeText("b") }
            val r1 = bin.moveToRecycle(entryOf(first), deletedAt = 50L)
            val r2 = bin.moveToRecycle(entryOf(second), deletedAt = 50L)
            assertEquals("item_50", r1?.id)
            assertEquals("item_50_1", r2?.id)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun restoreMovesFileBackAndRecreatesMissingParentDirectory() {
        val root = tempRoot()
        try {
            val parent = File(root, "Download")
            assertTrue(parent.mkdir())
            val source = File(parent, "note.txt").apply { writeText("hello") }
            val bin = LocalRecycleBin(root.absolutePath)
            val record = bin.moveToRecycle(entryOf(source), deletedAt = 10L)
            assertNotNull(record)

            // 原目录在删除后被清理，恢复时应自动重建
            parent.deleteRecursively()
            assertFalse(parent.exists())

            val restoredPath = bin.restore(record)
            assertEquals(DocumentPath.normalize(source.absolutePath), restoredPath)
            assertTrue(source.isFile)
            assertEquals("hello", source.readText())
            assertFalse(bin.exists(record))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun restoreRenamesWhenOriginalPathIsOccupied() {
        val root = tempRoot()
        try {
            val source = File(root, "note.txt").apply { writeText("old") }
            val bin = LocalRecycleBin(root.absolutePath)
            val record = bin.moveToRecycle(entryOf(source), deletedAt = 20L)
            assertNotNull(record)

            source.writeText("new")
            val restoredPath = bin.restore(record)
            val expected = File(root, "note (1).txt")
            assertEquals(DocumentPath.normalize(expected.absolutePath), restoredPath)
            assertEquals("new", source.readText())
            assertEquals("old", expected.readText())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun restoreReturnsNullWhenStoredFileIsGone() {
        val root = tempRoot()
        try {
            val source = File(root, "gone.txt").apply { writeText("x") }
            val bin = LocalRecycleBin(root.absolutePath)
            val record = bin.moveToRecycle(entryOf(source), deletedAt = 30L)
            assertNotNull(record)
            val stored = File(File(root, LocalRecycleBin.RECYCLE_DIR_NAME), record.id)
            assertTrue(stored.delete())
            assertFalse(bin.exists(record))
            assertNull(bin.restore(record))
            // 彻底删除已不存在的文件视为成功（幂等）
            assertTrue(bin.purge(record))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun purgeDeletesStoredFile() {
        val root = tempRoot()
        try {
            val source = File(root, "purge.txt").apply { writeText("x") }
            val bin = LocalRecycleBin(root.absolutePath)
            val record = bin.moveToRecycle(entryOf(source), deletedAt = 40L)
            assertNotNull(record)
            val stored = File(File(root, LocalRecycleBin.RECYCLE_DIR_NAME), record.id)
            assertTrue(stored.isFile)
            assertTrue(bin.purge(record))
            assertFalse(stored.exists())
            assertFalse(bin.exists(record))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun rejectsUnsafeIdsWithoutTouchingFilesOutsideRecycleDir() {
        val root = tempRoot()
        try {
            val outside = File(root, "outside.txt").apply { writeText("keep") }
            val bin = LocalRecycleBin(root.absolutePath)
            val dir = File(root, LocalRecycleBin.RECYCLE_DIR_NAME).apply { mkdirs() }
            // 放一个可能被 ../ 命中的文件：<root>/.zenkit_recycle/../escape -> <root>/escape
            val escapeTarget = File(root, "escape").apply { writeText("outside") }
            val record = RecycleEntry(
                id = "../escape",
                originalPath = DocumentPath.normalize(escapeTarget.absolutePath),
                name = "escape",
                size = 1L,
                deletedAt = 1L,
            )
            assertFalse(bin.exists(record))
            assertNull(bin.restore(record))
            assertFalse(bin.purge(record))
            assertTrue(escapeTarget.isFile)
            assertEquals("outside", escapeTarget.readText())
            assertTrue(outside.isFile)
            // 回收目录合法路径仍正常工作
            val valid = RecycleEntry(id = "item_1", originalPath = "/x", name = "x", size = 0L, deletedAt = 1L)
            File(dir, "item_1").writeText("ok")
            assertTrue(bin.exists(valid))
        } finally {
            root.deleteRecursively()
        }
    }
}
