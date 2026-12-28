package com.zenkit.documents.domain

object DocumentPath {
    const val ROOT_LABEL = "内部存储"

    fun normalize(path: String): String {
        val replaced = path.replace('\\', '/')
        val trimmed = replaced.trimEnd('/')
        return trimmed.ifEmpty { "/" }
    }

    fun nameOf(path: String): String {
        val normalized = normalize(path)
        val index = normalized.lastIndexOf('/')
        return if (index >= 0) normalized.substring(index + 1) else normalized
    }

    fun parentOf(path: String): String {
        val normalized = normalize(path)
        val index = normalized.lastIndexOf('/')
        return when {
            index < 0 -> ""
            index == 0 -> "/"
            else -> normalized.substring(0, index)
        }
    }

    fun isHiddenName(name: String): Boolean = name.startsWith(".")

    /** 扩展名小写、不含点；无扩展名或点开头（如 .nomedia）返回空串。 */
    fun extensionOf(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return ""
        return name.substring(dot + 1).lowercase()
    }

    /** 列表 / 信息页展示的位置：内部存储根目录显示「内部存储」，其下显示「内部存储 / Download」。 */
    fun locationLabel(root: String, path: String): String {
        val rootNorm = normalize(root)
        val parent = parentOf(path)
        if (parent.equals(rootNorm, ignoreCase = true)) return ROOT_LABEL
        val prefix = if (rootNorm.endsWith("/")) rootNorm else "$rootNorm/"
        if (parent.startsWith(prefix, ignoreCase = true)) {
            val relative = parent.substring(prefix.length)
            return if (relative.isEmpty()) ROOT_LABEL else "$ROOT_LABEL / $relative"
        }
        return parent
    }
}
