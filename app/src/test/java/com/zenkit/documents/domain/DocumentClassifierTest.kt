package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DocumentClassifierTest {

    @Test
    fun recognizesCommonDocumentExtensions() {
        assertEquals(DocumentKind.PDF, DocumentClassifier.kindOf("合同.pdf"))
        assertEquals(DocumentKind.PDF, DocumentClassifier.kindOf("SCAN.PDF"))
        assertEquals(DocumentKind.WORD, DocumentClassifier.kindOf("周报.docx"))
        assertEquals(DocumentKind.WORD, DocumentClassifier.kindOf("旧文档.doc"))
        assertEquals(DocumentKind.TEXT, DocumentClassifier.kindOf("notes.txt"))
        assertEquals(DocumentKind.TEXT, DocumentClassifier.kindOf("data.json"))
        assertEquals(DocumentKind.MARKDOWN, DocumentClassifier.kindOf("README.md"))
        assertEquals(DocumentKind.MARKDOWN, DocumentClassifier.kindOf("说明.MARKDOWN"))
        assertEquals(DocumentKind.OTHER, DocumentClassifier.kindOf("预算.xlsx"))
        assertEquals(DocumentKind.OTHER, DocumentClassifier.kindOf("演示.pptx"))
        assertEquals(DocumentKind.OTHER, DocumentClassifier.kindOf("小说.epub"))
    }

    @Test
    fun recognizesImageExports() {
        assertEquals(DocumentKind.IMAGE, DocumentClassifier.kindOf("photo.jpg"))
        assertEquals(DocumentKind.IMAGE, DocumentClassifier.kindOf("截图.PNG"))
        assertEquals(DocumentKind.IMAGE, DocumentClassifier.kindOf("scan.jpeg"))
        assertEquals(DocumentKind.IMAGE, DocumentClassifier.kindOf("page.webp"))
        assertTrue(DocumentClassifier.isImage("a.png"))
        assertFalse(DocumentClassifier.isImage("a.pdf"))
        assertTrue(DocumentClassifier.matchesFilter(DocumentKind.IMAGE, CategoryFilter.IMAGE))
        assertFalse(DocumentClassifier.matchesFilter(DocumentKind.IMAGE, CategoryFilter.PDF))
        assertEquals("image/png", DocumentClassifier.mimeOf("a.png"))
        assertEquals("image/jpeg", DocumentClassifier.mimeOf("a.jpg"))
        assertEquals("image/webp", DocumentClassifier.mimeOf("a.webp"))
    }

    @Test
    fun ignoresNonDocuments() {
        assertNull(DocumentClassifier.kindOf("photo.gif"))
        assertNull(DocumentClassifier.kindOf("app.apk"))
        assertNull(DocumentClassifier.kindOf("noext"))
        assertNull(DocumentClassifier.kindOf(".pdf"))
        assertFalse(DocumentClassifier.isDocument("video.mp4"))
        assertTrue(DocumentClassifier.isDocument("readme.md"))
    }

    @Test
    fun filterMatching() {
        assertTrue(DocumentClassifier.matchesFilter(DocumentKind.PDF, CategoryFilter.ALL))
        assertTrue(DocumentClassifier.matchesFilter(DocumentKind.PDF, CategoryFilter.PDF))
        assertFalse(DocumentClassifier.matchesFilter(DocumentKind.PDF, CategoryFilter.WORD))
        assertTrue(DocumentClassifier.matchesFilter(DocumentKind.MARKDOWN, CategoryFilter.MARKDOWN))
        assertTrue(DocumentClassifier.matchesFilter(DocumentKind.OTHER, CategoryFilter.OTHER))
    }

    @Test
    fun mimeTypesCoverViewersAndShare() {
        assertEquals("application/pdf", DocumentClassifier.mimeOf("a.pdf"))
        assertEquals("text/plain", DocumentClassifier.mimeOf("a.txt"))
        assertEquals("text/markdown", DocumentClassifier.mimeOf("README.md"))
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            DocumentClassifier.mimeOf("a.docx"),
        )
        assertEquals("application/octet-stream", DocumentClassifier.mimeOf("a.bin"))
    }
}
