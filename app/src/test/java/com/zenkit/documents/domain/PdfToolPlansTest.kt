package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PdfToolPlansTest {

    private fun source(name: String, pages: Int = 2): PdfToolSource =
        PdfToolSource(path = "/storage/$name", name = name, pageCount = pages)

    @Test
    fun mergePlanSumsPagesAndBuildsUniqueName() {
        val plan = PdfToolPlans.mergePlan(
            listOf(source("扫描件.pdf", 3), source("合同.pdf", 2)),
            existingNames = listOf("扫描件-合并.pdf"),
        )
        val merge = assertNotNull(plan)
        assertEquals(5, merge.totalPages)
        assertEquals("扫描件-合并 (1).pdf", merge.outputName)
        assertEquals(listOf("扫描件", "合同"), merge.sources.map { DocumentNaming.stripExtension(it.name) })
    }

    @Test
    fun mergePlanFallsBackToDefaultNameAndRejectsInvalid() {
        val fallback = assertNotNull(PdfToolPlans.mergePlan(listOf(source("   ", 1)), emptyList()))
        assertEquals("合并文档.pdf", fallback.outputName)
        assertNull(PdfToolPlans.mergePlan(emptyList(), emptyList()))
        assertNull(PdfToolPlans.mergePlan(listOf(source("a.pdf", 0)), emptyList()))
    }

    @Test
    fun moveSourceSwapsWithinBoundsAndIgnoresEdges() {
        val sources = listOf(source("a.pdf"), source("b.pdf"), source("c.pdf"))
        val movedDown = PdfToolPlans.moveSource(sources, 0, 1)
        assertEquals(listOf("b.pdf", "a.pdf", "c.pdf"), movedDown.map { it.name })
        val movedUp = PdfToolPlans.moveSource(sources, 2, -1)
        assertEquals(listOf("a.pdf", "c.pdf", "b.pdf"), movedUp.map { it.name })
        assertEquals(sources, PdfToolPlans.moveSource(sources, 0, -1))
        assertEquals(sources, PdfToolPlans.moveSource(sources, 2, 1))
        assertEquals(sources, PdfToolPlans.moveSource(sources, 9, 1))
    }

    @Test
    fun splitBySegmentsNamesEachOutputAndAvoidsCollisions() {
        val segments = (PdfPageRange.parse("1-3,5,7-9", totalPages = 9) as PdfRangeResult.Success).segments
        val plan = PdfToolPlans.splitBySegments(
            sourceName = "扫描件.pdf",
            totalPages = 9,
            segments = segments,
            existingNames = listOf("扫描件_5.pdf"),
        )
        assertEquals(9, plan.totalPages)
        assertEquals(listOf("扫描件_1-3.pdf", "扫描件_5 (1).pdf", "扫描件_7-9.pdf"), plan.outputs.map { it.name })
        assertEquals(listOf("1-3", "5", "7-9"), plan.outputs.map { it.label })
        assertEquals(listOf(0, 1, 2), plan.outputs.first().pages)
    }

    @Test
    fun splitEveryPageProducesOneFilePerPage() {
        val plan = PdfToolPlans.splitEveryPage("报告.pdf", 3, existingNames = listOf("报告_2.pdf"))
        assertEquals(3, plan.totalPages)
        assertEquals(listOf("报告_1.pdf", "报告_2 (1).pdf", "报告_3.pdf"), plan.outputs.map { it.name })
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), plan.outputs.map { it.pages })
        assertEquals(0, PdfToolPlans.splitEveryPage("空.pdf", 0, emptyList()).outputs.size)
    }

    @Test
    fun imageOutputsUsePageNumberAndFormatExtension() {
        val png = PdfToolPlans.imageOutputs(
            sourceName = "扫描件.pdf",
            pageIndices = listOf(0, 2),
            format = PdfImageFormat.PNG,
            existingNames = listOf("扫描件_1.png"),
        )
        assertEquals(listOf("扫描件_1 (1).png", "扫描件_3.png"), png.map { it.name })
        assertEquals(listOf(0, 2), png.map { it.pageIndex })
        assertEquals(listOf(1, 3), png.map { it.pageNumber })

        val jpg = PdfToolPlans.imageOutputs("报告", listOf(1), PdfImageFormat.JPEG, emptyList())
        assertEquals("报告_2.jpg", jpg.single().name)
        assertEquals("image/jpeg", PdfImageFormat.JPEG.mimeType)
    }

    @Test
    fun groupLabelDescribesRangeOrList() {
        assertEquals("5", PdfToolPlans.groupLabel(listOf(4)))
        assertEquals("1-3", PdfToolPlans.groupLabel(listOf(0, 1, 2)))
        assertEquals("1,3", PdfToolPlans.groupLabel(listOf(0, 2)))
    }
}
