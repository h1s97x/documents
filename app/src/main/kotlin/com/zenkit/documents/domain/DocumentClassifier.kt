package com.zenkit.documents.domain

object DocumentClassifier {
    private val kindByExtension: Map<String, DocumentKind> = mapOf(
        "pdf" to DocumentKind.PDF,
        "doc" to DocumentKind.WORD,
        "docx" to DocumentKind.WORD,
        "wps" to DocumentKind.WORD,
        "rtf" to DocumentKind.WORD,
        "txt" to DocumentKind.TEXT,
        "log" to DocumentKind.TEXT,
        "csv" to DocumentKind.TEXT,
        "tsv" to DocumentKind.TEXT,
        "json" to DocumentKind.TEXT,
        "xml" to DocumentKind.TEXT,
        "ini" to DocumentKind.TEXT,
        "cfg" to DocumentKind.TEXT,
        "conf" to DocumentKind.TEXT,
        "md" to DocumentKind.MARKDOWN,
        "markdown" to DocumentKind.MARKDOWN,
        "mdown" to DocumentKind.MARKDOWN,
        "xls" to DocumentKind.OTHER,
        "xlsx" to DocumentKind.OTHER,
        "ppt" to DocumentKind.OTHER,
        "pptx" to DocumentKind.OTHER,
        "odt" to DocumentKind.OTHER,
        "ods" to DocumentKind.OTHER,
        "odp" to DocumentKind.OTHER,
        "epub" to DocumentKind.OTHER,
        // 图片只收录「我的文档」内的导出 / 导入产物，扫描外部目录时由 DocumentScanner 排除
        "png" to DocumentKind.IMAGE,
        "jpg" to DocumentKind.IMAGE,
        "jpeg" to DocumentKind.IMAGE,
        "webp" to DocumentKind.IMAGE,
    )

    fun kindOf(name: String): DocumentKind? = kindByExtension[DocumentPath.extensionOf(name)]

    fun isDocument(name: String): Boolean = kindOf(name) != null

    fun isImage(name: String): Boolean = kindOf(name) == DocumentKind.IMAGE

    fun matchesFilter(kind: DocumentKind, filter: CategoryFilter): Boolean = when (filter) {
        CategoryFilter.ALL -> true
        CategoryFilter.PDF -> kind == DocumentKind.PDF
        CategoryFilter.WORD -> kind == DocumentKind.WORD
        CategoryFilter.TEXT -> kind == DocumentKind.TEXT
        CategoryFilter.MARKDOWN -> kind == DocumentKind.MARKDOWN
        CategoryFilter.OTHER -> kind == DocumentKind.OTHER
        CategoryFilter.IMAGE -> kind == DocumentKind.IMAGE
    }

    fun mimeOf(name: String): String = when (DocumentPath.extensionOf(name)) {
        "pdf" -> "application/pdf"
        "txt", "log", "ini", "cfg", "conf" -> "text/plain"
        "md", "markdown", "mdown" -> "text/markdown"
        "csv" -> "text/csv"
        "tsv" -> "text/tab-separated-values"
        "json" -> "application/json"
        "xml" -> "text/xml"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "wps" -> "application/vnd.ms-works"
        "rtf" -> "application/rtf"
        "xls" -> "application/vnd.ms-excel"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "ppt" -> "application/vnd.ms-powerpoint"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "odt" -> "application/vnd.oasis.opendocument.text"
        "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
        "odp" -> "application/vnd.oasis.opendocument.presentation"
        "epub" -> "application/epub+zip"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        else -> "application/octet-stream"
    }
}
