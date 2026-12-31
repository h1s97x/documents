package com.zenkit.documents.domain

data class DocumentIndex(
    val documents: List<DocumentEntry>,
    val truncated: Boolean,
    val visitedCount: Int,
)

class DocumentScanner(private val fs: DocumentFileSystem) {

    /**
     * 深度优先遍历 [root]，收集所有文档类文件（跳过隐藏项与根目录下的 Android 目录）。
     * 最多访问 [maxVisited] 个文件 / 目录节点，超出时截断并标记 [DocumentIndex.truncated]。
     */
    suspend fun scan(
        root: String,
        maxVisited: Int = DEFAULT_MAX_VISITED,
        isCancelled: () -> Boolean = { false },
    ): DocumentIndex {
        val rootPath = DocumentPath.normalize(root)
        val appDir = DocumentNaming.appDir(rootPath)
        val stack = ArrayDeque<String>()
        stack.addLast(rootPath)
        val visitedDirs = HashSet<String>()
        val documents = ArrayList<DocumentEntry>()
        var visited = 0
        var truncated = false
        scan@ while (stack.isNotEmpty()) {
            if (isCancelled()) break
            val dir = stack.removeLast()
            if (!visitedDirs.add(dir.lowercase())) continue
            val children = try {
                fs.list(dir)
            } catch (_: Exception) {
                continue
            }
            for (child in children.sortedBy { it.name }) {
                if (DocumentPath.isHiddenName(child.name)) continue
                if (dir == rootPath && child.isDirectory && child.name.equals("Android", ignoreCase = true)) {
                    continue
                }
                if (visited >= maxVisited) {
                    truncated = true
                    break@scan
                }
                visited++
                val childPath = DocumentPath.normalize(child.path)
                if (child.isDirectory) {
                    stack.addLast(childPath)
                } else if (include(child.name, childPath, appDir)) {
                    documents += DocumentEntry(
                        path = childPath,
                        name = child.name,
                        size = child.size.coerceAtLeast(0L),
                        modifiedAt = child.modifiedAt,
                    )
                }
            }
        }
        return DocumentIndex(documents = documents, truncated = truncated, visitedCount = visited)
    }

    /** 图片只收录应用目录（我的文档）里的导出 / 导入产物，避免把相册、截图等整个相册都当作文档。 */
    private fun include(name: String, path: String, appDir: String): Boolean {
        if (DocumentClassifier.isImage(name)) return DocumentNaming.isInside(path, appDir)
        return DocumentClassifier.isDocument(name)
    }

    companion object {
        const val DEFAULT_MAX_VISITED = 30_000
    }
}
