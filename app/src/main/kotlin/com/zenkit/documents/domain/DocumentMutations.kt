package com.zenkit.documents.domain

/** 重命名输入的校验结果：通过时给出保留原扩展名、清洗后的新文件名。 */
sealed interface RenameCheck {
    data class Ok(val name: String) : RenameCheck

    data class Invalid(val message: String) : RenameCheck
}

/** 文件重命名与移动到应用目录的纯规则：只允许操作「我的文档」内的文件或把外部文档移入「我的文档」。 */
object DocumentMutations {
    const val EXTERNAL_RENAME_HINT = "为避免分区存储下改名失败，应用内只支持重命名「我的文档」中的文件"
    const val ALREADY_IN_APP_DIR = "文件已在「我的文档」中"

    /** 校验并整理新文件名：去非法字符；未写扩展名时沿用原扩展名；与原名相同视为未修改。 */
    fun renamedName(oldName: String, input: String): RenameCheck {
        val raw = input.trim()
        if (raw.isEmpty()) return RenameCheck.Invalid("文件名不能为空")
        if (raw == "." || raw == "..") return RenameCheck.Invalid("文件名无效")
        var cleaned = DocumentNaming.sanitizeFileName(raw)
        val oldExt = DocumentPath.extensionOf(oldName)
        if (DocumentPath.extensionOf(cleaned).isEmpty() && oldExt.isNotEmpty()) {
            cleaned = "$cleaned.$oldExt"
        }
        if (cleaned == oldName) return RenameCheck.Invalid("文件名未变化")
        return RenameCheck.Ok(cleaned)
    }

    /** 仅「我的文档」目录内的普通文件可在应用内重命名（外部目录受分区存储限制，只做外跳）。 */
    fun canRename(path: String, root: String): Boolean {
        val name = DocumentPath.nameOf(path)
        if (name.isEmpty() || DocumentPath.isHiddenName(name)) return false
        return DocumentNaming.isInside(path, DocumentNaming.appDir(root))
    }

    /** 外部目录（非隐藏）的文件可移动到「我的文档」；已在应用目录内则无需移动。 */
    fun canMoveToAppDir(path: String, root: String): Boolean {
        val name = DocumentPath.nameOf(path)
        if (name.isEmpty() || DocumentPath.isHiddenName(name)) return false
        return !DocumentNaming.isInside(path, DocumentNaming.appDir(root))
    }
}
