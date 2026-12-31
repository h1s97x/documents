package com.zenkit.documents.domain

/**
 * 首页 / 搜索页的类型 chip 分类，按系统「文档」的直觉以扩展名归组：
 * DOC（doc / docx / wps / rtf / odt）、XLS（xls / xlsx / ods）、PPT（ppt / pptx / odp）、
 * PDF、TXT（含 Markdown 与各类纯文本）、其他（epub 等）。
 */
enum class TypeCategory(val label: String) {
    ALL("全部"),
    DOC("DOC"),
    XLS("XLS"),
    PPT("PPT"),
    PDF("PDF"),
    TXT("TXT"),
    OTHER("其他"),
    IMAGE("图片"),
    ;

    companion object {
        fun ofExtension(extension: String): TypeCategory = when (extension.lowercase()) {
            "pdf" -> PDF
            "doc", "docx", "wps", "rtf", "odt" -> DOC
            "xls", "xlsx", "ods" -> XLS
            "ppt", "pptx", "odp" -> PPT
            "txt", "md", "markdown", "mdown", "log", "csv", "tsv", "json", "xml", "ini", "cfg", "conf" -> TXT
            "png", "jpg", "jpeg", "webp" -> IMAGE
            else -> OTHER
        }

        fun of(entry: DocumentEntry): TypeCategory = ofExtension(entry.extension)

        fun matches(entry: DocumentEntry, category: TypeCategory): Boolean =
            category == ALL || of(entry) == category

        fun filter(documents: List<DocumentEntry>, category: TypeCategory): List<DocumentEntry> =
            if (category == ALL) documents else documents.filter { of(it) == category }

        /** 实际可用的类型 chip：始终包含「全部」，其余仅列出当前文档里真实存在的类型（固定顺序）。 */
        fun available(documents: List<DocumentEntry>): List<TypeCategory> {
            if (documents.isEmpty()) return listOf(ALL)
            val present = documents.mapTo(HashSet()) { of(it) }
            return listOf(ALL) + entries.filter { it != ALL && it in present }
        }
    }
}
