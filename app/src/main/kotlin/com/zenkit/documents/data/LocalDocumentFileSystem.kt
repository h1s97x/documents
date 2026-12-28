package com.zenkit.documents.data

import com.zenkit.documents.domain.DocumentFileSystem
import com.zenkit.documents.domain.DocumentPath
import com.zenkit.documents.domain.FileNode
import java.io.File

/** 基于 java.io.File 的目录枚举，供 DocumentScanner 使用。无权限或目录不存在时返回空列表。 */
class LocalDocumentFileSystem : DocumentFileSystem {
    override fun list(dir: String): List<FileNode> {
        val file = File(dir)
        val children = file.listFiles() ?: return emptyList()
        return children.mapNotNull { child ->
            val name = child.name
            if (name.isEmpty()) return@mapNotNull null
            FileNode(
                path = DocumentPath.normalize(child.path),
                name = name,
                isDirectory = child.isDirectory,
                size = if (child.isDirectory) 0L else child.length(),
                modifiedAt = child.lastModified(),
            )
        }
    }
}
