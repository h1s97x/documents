package com.zenkit.documents.domain

/** PDF 工具可用的输入文件：路径、展示名与已确认的页数。 */
data class PdfToolSource(val path: String, val name: String, val pageCount: Int) {
    val valid: Boolean
        get() = pageCount > 0
}

/** 页面导出的图片格式（系统 PdfRenderer 渲染后压缩编码）。 */
enum class PdfImageFormat(val extension: String, val mimeType: String, val label: String) {
    PNG("png", "image/png", "PNG"),
    JPEG("jpg", "image/jpeg", "JPG"),
}

/** 合并计划：参与合并的源文件顺序、合计页数与最终输出文件名（已避开重名）。 */
data class PdfMergePlan(
    val sources: List<PdfToolSource>,
    val totalPages: Int,
    val outputName: String,
)

/** 拆分计划的单个输出文件：范围标签、0 起始页索引与最终文件名。 */
data class PdfSplitOutput(val name: String, val label: String, val pages: List<Int>)

/** 拆分计划：源文件名、总页数与按顺序生成的输出文件。 */
data class PdfSplitPlan(
    val sourceName: String,
    val totalPages: Int,
    val outputs: List<PdfSplitOutput>,
)

/** 导出图片计划的单张产物：文件名与 0 起始页索引（[pageNumber] 为 1 起始展示页码）。 */
data class PdfImageOutput(val name: String, val pageIndex: Int, val pageNumber: Int)

/** PDF 工具的纯逻辑计划：合并顺序与命名、拆分分组与命名、导出图片命名，全部避开同目录重名。 */
object PdfToolPlans {
    const val MERGE_BASE = "合并文档"
    const val SPLIT_MAX_OUTPUTS = 200
    const val EXPORT_MAX_IMAGES = 300

    /** 合并输出文件名：以首个源文件主名加「-合并」，没有可用主名时用「合并文档」。 */
    fun mergeOutputName(firstSourceName: String?, existingNames: Collection<String>): String {
        val stem = stemOf(firstSourceName)
        val base = if (stem.isEmpty()) MERGE_BASE else "$stem-合并"
        return DocumentNaming.uniqueName(DocumentNaming.sanitizeFileName("$base.pdf"), existingNames)
    }

    /** 生成合并计划；源文件为空或存在页数无效的条目时返回 null。 */
    fun mergePlan(sources: List<PdfToolSource>, existingNames: Collection<String>): PdfMergePlan? {
        if (sources.isEmpty() || sources.any { !it.valid }) return null
        return PdfMergePlan(
            sources = sources,
            totalPages = sources.sumOf { it.pageCount },
            outputName = mergeOutputName(sources.first().name, existingNames),
        )
    }

    /** 合并顺序调整：把 [index] 处条目上移 / 下移 [delta] 位，越界时原样返回。 */
    fun moveSource(sources: List<PdfToolSource>, index: Int, delta: Int): List<PdfToolSource> {
        val target = index + delta
        if (index !in sources.indices || target !in sources.indices || delta == 0) return sources
        val next = sources.toMutableList()
        val item = next.removeAt(index)
        next.add(target, item)
        return next
    }

    /** 按页索引分组生成拆分计划：连续页命名为「主名_1-3.pdf」，单页为「主名_5.pdf」。 */
    fun splitByGroups(
        sourceName: String,
        groups: List<List<Int>>,
        existingNames: Collection<String>,
    ): PdfSplitPlan {
        val stem = stemOf(sourceName).ifEmpty { "文档" }
        val taken = existingNames.toMutableList()
        val outputs = groups.map { group ->
            val ordered = group.sorted()
            val label = groupLabel(ordered)
            val desired = DocumentNaming.sanitizeFileName("${stem}_$label.pdf")
            val name = DocumentNaming.uniqueName(desired, taken)
            taken += name
            PdfSplitOutput(name = name, label = label, pages = ordered)
        }
        return PdfSplitPlan(sourceName = sourceName, totalPages = 0, outputs = outputs)
    }

    /** 按页码范围区间生成拆分计划：每个区间拆成一个文件。 */
    fun splitBySegments(
        sourceName: String,
        totalPages: Int,
        segments: List<PdfPageSegment>,
        existingNames: Collection<String>,
    ): PdfSplitPlan =
        splitByGroups(sourceName, segments.map { it.pages }, existingNames).copy(totalPages = totalPages)

    /** 每页拆成单独文件的计划；页数非法时返回空输出。 */
    fun splitEveryPage(
        sourceName: String,
        totalPages: Int,
        existingNames: Collection<String>,
    ): PdfSplitPlan {
        val groups = (0 until totalPages.coerceAtLeast(0)).map { listOf(it) }
        return splitByGroups(sourceName, groups, existingNames).copy(totalPages = totalPages)
    }

    /** 导出图片计划：按页索引顺序生成「主名_页码.扩展名」，重名自动追加序号。 */
    fun imageOutputs(
        sourceName: String,
        pageIndices: List<Int>,
        format: PdfImageFormat,
        existingNames: Collection<String>,
    ): List<PdfImageOutput> {
        val stem = stemOf(sourceName).ifEmpty { "文档" }
        val taken = existingNames.toMutableList()
        return pageIndices.map { index ->
            val pageNumber = index + 1
            val desired = DocumentNaming.sanitizeFileName("${stem}_$pageNumber.${format.extension}")
            val name = DocumentNaming.uniqueName(desired, taken)
            taken += name
            PdfImageOutput(name = name, pageIndex = index, pageNumber = pageNumber)
        }
    }

    /** 页索引分组的展示标签：单页为页码，连续多页为「起始-结束」，否则用逗号连接。 */
    fun groupLabel(pages: List<Int>): String {
        if (pages.isEmpty()) return "空"
        val numbers = pages.sorted().map { it + 1 }
        if (numbers.size == 1) return numbers.first().toString()
        val contiguous = numbers.indices.all { i -> i == 0 || numbers[i] == numbers[i - 1] + 1 }
        return if (contiguous) "${numbers.first()}-${numbers.last()}" else numbers.joinToString(",")
    }

    private fun stemOf(name: String?): String {
        val raw = name?.takeIf { it.isNotBlank() } ?: return ""
        return DocumentNaming.stripExtension(DocumentNaming.sanitizeFileName(raw))
            .takeIf { it != "未命名" } ?: ""
    }
}
