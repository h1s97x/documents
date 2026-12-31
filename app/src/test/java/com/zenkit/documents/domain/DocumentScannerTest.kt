package com.zenkit.documents.domain

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class FakeDocumentFileSystem(
    private val dirs: Map<String, List<FileNode>>,
) : DocumentFileSystem {
    override fun list(dir: String): List<FileNode> = dirs[dir] ?: throw IllegalStateException("无法读取 $dir")
}

class DocumentScannerTest {

    private val root = "/storage/emulated/0"

    private fun file(path: String, size: Long = 10L, modifiedAt: Long = 0L) =
        FileNode(path, DocumentPath.nameOf(path), isDirectory = false, size = size, modifiedAt = modifiedAt)

    private fun dir(path: String) =
        FileNode(path, DocumentPath.nameOf(path), isDirectory = true, size = 0L, modifiedAt = 0L)

    @Test
    fun collectsDocumentsRecursivelyAndSkipsNoise() = runBlocking {
        val fs = FakeDocumentFileSystem(
            mapOf(
                root to listOf(
                    dir("$root/Documents"),
                    dir("$root/Android"),
                    dir("$root/.hidden"),
                    file("$root/photo.jpg"),
                    file("$root/说明.txt", size = 5L, modifiedAt = 100L),
                ),
                "$root/Documents" to listOf(
                    file("$root/Documents/合同.pdf", size = 2048L, modifiedAt = 200L),
                    file("$root/Documents/周报.docx"),
                    file("$root/.secret.md"),
                    dir("$root/Documents/子目录"),
                ),
                "$root/Documents/子目录" to listOf(
                    file("$root/Documents/子目录/README.md"),
                    file("$root/Documents/子目录/预算.xlsx"),
                ),
                "$root/Android" to listOf(file("$root/Android/cache.pdf")),
            ),
        )
        val index = DocumentScanner(fs).scan(root)
        val paths = index.documents.map { it.path }.toSet()
        assertEquals(
            setOf(
                "$root/说明.txt",
                "$root/Documents/合同.pdf",
                "$root/Documents/周报.docx",
                "$root/Documents/子目录/README.md",
                "$root/Documents/子目录/预算.xlsx",
            ),
            paths,
        )
        assertFalse(index.truncated)
        val contract = index.documents.first { it.name == "合同.pdf" }
        assertEquals(2048L, contract.size)
        assertEquals(200L, contract.modifiedAt)
        assertEquals(DocumentKind.PDF, contract.kind)
    }

    @Test
    fun imagesOnlyCollectedInsideAppDir() = runBlocking {
        val appDir = DocumentNaming.appDir(root)
        val fs = FakeDocumentFileSystem(
            mapOf(
                root to listOf(dir("$root/Documents"), dir("$root/DCIM"), file("$root/shot.png")),
                "$root/Documents" to listOf(dir(appDir), file("$root/Documents/scan.jpg")),
                appDir to listOf(file("$appDir/导出_1.png"), file("$appDir/说明.txt")),
                "$root/DCIM" to listOf(file("$root/DCIM/photo.jpeg")),
            ),
        )
        val index = DocumentScanner(fs).scan(root)
        assertEquals(
            setOf("$appDir/导出_1.png", "$appDir/说明.txt"),
            index.documents.map { it.path }.toSet(),
        )
        assertEquals(DocumentKind.IMAGE, index.documents.first { it.name == "导出_1.png" }.kind)
    }

    @Test
    fun unreadableDirectoriesAreSkipped() = runBlocking {
        val fs = FakeDocumentFileSystem(
            mapOf(
                root to listOf(dir("$root/Secret"), file("$root/a.txt")),
            ),
        )
        val index = DocumentScanner(fs).scan(root)
        assertEquals(listOf("$root/a.txt"), index.documents.map { it.path })
    }

    @Test
    fun respectsVisitedLimitAndMarksTruncated() = runBlocking {
        val fs = FakeDocumentFileSystem(
            mapOf(
                root to (1..10).map { file("$root/doc$it.txt") },
            ),
        )
        val index = DocumentScanner(fs).scan(root, maxVisited = 4)
        assertEquals(4, index.documents.size)
        assertTrue(index.truncated)
        assertEquals(4, index.visitedCount)
    }

    @Test
    fun stopsWhenCancelled() = runBlocking {
        val fs = FakeDocumentFileSystem(
            mapOf(
                root to listOf(dir("$root/A"), dir("$root/B"), file("$root/a.txt")),
                "$root/A" to listOf(file("$root/A/b.txt")),
                "$root/B" to listOf(file("$root/B/c.txt")),
            ),
        )
        val index = DocumentScanner(fs).scan(root, isCancelled = { true })
        assertTrue(index.documents.isEmpty())
    }

    @Test
    fun doesNotLoopOnRepeatedDirectories() = runBlocking {
        val fs = FakeDocumentFileSystem(
            mapOf(
                root to listOf(dir("$root/Loop"), file("$root/a.txt")),
                "$root/Loop" to listOf(dir(root), file("$root/Loop/b.txt")),
            ),
        )
        val index = DocumentScanner(fs).scan(root)
        assertEquals(setOf("$root/a.txt", "$root/Loop/b.txt"), index.documents.map { it.path }.toSet())
    }
}
