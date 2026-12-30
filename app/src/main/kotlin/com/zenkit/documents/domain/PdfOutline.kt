package com.zenkit.documents.domain

/** PDF 大纲（书签）条目：[pageIndex] 为从 0 开始的页下标，[level] 为嵌套层级（顶层为 0）。 */
data class PdfOutlineItem(
    val title: String,
    val pageIndex: Int,
    val level: Int,
)
