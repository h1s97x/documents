package com.zenkit.documents.domain

/** 本应用自己的文档目录、文件名清洗与重名规避；新建 / 导入 / 导出 PDF 都落到这里。 */
object DocumentNaming {
    const val APP_DIR_NAME = "我的文档"
    const val UNTITLED_TEXT = "新建文本"
    private const val MAX_NAME_LENGTH = 120

    /** 应用自己的文档目录：`<存储根>/Documents/我的文档`。 */
    fun appDir(root: String): String =
        DocumentPath.normalize("${DocumentPath.normalize(root)}/Documents/$APP_DIR_NAME")

    fun isInside(path: String, dir: String): Boolean {
        if (dir.isEmpty()) return false
        val p = DocumentPath.normalize(path)
        val d = DocumentPath.normalize(dir)
        return p.startsWith("$d/", ignoreCase = true)
    }

    /** 去掉路径分隔符与系统非法字符，去掉首尾空白和末尾的点，空名回退为「未命名」。 */
    fun sanitizeFileName(raw: String): String {
        val cleaned = buildString {
            for (ch in raw.trim()) {
                append(
                    when {
                        ch.code < 32 -> ' '
                        ch in "\\/:*?\"<>|" -> '_'
                        else -> ch
                    },
                )
            }
        }.trim().trimEnd('.').trim()
        val safe = cleaned.ifEmpty { "未命名" }
        if (safe.length <= MAX_NAME_LENGTH) return safe
        // 超长截断时保留扩展名，避免长文件名的类型后缀被切掉导致无法识别
        val ext = DocumentPath.extensionOf(safe)
        val suffix = if (ext.isEmpty() || ext.length > MAX_EXTENSION_LENGTH) "" else ".$ext"
        val stem = if (suffix.isEmpty()) safe else stripExtension(safe)
        val budget = MAX_NAME_LENGTH - suffix.length
        val cut = stem.take(budget).trimEnd('.', ' ').ifEmpty { "未命名" }
        return cut + suffix
    }

    private const val MAX_EXTENSION_LENGTH = 16

    /** 新建文本文件名：空名回退为「新建文本.txt」；清洗后若没有扩展名则补 `.txt`。 */
    fun ensureTextFileName(raw: String): String {
        if (raw.isBlank()) return "$UNTITLED_TEXT.txt"
        val base = sanitizeFileName(raw)
        return if (DocumentPath.extensionOf(base).isEmpty()) "$base.txt" else base
    }

    /** 由源文件名推导 PDF 文件名（保留主名，去掉原扩展名）。 */
    fun pdfFileNameFor(sourceName: String): String {
        val stem = stripExtension(sanitizeFileName(sourceName)).ifEmpty { "文档" }
        return "$stem.pdf"
    }

    fun stripExtension(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot <= 0) name else name.substring(0, dot)
    }

    /** 若 [desired] 与已有文件名（忽略大小写）冲突，依次尝试「主名 (1).扩展名」「主名 (2).扩展名」。 */
    fun uniqueName(desired: String, existingNames: Collection<String>): String {
        val taken = existingNames.mapTo(HashSet()) { it.lowercase() }
        if (desired.lowercase() !in taken) return desired
        val stem = stripExtension(desired)
        val ext = DocumentPath.extensionOf(desired)
        val suffix = if (ext.isEmpty()) "" else ".$ext"
        var index = 1
        while (true) {
            val candidate = "$stem ($index)$suffix"
            if (candidate.lowercase() !in taken) return candidate
            index++
        }
    }
}
