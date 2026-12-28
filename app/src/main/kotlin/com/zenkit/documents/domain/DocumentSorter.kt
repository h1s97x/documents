package com.zenkit.documents.domain

object DocumentSorter {
    fun filter(docs: List<DocumentEntry>, filter: CategoryFilter): List<DocumentEntry> =
        if (filter == CategoryFilter.ALL) docs else docs.filter { DocumentClassifier.matchesFilter(it.kind, filter) }

    fun sort(docs: List<DocumentEntry>, order: SortOrder): List<DocumentEntry> = when (order) {
        SortOrder.MODIFIED_DESC -> docs.sortedWith(
            compareByDescending<DocumentEntry> { it.modifiedAt }.thenBy { it.name.lowercase() },
        )

        SortOrder.NAME_ASC -> docs.sortedWith(
            compareBy<DocumentEntry> { it.name.lowercase() }.thenByDescending { it.modifiedAt },
        )

        SortOrder.SIZE_DESC -> docs.sortedWith(
            compareByDescending<DocumentEntry> { it.size }.thenBy { it.name.lowercase() },
        )
    }

    /** 首页可见列表：先按名称搜索，再按分类筛选，最后排序。 */
    fun visible(
        docs: List<DocumentEntry>,
        query: String,
        filter: CategoryFilter,
        order: SortOrder,
    ): List<DocumentEntry> = sort(filter(DocumentSearch.filter(docs, query), filter), order)

    fun counts(docs: List<DocumentEntry>): Map<CategoryFilter, Int> {
        val kinds = IntArray(DocumentKind.entries.size)
        for (doc in docs) kinds[doc.kind.ordinal]++
        return CategoryFilter.entries.associateWith { filter ->
            if (filter == CategoryFilter.ALL) {
                docs.size
            } else {
                kinds[DocumentKind.valueOf(filter.name).ordinal]
            }
        }
    }
}
