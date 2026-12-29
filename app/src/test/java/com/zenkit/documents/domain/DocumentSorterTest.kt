package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DocumentSorterTest {

    private fun doc(name: String, size: Long = 0L, modifiedAt: Long = 0L, path: String = "/storage/emulated/0/$name") =
        DocumentEntry(path = path, name = name, size = size, modifiedAt = modifiedAt)

    private val docs = listOf(
        doc("b.pdf", size = 300, modifiedAt = 100),
        doc("A.md", size = 100, modifiedAt = 300),
        doc("c.txt", size = 200, modifiedAt = 200),
        doc("d.docx", size = 200, modifiedAt = 200),
        doc("e.xlsx", size = 50, modifiedAt = 400),
    )

    @Test
    fun modifiedDescIsDefaultAndStableByName() {
        assertEquals(listOf("e.xlsx", "A.md", "c.txt", "d.docx", "b.pdf"), DocumentSorter.sort(docs, SortOrder.MODIFIED_DESC).map { it.name })
    }

    @Test
    fun nameAscIsCaseInsensitive() {
        assertEquals(listOf("A.md", "b.pdf", "c.txt", "d.docx", "e.xlsx"), DocumentSorter.sort(docs, SortOrder.NAME_ASC).map { it.name })
    }

    @Test
    fun sizeDescTiesByName() {
        assertEquals(listOf("b.pdf", "c.txt", "d.docx", "A.md", "e.xlsx"), DocumentSorter.sort(docs, SortOrder.SIZE_DESC).map { it.name })
    }

    @Test
    fun typeAscGroupsByKindThenName() {
        // DocumentKind 顺序：PDF → WORD → TEXT → MARKDOWN → OTHER
        assertEquals(
            listOf("b.pdf", "d.docx", "c.txt", "A.md", "e.xlsx"),
            DocumentSorter.sort(docs, SortOrder.TYPE_ASC).map { it.name },
        )
    }

    @Test
    fun reversedFlipsAnySortOrder() {
        assertEquals(
            listOf("b.pdf", "d.docx", "c.txt", "A.md", "e.xlsx"),
            DocumentSorter.sort(docs, SortOrder.MODIFIED_DESC, reversed = true).map { it.name },
        )
        assertEquals(
            listOf("e.xlsx", "d.docx", "c.txt", "b.pdf", "A.md"),
            DocumentSorter.sort(docs, SortOrder.NAME_ASC, reversed = true).map { it.name },
        )
        assertEquals(
            listOf("e.xlsx", "A.md", "d.docx", "c.txt", "b.pdf"),
            DocumentSorter.sort(docs, SortOrder.SIZE_DESC, reversed = true).map { it.name },
        )
        assertEquals(
            listOf("e.xlsx", "A.md", "c.txt", "d.docx", "b.pdf"),
            DocumentSorter.sort(docs, SortOrder.TYPE_ASC, reversed = true).map { it.name },
        )
    }

    @Test
    fun defaultDescendingMatchesNaturalDirection() {
        assertTrue(SortOrder.MODIFIED_DESC.defaultDescending)
        assertTrue(SortOrder.SIZE_DESC.defaultDescending)
        assertTrue(!SortOrder.NAME_ASC.defaultDescending)
        assertTrue(!SortOrder.TYPE_ASC.defaultDescending)
    }

    @Test
    fun filterSelectsKindAndAllKeepsEverything() {
        assertEquals(listOf("b.pdf"), DocumentSorter.filter(docs, CategoryFilter.PDF).map { it.name })
        assertEquals(listOf("A.md"), DocumentSorter.filter(docs, CategoryFilter.MARKDOWN).map { it.name })
        assertEquals(listOf("d.docx"), DocumentSorter.filter(docs, CategoryFilter.WORD).map { it.name })
        assertEquals(listOf("c.txt"), DocumentSorter.filter(docs, CategoryFilter.TEXT).map { it.name })
        assertEquals(listOf("e.xlsx"), DocumentSorter.filter(docs, CategoryFilter.OTHER).map { it.name })
        assertEquals(5, DocumentSorter.filter(docs, CategoryFilter.ALL).size)
    }

    @Test
    fun visibleCombinesSearchFilterAndSort() {
        val result = DocumentSorter.visible(docs, query = "文档", filter = CategoryFilter.ALL, order = SortOrder.MODIFIED_DESC)
        assertEquals(emptyList(), result)

        val list = listOf(
            doc("2026 周报.pdf", modifiedAt = 10),
            doc("2025 周报.docx", modifiedAt = 50),
            doc("周报.txt", modifiedAt = 30),
        )
        // 不支持排除语法：「-2026」按普通关键词处理，所有关键词都要命中才算匹配
        val noMatch = DocumentSorter.visible(list, query = "周报 -2026", filter = CategoryFilter.ALL, order = SortOrder.MODIFIED_DESC)
        assertTrue(noMatch.isEmpty())
        assertEquals(
            listOf("2025 周报.docx", "周报.txt", "2026 周报.pdf"),
            DocumentSorter.visible(list, query = "周报", filter = CategoryFilter.ALL, order = SortOrder.MODIFIED_DESC).map { it.name },
        )
        assertEquals(
            listOf("2025 周报.docx"),
            DocumentSorter.visible(list, query = "周报", filter = CategoryFilter.WORD, order = SortOrder.MODIFIED_DESC).map { it.name },
        )
    }

    @Test
    fun countsByCategory() {
        val counts = DocumentSorter.counts(docs)
        assertEquals(5, counts[CategoryFilter.ALL])
        assertEquals(1, counts[CategoryFilter.PDF])
        assertEquals(1, counts[CategoryFilter.WORD])
        assertEquals(1, counts[CategoryFilter.TEXT])
        assertEquals(1, counts[CategoryFilter.MARKDOWN])
        assertEquals(1, counts[CategoryFilter.OTHER])
        assertEquals(0, DocumentSorter.counts(emptyList())[CategoryFilter.PDF])
    }
}
