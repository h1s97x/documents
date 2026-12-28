package com.zenkit.documents.data

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalDocumentFileSystemTest {

    @Test
    fun listsFilesAndDirectoriesWithMetadata() {
        val root = Files.createTempDirectory("documents-fs-test").toFile()
        try {
            val doc = File(root, "报告.txt")
            doc.writeText("hello")
            val dir = File(root, "子目录")
            assertTrue(dir.mkdir())
            File(dir, "inner.pdf").writeText("pdf")

            val nodes = LocalDocumentFileSystem().list(root.absolutePath)
            assertEquals(setOf("报告.txt", "子目录"), nodes.map { it.name }.toSet())

            val fileNode = nodes.first { it.name == "报告.txt" }
            assertFalse(fileNode.isDirectory)
            assertEquals(5L, fileNode.size)
            assertTrue(fileNode.modifiedAt > 0L)
            assertEquals(File(doc.absolutePath).absolutePath.replace('\\', '/'), fileNode.path)

            val dirNode = nodes.first { it.name == "子目录" }
            assertTrue(dirNode.isDirectory)
            assertEquals(0L, dirNode.size)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun returnsEmptyForMissingOrUnreadableDirectory() {
        val missing = File(System.getProperty("java.io.tmpdir"), "documents-no-such-dir-${System.nanoTime()}")
        assertTrue(LocalDocumentFileSystem().list(missing.absolutePath).isEmpty())
    }
}
