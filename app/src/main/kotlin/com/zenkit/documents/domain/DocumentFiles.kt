package com.zenkit.documents.domain

/** 写操作结果：成功返回落盘后的路径与文件名，失败带可展示给用户的中文原因。 */
sealed interface FileOpResult {
    data class Success(val path: String, val name: String) : FileOpResult

    data class Failure(val message: String) : FileOpResult
}

/** 编辑器读取已有纯文本的结果：成功返回解码后的文本与识别出的编码，失败区分文件过大与无法读取。 */
sealed interface PlainTextResult {
    data class Success(val text: String, val encoding: TextEncoding) : PlainTextResult

    data object TooLarge : PlainTextResult

    data object Unreadable : PlainTextResult
}

/**
 * 本应用新增的写操作抽象（Android 侧用 ContentResolver + File + 系统 PdfDocument 实现，
 * JVM 单测用假实现）：导入文档、新建/保存文本、文本/Markdown 转 PDF、图片转 PDF。
 */
interface DocumentFiles {
    fun appDocumentsDir(): String

    fun importFromUri(uri: String): FileOpResult

    fun createTextPdf(uri: String): FileOpResult

    fun createImagePdf(uris: List<String>): FileOpResult

    /** [path] 非空表示覆盖已有文本文件（编辑器再次保存），否则在应用文档目录下按 [name] 新建。 */
    fun writeTextFile(path: String?, name: String, content: String): FileOpResult

    fun readPlainText(path: String): PlainTextResult

    /** 重命名「我的文档」内的文件：保留扩展名、重名自动追加序号，成功返回新路径与文件名。 */
    fun renameDocument(path: String, newName: String): FileOpResult = FileOpResult.Failure("暂不支持重命名")

    /** 把外部目录的文档移入「我的文档」：重名自动追加序号，成功返回新路径与文件名。 */
    fun moveToAppDir(path: String): FileOpResult = FileOpResult.Failure("暂不支持移动")

    companion object {
        /** 编辑器整文载入文本框的大小上限，超过时提示无法编辑。 */
        const val MAX_EDIT_BYTES = 4L * 1024 * 1024
    }
}

/** 未提供写实现时的兜底（JVM 测试默认构造用）。 */
object UnsupportedDocumentFiles : DocumentFiles {
    override fun appDocumentsDir(): String = ""

    override fun importFromUri(uri: String): FileOpResult = FileOpResult.Failure("暂不支持导入")

    override fun createTextPdf(uri: String): FileOpResult = FileOpResult.Failure("暂不支持转换")

    override fun createImagePdf(uris: List<String>): FileOpResult = FileOpResult.Failure("暂不支持转换")

    override fun writeTextFile(path: String?, name: String, content: String): FileOpResult =
        FileOpResult.Failure("暂不支持保存")

    override fun readPlainText(path: String): PlainTextResult = PlainTextResult.Unreadable
}
