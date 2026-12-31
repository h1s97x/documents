package com.zenkit.documents.domain

/** 文档大类，决定列表徽标、筛选与可用的查看方式。 */
enum class DocumentKind { PDF, WORD, TEXT, MARKDOWN, OTHER, IMAGE }

/** 首页分类筛选，与 [DocumentKind] 一一对应，外加「全部」。 */
enum class CategoryFilter { ALL, PDF, WORD, TEXT, MARKDOWN, OTHER, IMAGE }

enum class ViewMode { LIST, GRID }

enum class SortOrder { MODIFIED_DESC, NAME_ASC, SIZE_DESC, TYPE_ASC }

/** 该排序方式的默认方向是否为降序（倒序开关在此基础上整体翻转）。 */
val SortOrder.defaultDescending: Boolean
    get() = when (this) {
        SortOrder.MODIFIED_DESC, SortOrder.SIZE_DESC -> true
        SortOrder.NAME_ASC, SortOrder.TYPE_ASC -> false
    }

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** 无法在应用内查看的原因。 */
enum class UnsupportedReason { LEGACY_DOC, UNSUPPORTED_FORMAT, READ_FAILED, TOO_LARGE }

data class DocumentEntry(
    val path: String,
    val name: String,
    val size: Long,
    val modifiedAt: Long,
) {
    val kind: DocumentKind get() = DocumentClassifier.kindOf(name) ?: DocumentKind.OTHER
    val parentDir: String get() = DocumentPath.parentOf(path)
    val extension: String get() = DocumentPath.extensionOf(name)
}

data class RecentEntry(val path: String, val openedAt: Long)

/** 阅读器行距档位：倍率作用于正文与 Markdown 段落行高。 */
enum class LineSpacing(val multiplier: Float) {
    COMPACT(1.45f),
    NORMAL(1.65f),
    RELAXED(1.9f),
}

/** 阅读与首页偏好，持久化在本地。 */
data class ReaderSettings(
    val fontSizeSp: Int = FontSizeSpec.DEFAULT,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val viewMode: ViewMode = ViewMode.LIST,
    val sortOrder: SortOrder = SortOrder.MODIFIED_DESC,
    val sortReversed: Boolean = false,
    val filter: CategoryFilter = CategoryFilter.ALL,
    val lineSpacing: LineSpacing = LineSpacing.NORMAL,
    val eyeCare: Boolean = false,
)

object FontSizeSpec {
    const val MIN = 12
    const val MAX = 28
    const val STEP = 2
    const val DEFAULT = 16

    fun clamp(value: Int): Int = value.coerceIn(MIN, MAX)

    fun increase(current: Int): Int = clamp(current + STEP)

    fun decrease(current: Int): Int = clamp(current - STEP)
}
