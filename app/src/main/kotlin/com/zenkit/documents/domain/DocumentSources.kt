package com.zenkit.documents.domain

/** 文档来源：按所在目录归类，用于「管理」页来源列表与列表副标题「来自 下载 / 微信 / QQ / 蓝牙」。 */
data class DocumentSource(val key: String, val label: String)

object DocumentSourceClassifier {
    const val KEY_DOWNLOAD = "download"
    const val KEY_WECHAT = "wechat"
    const val KEY_QQ = "qq"
    const val KEY_BLUETOOTH = "bluetooth"
    const val KEY_DOCUMENTS = "documents"
    const val KEY_APP = "app"
    const val KEY_OTHER = "other"

    fun classify(
        path: String,
        root: String,
        appDir: String = DocumentNaming.appDir(root),
    ): DocumentSource {
        val normalized = DocumentPath.normalize(path)
        if (appDir.isNotEmpty() && DocumentNaming.isInside(normalized, appDir)) {
            return DocumentSource(KEY_APP, "我的文档")
        }
        val rootNorm = DocumentPath.normalize(root)
        val parent = DocumentPath.parentOf(normalized)
        val relative = relativePath(rootNorm, parent)
        val hay = "/${relative.lowercase()}/"
        return when {
            hay.contains("/weixin/") || hay.contains("/wechat/") || hay.contains("/micromsg/") ||
                hay.contains("/微信/") || hay.contains("micromsg") -> DocumentSource(KEY_WECHAT, "微信")

            hay.contains("/qqfile") || hay.contains("/qq_images/") || hay.contains("/tencent/qq") ||
                hay.contains("/tencent/mobileqq") || hay.contains("/qq/") || hay.contains("/qzone/") ||
                hay.contains("/qq浏览器/") -> DocumentSource(KEY_QQ, "QQ")

            hay.contains("/bluetooth/") || hay.contains("/蓝牙/") -> DocumentSource(KEY_BLUETOOTH, "蓝牙")

            hay.contains("/download/") || hay.contains("/downloads/") || hay.contains("/下载/") ||
                hay.contains("/browser/") -> DocumentSource(KEY_DOWNLOAD, "下载")

            hay.contains("/documents/") || hay.contains("/document/") || hay.contains("/doc/") ||
                hay.contains("/文档/") -> DocumentSource(KEY_DOCUMENTS, "文档")

            else -> {
                val folder = relative.substringAfterLast('/')
                DocumentSource(KEY_OTHER, folder.ifEmpty { "其他" })
            }
        }
    }

    private fun relativePath(root: String, dir: String): String {
        val prefix = if (root.endsWith("/")) root else "$root/"
        return when {
            dir.equals(root, ignoreCase = true) -> ""
            dir.startsWith(prefix, ignoreCase = true) -> dir.substring(prefix.length).trim('/')
            else -> dir.trim('/')
        }
    }
}

data class SourceGroup(
    val key: String,
    val label: String,
    val documents: List<DocumentEntry>,
)

/** 「管理」页的来源分组：下载 / 微信 / QQ / 蓝牙 / 文档 / 我的文档 固定在前，其余实际目录按名称排在后面。 */
object DocumentSourceGroups {
    private val fixedOrder = listOf(
        DocumentSourceClassifier.KEY_DOWNLOAD,
        DocumentSourceClassifier.KEY_WECHAT,
        DocumentSourceClassifier.KEY_QQ,
        DocumentSourceClassifier.KEY_BLUETOOTH,
        DocumentSourceClassifier.KEY_DOCUMENTS,
        DocumentSourceClassifier.KEY_APP,
    )

    fun group(
        documents: List<DocumentEntry>,
        root: String,
        appDir: String = DocumentNaming.appDir(root),
    ): List<SourceGroup> {
        if (documents.isEmpty()) return emptyList()
        val sorted = documents.sortedWith(
            compareByDescending<DocumentEntry> { it.modifiedAt }.thenBy { it.name.lowercase() },
        )
        val buckets = LinkedHashMap<String, MutableList<DocumentEntry>>()
        val labels = HashMap<String, String>()
        for (doc in sorted) {
            val source = DocumentSourceClassifier.classify(doc.path, root, appDir)
            val key = if (source.key == DocumentSourceClassifier.KEY_OTHER) {
                "${DocumentSourceClassifier.KEY_OTHER}:${source.label.lowercase()}"
            } else {
                source.key
            }
            labels.putIfAbsent(key, source.label)
            buckets.getOrPut(key) { ArrayList() } += doc
        }
        val fixedKeys = fixedOrder.filter { it in buckets }
        val otherKeys = buckets.keys
            .filter { it !in fixedOrder }
            .sortedWith(
                compareBy<String> { key ->
                    if (key.startsWith("${DocumentSourceClassifier.KEY_OTHER}:")) 1 else 0
                }.thenBy { labels.getValue(it).lowercase() },
            )
        return (fixedKeys + otherKeys).map { key ->
            SourceGroup(key = key, label = labels.getValue(key), documents = buckets.getValue(key))
        }
    }

    fun documentsOf(groups: List<SourceGroup>, key: String): List<DocumentEntry> =
        groups.firstOrNull { it.key == key }?.documents.orEmpty()
}
