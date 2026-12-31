package com.zenkit.documents.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.zenkit.documents.data.AppContainer
import com.zenkit.documents.domain.CategoryFilter
import com.zenkit.documents.domain.DateGroup
import com.zenkit.documents.domain.DocumentDateGroups
import com.zenkit.documents.domain.DocumentEntry
import com.zenkit.documents.domain.DocumentFiles
import com.zenkit.documents.domain.DocumentIndex
import com.zenkit.documents.domain.DocumentKind
import com.zenkit.documents.domain.DocumentMutations
import com.zenkit.documents.domain.DocumentNaming
import com.zenkit.documents.domain.DocumentPath
import com.zenkit.documents.domain.DocumentRepository
import com.zenkit.documents.domain.DocumentSearch
import com.zenkit.documents.domain.DocumentSorter
import com.zenkit.documents.domain.DocumentSourceGroups
import com.zenkit.documents.domain.FavoriteEntry
import com.zenkit.documents.domain.FavoriteList
import com.zenkit.documents.domain.FavoriteStore
import com.zenkit.documents.domain.FileOpResult
import com.zenkit.documents.domain.FontSizeSpec
import com.zenkit.documents.domain.FullTextEntry
import com.zenkit.documents.domain.FullTextIndex
import com.zenkit.documents.domain.FullTextIndexStore
import com.zenkit.documents.domain.InMemoryFavoriteStore
import com.zenkit.documents.domain.InMemoryFullTextIndexStore
import com.zenkit.documents.domain.InMemoryRecycleStore
import com.zenkit.documents.domain.InMemorySearchHistoryStore
import com.zenkit.documents.domain.LineSpacing
import com.zenkit.documents.domain.MarkdownParser
import com.zenkit.documents.domain.MdBlock
import com.zenkit.documents.domain.NoThumbnailLoader
import com.zenkit.documents.domain.OfficeTextExtractor
import com.zenkit.documents.domain.PdfBatchResult
import com.zenkit.documents.domain.PdfImageFormat
import com.zenkit.documents.domain.PdfOutlineItem
import com.zenkit.documents.domain.PdfPageCountResult
import com.zenkit.documents.domain.PdfPageRange
import com.zenkit.documents.domain.PdfRangeResult
import com.zenkit.documents.domain.PdfSearch
import com.zenkit.documents.domain.PdfSearchHit
import com.zenkit.documents.domain.PdfStageResult
import com.zenkit.documents.domain.PdfToolPlans
import com.zenkit.documents.domain.PdfToolSource
import com.zenkit.documents.domain.PlainTextResult
import com.zenkit.documents.domain.ReaderSettings
import com.zenkit.documents.domain.ReadingPosition
import com.zenkit.documents.domain.ReadingPositionList
import com.zenkit.documents.domain.ReadingPositionStore
import com.zenkit.documents.domain.RecentEntry
import com.zenkit.documents.domain.RecentList
import com.zenkit.documents.domain.RecentStore
import com.zenkit.documents.domain.RecycleBin
import com.zenkit.documents.domain.RecycleEntry
import com.zenkit.documents.domain.RecycleList
import com.zenkit.documents.domain.RecycleStore
import com.zenkit.documents.domain.RenameCheck
import com.zenkit.documents.domain.SearchHistory
import com.zenkit.documents.domain.SearchHistoryStore
import com.zenkit.documents.domain.SettingsStore
import com.zenkit.documents.domain.SortOrder
import com.zenkit.documents.domain.SourceGroup
import com.zenkit.documents.domain.StagedPdf
import com.zenkit.documents.domain.TextEncoding
import com.zenkit.documents.domain.TextLoadResult
import com.zenkit.documents.domain.ThemeMode
import com.zenkit.documents.domain.ThumbnailLoader
import com.zenkit.documents.domain.TypeCategory
import com.zenkit.documents.domain.UnsupportedDocumentFiles
import com.zenkit.documents.domain.UnsupportedReason
import com.zenkit.documents.domain.UnsupportedRecycleBin
import com.zenkit.documents.domain.ViewMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** 应用内页面路由：首页（三 Tab 外壳）、搜索、关于、来源、回收站、文本编辑、阅读器。 */
sealed interface Route {
    data object Home : Route
    data object Search : Route
    data object About : Route
    data class Source(val sourceKey: String) : Route
    data object RecycleBin : Route
    data object Editor : Route
    data class Reader(val path: String) : Route
    data class PdfReader(val path: String) : Route

    /** PDF 工具页：合并 / 拆分 / 导出图片。 */
    data object PdfTools : Route
}

/** PDF 工具的三种模式。 */
enum class PdfToolMode(val label: String) {
    MERGE("合并"),
    SPLIT("拆分"),
    EXPORT_IMAGES("转图片"),
}

/** PDF 工具页状态：输入源、当前操作目标与输出目录。 */
data class PdfToolsState(
    val mode: PdfToolMode = PdfToolMode.MERGE,
    val sources: List<PdfToolSource> = emptyList(),
    /** 拆分 / 导出图片作用于哪个源文件（路径）；未指定时取第一个源文件。 */
    val targetPath: String? = null,
    /** 用户选定的 SAF 输出目录树 URI；null 表示输出到「我的文档」。 */
    val destinationTreeUri: String? = null,
    val busy: Boolean = false,
) {
    val target: PdfToolSource?
        get() = sources.firstOrNull { it.path == targetPath } ?: sources.firstOrNull()

    val totalPages: Int
        get() = sources.sumOf { it.pageCount }

    val destinationLabel: String
        get() = if (destinationTreeUri.isNullOrBlank()) "我的文档" else "所选目录"
}

/** 首页底部胶囊 Tab 的三段。 */
enum class HomeTab(val label: String) {
    RECENT("最近"),
    TOOLS("工具"),
    MANAGE("管理"),
}

/** 应用内文本编辑器状态：[path] 为 null 表示新建；否则覆盖保存已有文本文件。[dirty] 表示有未保存修改。 */
data class EditorState(
    val path: String? = null,
    val title: String = DocumentNaming.UNTITLED_TEXT,
    val content: String = "",
    val saving: Boolean = false,
    val loading: Boolean = false,
    val initialTitle: String = title,
    val initialContent: String = "",
) {
    val dirty: Boolean
        get() = !loading && !saving && (title != initialTitle || content != initialContent)
}

/** 最近打开的一条文档：已与扫描索引或磁盘状态对齐后的展示数据。 */
data class RecentDocument(
    val entry: DocumentEntry,
    val openedAt: Long,
)

/** 文本 / Markdown / Word 阅读器加载出的内容。 */
sealed interface ReaderContent {
    /** 纯文本与 DOCX 提取出的纯文本；[encodingName] 为识别出的编码，DOCX 为 null。 */
    data class Text(
        val text: String,
        val encodingName: String?,
        val truncated: Boolean,
    ) : ReaderContent

    data class Markdown(
        val blocks: List<MdBlock>,
        val encodingName: String?,
        val truncated: Boolean,
    ) : ReaderContent

    data class Unsupported(val reason: UnsupportedReason) : ReaderContent

    /** 图片（PDF 导出图片与导入到「我的文档」的图片）；由阅读页按路径解码展示。 */
    data class Image(val path: String) : ReaderContent
}

/** 文本 / Markdown / Word 阅读器的加载状态。 */
data class ReaderState(
    val path: String,
    val title: String,
    val kind: DocumentKind,
    val loading: Boolean = true,
    val content: ReaderContent? = null,
    /** 用户手动指定的文本编码；null 表示自动识别。仅对纯文本 / Markdown 生效。 */
    val encodingOverride: TextEncoding? = null,
)

/** PDF 页内搜索状态：页面文本提取与命中片段均由 ViewModel 异步完成。 */
data class PdfSearchState(
    val path: String,
    val query: String = "",
    /** 正在防抖等待或提取页面文本 */
    val searching: Boolean = false,
    /** 已针对当前 query 完成一次搜索（用于区分「还没搜」和「没找到」） */
    val performed: Boolean = false,
    val hits: List<PdfSearchHit> = emptyList(),
    /** 整个 PDF 没有任何可提取的文字（扫描件或加密文档） */
    val noTextLayer: Boolean = false,
)

/** 搜索页的正文命中：文档条目与正文摘要片段。 */
data class BodyHit(val entry: DocumentEntry, val snippet: String)

/** 单页应用的完整界面状态，由 [DocumentsViewModel] 的单个 StateFlow 暴露。 */
data class DocumentsUiState(
    val hasAccess: Boolean = false,
    val storageRoot: String = "",
    val scanning: Boolean = false,
    val indexReady: Boolean = false,
    val truncated: Boolean = false,
    val documents: List<DocumentEntry> = emptyList(),
    /** 经关键词搜索、分类筛选与排序后的当前可见列表。 */
    val visible: List<DocumentEntry> = emptyList(),
    val counts: Map<CategoryFilter, Int> = emptyMap(),
    val query: String = "",
    /** 搜索页的最近搜索词（最近使用在前，最多 [SearchHistory.LIMIT] 条）。 */
    val recentSearches: List<String> = emptyList(),
    val filter: CategoryFilter = CategoryFilter.ALL,
    val sortOrder: SortOrder = SortOrder.MODIFIED_DESC,
    /** 是否在当前排序方式的默认方向基础上整体倒序。 */
    val sortReversed: Boolean = false,
    val viewMode: ViewMode = ViewMode.LIST,
    val fontSizeSp: Int = FontSizeSpec.DEFAULT,
    val lineSpacing: LineSpacing = LineSpacing.NORMAL,
    val eyeCare: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val recents: List<RecentEntry> = emptyList(),
    val recentDocs: List<RecentDocument> = emptyList(),
    /** 收藏的文档（按收藏时间倒序）。 */
    val favorites: List<FavoriteEntry> = emptyList(),
    /** 收藏对应到当前索引 / 磁盘上的文档条目（最近收藏在前）。 */
    val favoriteDocs: List<RecentDocument> = emptyList(),
    val route: Route = Route.Home,
    val reader: ReaderState? = null,
    /** 打开阅读器时读取到的上次阅读位置，用于恢复 PDF 页码或文本滚动偏移。 */
    val resumePosition: ReadingPosition? = null,
    val pdfSearch: PdfSearchState? = null,
    /** 当前打开 PDF 的目录大纲（先序，可能为空）；打开 PDF 后异步加载。 */
    val pdfOutline: List<PdfOutlineItem> = emptyList(),
    /** 当前打开 PDF 的每页文字（供文本选择面板复制 / 分享）；尚未提取时为 null。 */
    val pdfPages: List<String>? = null,
    /** PDF 工具页状态；不在工具页时为 null。 */
    val pdfTools: PdfToolsState? = null,
    val settingsOpen: Boolean = false,
    val infoEntry: DocumentEntry? = null,
    val message: String? = null,
    // ---------- 新版三 Tab 首页 / 搜索 / 管理 / 工具 / 回收站 / 编辑器状态 ----------
    val tab: HomeTab = HomeTab.RECENT,
    /** 「最近」页类型 chip 当前选中项。 */
    val category: TypeCategory = TypeCategory.ALL,
    /** 已折叠的日期分组 key（[DateGroup.key]）。 */
    val collapsedDateKeys: Set<String> = emptySet(),
    /** 当前类型 chip 过滤后的文档（按修改时间倒序）。 */
    val categoryDocs: List<DocumentEntry> = emptyList(),
    /** 「最近」页按日期分组后的展示数据。 */
    val dateGroups: List<DateGroup> = emptyList(),
    /** 实际可用的类型 chip（全部 + 当前索引里真实存在的类型）。 */
    val availableCategories: List<TypeCategory> = listOf(TypeCategory.ALL),
    /** 搜索页结果：当前类型 chip + 关键词过滤后按修改时间倒序。 */
    val searchResults: List<DocumentEntry> = emptyList(),
    /** 搜索页正文命中：文件名未命中、但文档正文包含全部关键词的条目与摘要片段。 */
    val bodyHits: List<BodyHit> = emptyList(),
    /** 「管理」页按来源目录归组。 */
    val sourceGroups: List<SourceGroup> = emptyList(),
    /** 「我创建的文档」卡片展示的最近 3 个文档（位于应用文档目录内）。 */
    val createdDocs: List<DocumentEntry> = emptyList(),
    /** 文档路径到本地缩略图文件路径的映射；目前只为 PDF 生成首页缩略图。 */
    val thumbs: Map<String, String> = emptyMap(),
    val recycle: List<RecycleEntry> = emptyList(),
    val editor: EditorState? = null,
    /** 编辑器有未保存修改时按返回，弹出「放弃修改」确认。 */
    val discardConfirm: Boolean = false,
    /** 是否处于多选批量操作模式（批量删除 / 分享）。 */
    val selectionMode: Boolean = false,
    /** 多选模式下已选中的文档路径。 */
    val selectedPaths: Set<String> = emptySet(),
)

/**
 * 文档主 ViewModel：持有权限、扫描索引、首页筛选 / 搜索 / 排序 / 视图偏好、最近记录、
 * 阅读设置与当前路由。依赖通过构造注入，便于 JVM 单测同步驱动。
 */
class DocumentsViewModel(
    private val repository: DocumentRepository,
    private val recentStore: RecentStore,
    private val settingsStore: SettingsStore,
    private val positionStore: ReadingPositionStore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    scope: CoroutineScope? = null,
    private val now: () -> Long = { System.currentTimeMillis() },
    private val searchDebounceMs: Long = 300L,
    private val recycleBin: RecycleBin = UnsupportedRecycleBin,
    private val recycleStore: RecycleStore = InMemoryRecycleStore(),
    private val documentFiles: DocumentFiles = UnsupportedDocumentFiles,
    private val thumbnailLoader: ThumbnailLoader = NoThumbnailLoader,
    private val fullTextStore: FullTextIndexStore = InMemoryFullTextIndexStore(),
    private val favoriteStore: FavoriteStore = InMemoryFavoriteStore(),
    private val searchHistoryStore: SearchHistoryStore = InMemorySearchHistoryStore(),
) : ViewModel() {

    private val workScope: CoroutineScope = scope ?: viewModelScope

    private val _state = MutableStateFlow(DocumentsUiState(storageRoot = repository.storageRoot()))
    val state: StateFlow<DocumentsUiState> = _state.asStateFlow()

    private var scanJob: Job? = null
    private var readerJob: Job? = null
    private var searchJob: Job? = null
    private var outlineJob: Job? = null
    private var fullTextJob: Job? = null
    private var indexValid = false

    /** 全文索引（内存副本），随扫描结果增量更新并落盘。 */
    private var fullTextEntries: List<FullTextEntry> = emptyList()

    /** 最近一次提取的 PDF 页面文本缓存（仅保留一个文档，避免重复解析）。 */
    private var cachedPdfPages: Pair<String, List<String>>? = null

    /** 全文索引提取时的最近一次正文缓存（path 到原始文本），删除 / 重命名文件后清空。 */
    private var searchTextCache: Pair<String, String>? = null

    /** 正在移入回收站的文档路径，重复点击时直接忽略，避免同一文件被并发移动两次。 */
    private val deleteInFlight: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** 正在重命名 / 移动的文档路径，重复提交时忽略。 */
    private val renameInFlight: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** 已请求过缩略图的文档：path -> 「路径|大小|修改时间」签名，同一签名不重复请求（含失败）。 */
    private val thumbRequests: MutableMap<String, String> = ConcurrentHashMap()

    /** 正在恢复 / 彻底删除的回收记录 id，重复点击或与清空并发时直接忽略。 */
    private val recycleInFlight: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** 是否正在清空回收站；清空期间忽略单条恢复 / 彻底删除请求。 */
    private val clearingRecycle = AtomicBoolean(false)

    /** 各文档的阅读位置（最近使用在前），落盘由 [positionStore] 负责。 */
    private var positions: List<ReadingPosition> = emptyList()

    /** 尚未拿到存储权限时暂存的外部传入 PDF URI，授权后自动补处理。 */
    private var pendingIncomingUris: List<String> = emptyList()

    init {
        val settings = settingsStore.load()
        _state.update { s ->
            s.copy(
                fontSizeSp = settings.fontSizeSp,
                lineSpacing = settings.lineSpacing,
                eyeCare = settings.eyeCare,
                themeMode = settings.themeMode,
                viewMode = settings.viewMode,
                sortOrder = settings.sortOrder,
                sortReversed = settings.sortReversed,
                filter = settings.filter,
            )
        }
        positions = positionStore.load()
        fullTextEntries = try {
            fullTextStore.load()
        } catch (_: Exception) {
            emptyList()
        }
        val storedRecents = recentStore.load()
        val storedRecycle = recycleStore.load()
        val storedFavorites = try {
            favoriteStore.load()
        } catch (_: Exception) {
            emptyList()
        }
        val storedSearches = try {
            searchHistoryStore.load()
        } catch (_: Exception) {
            emptyList()
        }
        _state.update {
            it.copy(
                recents = storedRecents,
                recycle = storedRecycle,
                favorites = storedFavorites,
                recentSearches = storedSearches.take(SearchHistory.LIMIT),
            )
        }
        refreshRecentDocs()
    }

    // ---------- 权限与扫描索引 ----------

    /** Activity onResume 时调用：重新核对权限，已授权且索引有效时不重复扫描。 */
    fun onResume() {
        refreshAccess()
    }

    fun refreshAccess() {
        val granted = repository.hasAccess()
        val wasGranted = _state.value.hasAccess
        _state.update { it.copy(hasAccess = granted) }
        if (!granted) {
            scanJob?.cancel()
            _state.update { it.copy(scanning = false) }
            return
        }
        if (!wasGranted) indexValid = false
        ensureIndex()
        flushPendingIncoming()
    }

    /** 用户主动刷新：强制重新扫描本机文档。 */
    fun refresh() {
        if (!repository.hasAccess()) {
            refreshAccess()
            return
        }
        ensureIndex(force = true)
    }

    private fun ensureIndex(force: Boolean = false) {
        if (!repository.hasAccess()) return
        if (!force && indexValid) return
        scanJob?.cancel()
        _state.update { it.copy(scanning = true) }
        scanJob = workScope.launch {
            var failed = false
            val index = try {
                withContext(io) { repository.scan(isCancelled = { !isActive }) }
            } catch (_: Exception) {
                failed = true
                DocumentIndex(documents = emptyList(), truncated = false, visitedCount = 0)
            }
            if (!isActive) return@launch
            if (failed) {
                _state.update { it.copy(scanning = false, message = MSG_SCAN_FAILED) }
                return@launch
            }
            indexValid = true
            _state.update { s ->
                derive(
                    s.copy(
                        scanning = false,
                        indexReady = true,
                        truncated = index.truncated,
                        documents = index.documents,
                    ),
                )
            }
            refreshRecentDocs()
            startFullTextIndexing(index.documents)
        }
    }

    /**
     * 后台增量重建全文索引：只处理 ≤ 1 MB 的已支持格式、最多 500 篇（按修改时间最新的优先），
     * 大小与修改时间未变的文档复用旧条目，完成后写回缓存并在有关键词时刷新正文命中。
     */
    private fun startFullTextIndexing(docs: List<DocumentEntry>) {
        fullTextJob?.cancel()
        val eligible = docs
            .filter { FullTextIndex.eligible(it) }
            .sortedWith(compareByDescending<DocumentEntry> { it.modifiedAt }.thenBy { it.path })
            .take(FullTextIndex.MAX_DOCUMENTS)
        val existing = fullTextEntries.associateBy { it.path }
        fullTextJob = workScope.launch {
            val kept = ArrayList<FullTextEntry>(eligible.size)
            for (entry in eligible) {
                if (!isActive) return@launch
                val old = existing[entry.path]
                if (FullTextIndex.isFresh(entry, old)) {
                    kept += old!!
                    continue
                }
                val text = withContext(io) {
                    try {
                        repository.readSearchableText(entry.path)
                    } catch (_: Exception) {
                        ""
                    }
                }
                if (!isActive) return@launch
                val clipped = FullTextIndex.clip(text)
                if (clipped.isNotEmpty()) {
                    kept += FullTextEntry(entry.path, entry.size, entry.modifiedAt, clipped)
                }
            }
            val next = kept.toList()
            if (next != fullTextEntries) {
                fullTextEntries = next
                withContext(io) {
                    try {
                        fullTextStore.save(next)
                    } catch (_: Exception) {
                        // 缓存写失败不影响本次搜索结果
                    }
                }
            }
            if (!isActive) return@launch
            _state.update { s -> if (s.query.isBlank()) s else derive(s) }
        }
    }

    // ---------- 首页筛选、搜索、排序、视图 ----------

    fun onQueryChange(query: String) {
        _state.update { derive(it.copy(query = query)) }
    }

    fun clearQuery() = onQueryChange("")

    /** 记录一次搜索：去重后置顶持久化；默认记录当前搜索框里的关键词。 */
    fun recordSearch(rawQuery: String = _state.value.query) {
        val next = SearchHistory.add(_state.value.recentSearches, rawQuery)
        if (next == _state.value.recentSearches) return
        runCatching { searchHistoryStore.save(next) }
        _state.update { it.copy(recentSearches = next) }
    }

    /** 点选历史词：写入搜索框并立即触发搜索，同时置顶该词。 */
    fun applyRecentSearch(query: String) {
        val next = SearchHistory.add(_state.value.recentSearches, query)
        if (next != _state.value.recentSearches) runCatching { searchHistoryStore.save(next) }
        _state.update { derive(it.copy(query = query, recentSearches = next)) }
    }

    fun removeRecentSearch(query: String) {
        val next = SearchHistory.remove(_state.value.recentSearches, query)
        if (next == _state.value.recentSearches) return
        runCatching { searchHistoryStore.save(next) }
        _state.update { it.copy(recentSearches = next) }
    }

    fun clearSearchHistory() {
        if (_state.value.recentSearches.isEmpty()) return
        runCatching { searchHistoryStore.save(emptyList()) }
        _state.update { it.copy(recentSearches = emptyList()) }
    }

    /** 从搜索结果直接打开文档：先把当前关键词记入最近搜索，再走正常打开流程。 */
    fun openSearchResult(entry: DocumentEntry) {
        recordSearch()
        openDocument(entry)
    }

    fun setFilter(filter: CategoryFilter) {
        if (_state.value.filter == filter) return
        updateSettings { derive(it.copy(filter = filter)) }
    }

    fun setSortOrder(order: SortOrder) {
        if (_state.value.sortOrder == order) return
        updateSettings { derive(it.copy(sortOrder = order)) }
    }

    /** 切换排序方向：在当前排序方式默认方向的基础上整体倒序 / 恢复正序。 */
    fun toggleSortDirection() {
        updateSettings { derive(it.copy(sortReversed = !it.sortReversed)) }
    }

    fun setViewMode(mode: ViewMode) {
        if (_state.value.viewMode == mode) return
        updateSettings { it.copy(viewMode = mode) }
    }

    fun toggleViewMode() {
        val next = if (_state.value.viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
        setViewMode(next)
    }

    // ---------- 阅读设置 ----------

    fun openSettings() {
        _state.update { it.copy(settingsOpen = true) }
    }

    fun closeSettings() {
        _state.update { it.copy(settingsOpen = false) }
    }

    fun setThemeMode(mode: ThemeMode) {
        if (_state.value.themeMode == mode) return
        updateSettings { it.copy(themeMode = mode) }
    }

    fun increaseFontSize() {
        val next = FontSizeSpec.increase(_state.value.fontSizeSp)
        if (next == _state.value.fontSizeSp) return
        updateSettings { it.copy(fontSizeSp = next) }
    }

    fun decreaseFontSize() {
        val next = FontSizeSpec.decrease(_state.value.fontSizeSp)
        if (next == _state.value.fontSizeSp) return
        updateSettings { it.copy(fontSizeSp = next) }
    }

    fun setLineSpacing(spacing: LineSpacing) {
        if (_state.value.lineSpacing == spacing) return
        updateSettings { it.copy(lineSpacing = spacing) }
    }

    fun setEyeCare(enabled: Boolean) {
        if (_state.value.eyeCare == enabled) return
        updateSettings { it.copy(eyeCare = enabled) }
    }

    /** 收藏 / 取消收藏文档，收藏后置顶；结果通过 message 轻提示。 */
    fun toggleFavorite(entry: DocumentEntry) {
        val current = _state.value.favorites
        val next = FavoriteList.toggle(current, entry.path, now())
        runCatching { favoriteStore.save(next) }
        val added = next.any { it.path == entry.path }
        _state.update { s ->
            s.copy(
                favorites = next,
                message = if (added) "已收藏：${entry.name}" else "已取消收藏：${entry.name}",
            )
        }
        refreshRecentDocs()
    }

    // ---------- 打开文档、最近记录与路由 ----------

    fun openDocument(entry: DocumentEntry) {
        if (!repository.exists(entry.path)) {
            removeRecent(entry.path)
            _state.update { it.copy(message = "文件已不存在：${entry.name}") }
            return
        }
        val updated = RecentList.record(_state.value.recents, entry.path, now())
        recentStore.save(updated)
        val resume = ReadingPositionList.find(positions, entry.path)
        if (entry.kind == DocumentKind.PDF) {
            readerJob?.cancel()
            searchJob?.cancel()
            outlineJob?.cancel()
            _state.update {
                it.copy(
                    recents = updated,
                    route = Route.PdfReader(entry.path),
                    reader = null,
                    resumePosition = resume,
                    pdfSearch = PdfSearchState(path = entry.path),
                    pdfOutline = emptyList(),
                    pdfPages = null,
                )
            }
            loadOutline(entry.path)
        } else {
            searchJob?.cancel()
            outlineJob?.cancel()
            _state.update {
                it.copy(
                    recents = updated,
                    route = Route.Reader(entry.path),
                    resumePosition = resume,
                    pdfSearch = null,
                    pdfOutline = emptyList(),
                    pdfPages = null,
                )
            }
            loadReader(entry)
        }
        refreshRecentDocs()
    }

    fun openRecent(recent: RecentDocument) {
        val resolved = _state.value.documents.firstOrNull { it.path == recent.entry.path } ?: recent.entry
        openDocument(resolved)
    }

    fun back() {
        val route = _state.value.route
        if (route == Route.Home) {
            if (_state.value.selectionMode) exitSelection()
            return
        }
        if (route == Route.Editor && _state.value.editor?.dirty == true) {
            _state.update { it.copy(discardConfirm = true) }
            return
        }
        readerJob?.cancel()
        searchJob?.cancel()
        outlineJob?.cancel()
        when (route) {
            Route.Search -> _state.update { derive(it.copy(route = Route.Home, query = "")) }
            Route.Editor -> _state.update { it.copy(route = Route.Home, editor = null, discardConfirm = false) }
            Route.PdfTools -> _state.update { it.copy(route = Route.Home, pdfTools = null) }
            else -> _state.update {
                it.copy(
                    route = Route.Home,
                    reader = null,
                    resumePosition = null,
                    pdfSearch = null,
                    pdfOutline = emptyList(),
                    pdfPages = null,
                )
            }
        }
    }

    /**
     * 后台解析当前 PDF 的大纲与每页文字；仅当仍停留在同一 PDF 阅读器时写回状态。
     * 解析失败视为没有目录 / 没有文字层，页面文字与页内搜索共用缓存。
     */
    private fun loadOutline(path: String) {
        outlineJob?.cancel()
        outlineJob = workScope.launch {
            val (outline, pages) = withContext(io) {
                val parsedOutline = try {
                    repository.readPdfOutline(path)
                } catch (_: Exception) {
                    emptyList()
                }
                val cached = cachedPdfPages
                val parsedPages = if (cached != null && cached.first == path) {
                    cached.second
                } else {
                    val loaded = try {
                        repository.readPdfTextPages(path)
                    } catch (_: Exception) {
                        emptyList()
                    }
                    cachedPdfPages = path to loaded
                    loaded
                }
                parsedOutline to parsedPages
            }
            _state.update { s ->
                if ((s.route as? Route.PdfReader)?.path == path) {
                    s.copy(pdfOutline = outline, pdfPages = pages)
                } else {
                    s
                }
            }
        }
    }

    /**
     * 确保某篇文档的首页缩略图已准备：只处理 PDF，按「路径|大小|修改时间」去重，
     * 同一签名无论成功还是失败都只请求一次；文件变化后自动重新生成。
     */
    fun ensureThumbnail(entry: DocumentEntry) {
        if (entry.kind != DocumentKind.PDF) return
        val signature = "${entry.path}|${entry.size}|${entry.modifiedAt}"
        val previous = thumbRequests[entry.path]
        if (previous == signature) return
        thumbRequests[entry.path] = signature
        if (previous != null) {
            _state.update { it.copy(thumbs = it.thumbs - entry.path) }
        }
        workScope.launch {
            val thumbPath = withContext(io) {
                try {
                    thumbnailLoader.prepare(entry)
                } catch (_: Exception) {
                    null
                }
            }
            if (thumbPath != null) {
                _state.update { it.copy(thumbs = it.thumbs + (entry.path to thumbPath)) }
            }
        }
    }

    /** 确认放弃编辑器里未保存的修改并返回首页。 */
    fun confirmDiscardEditor() {
        _state.update { it.copy(discardConfirm = false, route = Route.Home, editor = null) }
    }

    fun cancelDiscardEditor() {
        _state.update { it.copy(discardConfirm = false) }
    }

    // ---------- 手动切换文本编码 ----------

    /**
     * 以指定编码重新解码当前纯文本 / Markdown 文档；[encoding] 为 null 时恢复自动识别。
     * DOCX 等非文本编码文档忽略该操作。
     */
    fun setEncodingOverride(encoding: TextEncoding?) {
        val reader = _state.value.reader ?: return
        if (reader.kind != DocumentKind.TEXT && reader.kind != DocumentKind.MARKDOWN) return
        if (reader.encodingOverride == encoding) return
        val entry = _state.value.documents.firstOrNull { it.path == reader.path } ?: fileEntry(reader.path)
        loadReader(entry, encodingOverride = encoding)
    }

    // ---------- 阅读位置记忆 ----------

    /** PDF 翻页停稳后记录当前页码（从 0 开始），下次打开直接从该页继续。 */
    fun onPdfPageChanged(path: String, page: Int) {
        if (path.isEmpty()) return
        savePosition(ReadingPosition(path = path, page = page, scroll = 0))
    }

    /** 文本类阅读器滚动停稳后记录滚动偏移，下次打开恢复到该位置。 */
    fun onTextScroll(path: String, scroll: Int) {
        if (path.isEmpty()) return
        savePosition(ReadingPosition(path = path, page = 0, scroll = scroll))
    }

    private fun savePosition(position: ReadingPosition) {
        val updated = ReadingPositionList.record(positions, position)
        if (updated != positions) {
            positions = updated
            positionStore.save(updated)
        }
        // 同步当前路由的恢复位置，配置变更（如旋转）重建界面时仍从最新位置继续
        val currentPath = (_state.value.route as? Route.PdfReader)?.path
            ?: (_state.value.route as? Route.Reader)?.path
        if (currentPath == position.path) {
            val latest = ReadingPositionList.find(updated, position.path)
            if (latest != _state.value.resumePosition) {
                _state.update { it.copy(resumePosition = latest) }
            }
        }
    }

    // ---------- PDF 页面搜索 ----------

    /**
     * 输入即搜索：防抖后在后台提取页面文本（按文档缓存），再匹配关键词。
     * 清空关键词时取消进行中的搜索并清除结果。
     */
    fun onPdfQueryChange(query: String) {
        val current = _state.value.pdfSearch ?: return
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _state.update { s ->
                val pdf = s.pdfSearch
                if (pdf == null) s else s.copy(
                    pdfSearch = pdf.copy(
                        query = query,
                        searching = false,
                        performed = false,
                        hits = emptyList(),
                        noTextLayer = false,
                    ),
                )
            }
            return
        }
        val path = current.path
        _state.update { s ->
            val pdf = s.pdfSearch
            if (pdf == null) s else s.copy(
                pdfSearch = pdf.copy(
                    query = query,
                    searching = true,
                    performed = false,
                    hits = emptyList(),
                    noTextLayer = false,
                ),
            )
        }
        searchJob = workScope.launch {
            delay(searchDebounceMs)
            val pages = withContext(io) {
                val cached = cachedPdfPages
                if (cached != null && cached.first == path) {
                    cached.second
                } else {
                    val loaded = runCatching { repository.readPdfTextPages(path) }.getOrElse { emptyList() }
                    cachedPdfPages = path to loaded
                    loaded
                }
            }
            if (!isActive) return@launch
            val hits = PdfSearch.search(pages, trimmed)
            val noTextLayer = pages.all { it.isBlank() }
            _state.update { s ->
                val pdf = s.pdfSearch
                if (pdf != null && pdf.path == path && pdf.query == query) {
                    s.copy(
                        pdfSearch = pdf.copy(
                            searching = false,
                            performed = true,
                            hits = hits,
                            noTextLayer = noTextLayer,
                        ),
                    )
                } else {
                    s
                }
            }
        }
    }

    fun showInfo(entry: DocumentEntry) {
        _state.update { it.copy(infoEntry = entry) }
    }

    /** 阅读器顶栏的文件信息入口：优先取扫描索引里的完整条目，索引外则按路径读取真实文件属性兜底。 */
    fun showInfoForPath(path: String) {
        val entry = _state.value.documents.firstOrNull { it.path == path } ?: fileEntry(path)
        _state.update { it.copy(infoEntry = entry) }
    }

    /** 索引外条目按磁盘文件属性兜底；文件不存在时大小与修改时间为 0。 */
    private fun fileEntry(path: String): DocumentEntry {
        val file = File(path)
        val size = if (file.isFile) file.length() else 0L
        val modified = if (file.isFile) file.lastModified() else 0L
        return DocumentEntry(path, DocumentPath.nameOf(path), size, modified)
    }

    fun dismissInfo() {
        _state.update { it.copy(infoEntry = null) }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    // ---------- 新版首页：Tab、类型 chip、日期分组 ----------

    fun selectTab(tab: HomeTab) {
        if (_state.value.tab == tab) return
        _state.update { it.copy(tab = tab) }
    }

    fun setCategory(category: TypeCategory) {
        if (_state.value.category == category) return
        _state.update { derive(it.copy(category = category)) }
    }

    fun toggleDateGroup(key: String) {
        _state.update { s ->
            val collapsed = s.collapsedDateKeys
            s.copy(
                collapsedDateKeys = if (key in collapsed) collapsed - key else collapsed + key,
            )
        }
    }

    // ---------- 新版页面路由：搜索 / 关于 / 来源 / 回收站 ----------

    fun openSearch() {
        _state.update { derive(it.copy(route = Route.Search, query = "", category = TypeCategory.ALL)) }
    }

    fun cancelSearch() {
        if (_state.value.route != Route.Search) return
        _state.update { derive(it.copy(route = Route.Home, query = "")) }
    }

    fun openAbout() {
        _state.update { it.copy(route = Route.About) }
    }

    fun openSource(sourceKey: String) {
        _state.update { it.copy(route = Route.Source(sourceKey)) }
    }

    fun openRecycleBin() {
        _state.update { it.copy(route = Route.RecycleBin) }
        // 清理孤儿记录：文件夹已在应用外被删除 / 清除时，记录无法恢复，进入回收站时顺手移除
        val snapshot = _state.value.recycle
        if (snapshot.isEmpty()) return
        workScope.launch {
            val missing = withContext(io) {
                snapshot.filterNot { recycleBin.exists(it) }.map { it.id }.toSet()
            }
            if (!isActive || missing.isEmpty()) return@launch
            val kept = _state.value.recycle.filterNot { it.id in missing }
            recycleStore.save(kept)
            _state.update { s -> s.copy(recycle = s.recycle.filterNot { it.id in missing }) }
        }
    }

    // ---------- 新建 / 编辑 TXT 与导入 ----------

    fun openNewText() {
        _state.update {
            it.copy(
                route = Route.Editor,
                discardConfirm = false,
                editor = EditorState(
                    path = null,
                    title = DocumentNaming.UNTITLED_TEXT,
                    content = "",
                ),
            )
        }
    }

    /** 打开已有纯文本文件进行编辑；非 TXT 直接提示，读取失败回首页。 */
    fun openEditorFor(entry: DocumentEntry) {
        if (entry.kind != DocumentKind.TEXT) {
            _state.update { it.copy(message = "仅支持编辑纯文本文件") }
            return
        }
        _state.update {
            it.copy(
                route = Route.Editor,
                discardConfirm = false,
                editor = EditorState(
                    path = entry.path,
                    title = entry.name,
                    content = "",
                    loading = true,
                ),
            )
        }
        workScope.launch {
            val result = withContext(io) { documentFiles.readPlainText(entry.path) }
            if (!isActive) return@launch
            _state.update { s ->
                val editor = s.editor
                if (s.route == Route.Editor && editor != null && editor.path == entry.path) {
                    when (result) {
                        is PlainTextResult.Success -> s.copy(
                            editor = editor.copy(content = result.text, initialContent = result.text, loading = false),
                        )

                        PlainTextResult.TooLarge -> s.copy(
                            editor = null,
                            route = Route.Home,
                            message = "文件超过 4 MB，无法在应用内编辑：${entry.name}",
                        )

                        PlainTextResult.Unreadable -> s.copy(
                            editor = null,
                            route = Route.Home,
                            message = "无法打开文件：${entry.name}",
                        )
                    }
                } else {
                    s
                }
            }
        }
    }

    fun onEditorTitleChange(title: String) {
        _state.update { s -> s.copy(editor = s.editor?.copy(title = title)) }
    }

    fun onEditorContentChange(content: String) {
        _state.update { s -> s.copy(editor = s.editor?.copy(content = content)) }
    }

    /** 保存编辑器内容：新建则写入应用文档目录（自动补 .txt、重名加序号），已有文件直接覆盖。 */
    fun saveEditor() {
        val editor = _state.value.editor ?: return
        if (editor.saving || editor.loading) return
        _state.update { s -> s.copy(editor = s.editor?.copy(saving = true)) }
        workScope.launch {
            val result = withContext(io) {
                documentFiles.writeTextFile(editor.path, editor.title, editor.content)
            }
            if (!isActive) return@launch
            when (result) {
                is FileOpResult.Success -> {
                    _state.update { s ->
                        derive(
                            s.copy(
                                route = Route.Home,
                                editor = null,
                                infoEntry = null,
                                message = "已保存：${result.name}",
                            ),
                        )
                    }
                    ensureIndex(force = true)
                }

                is FileOpResult.Failure -> _state.update { s ->
                    s.copy(editor = s.editor?.copy(saving = false), message = result.message)
                }
            }
        }
    }

    /** 从系统文件选择器导入到应用文档目录。 */
    fun importDocument(uri: String) {
        workScope.launch {
            val result = withContext(io) { documentFiles.importFromUri(uri) }
            if (!isActive) return@launch
            when (result) {
                is FileOpResult.Success -> {
                    _state.update { it.copy(message = "已导入：${result.name}") }
                    ensureIndex(force = true)
                }

                is FileOpResult.Failure -> _state.update { it.copy(message = result.message) }
            }
        }
    }

    // ---------- 离线工具：文本 / Markdown 转 PDF、图片转 PDF ----------

    fun convertTextToPdf(uri: String) {
        workScope.launch {
            val result = withContext(io) { documentFiles.createTextPdf(uri) }
            if (!isActive) return@launch
            when (result) {
                is FileOpResult.Success -> {
                    _state.update { it.copy(message = "已生成 PDF：${result.name}（我的文档）") }
                    ensureIndex(force = true)
                }

                is FileOpResult.Failure -> _state.update { it.copy(message = result.message) }
            }
        }
    }

    fun convertImagesToPdf(uris: List<String>) {
        if (uris.isEmpty()) return
        workScope.launch {
            val result = withContext(io) { documentFiles.createImagePdf(uris) }
            if (!isActive) return@launch
            when (result) {
                is FileOpResult.Success -> {
                    _state.update { it.copy(message = "已生成 PDF：${result.name}（我的文档）") }
                    ensureIndex(force = true)
                }

                is FileOpResult.Failure -> _state.update { it.copy(message = result.message) }
            }
        }
    }

    // ---------- 重命名 / 移动到「我的文档」 ----------

    /**
     * 重命名「我的文档」内的文件（重名自动追加序号）；成功后更新最近记录、阅读位置与当前路由。
     * 外部目录文件受分区存储限制不做应用内改名，仅提示。
     */
    fun renameDocument(entry: DocumentEntry, input: String) {
        val root = _state.value.storageRoot
        if (!DocumentMutations.canRename(entry.path, root)) {
            _state.update { it.copy(message = DocumentMutations.EXTERNAL_RENAME_HINT) }
            return
        }
        val newName = when (val check = DocumentMutations.renamedName(entry.name, input)) {
            is RenameCheck.Invalid -> {
                _state.update { it.copy(message = check.message) }
                return
            }
            is RenameCheck.Ok -> check.name
        }
        if (!renameInFlight.add(entry.path)) return
        workScope.launch {
            try {
                val result = withContext(io) { documentFiles.renameDocument(entry.path, newName) }
                if (!isActive) return@launch
                when (result) {
                    is FileOpResult.Success -> {
                        remapPath(entry.path, result.path)
                        _state.update { it.copy(infoEntry = null, message = "已重命名为 ${result.name}") }
                        ensureIndex(force = true)
                    }
                    is FileOpResult.Failure -> _state.update { it.copy(message = result.message) }
                }
            } finally {
                renameInFlight.remove(entry.path)
            }
        }
    }

    /** 把外部目录的文档移动到「我的文档」（重名自动追加序号）。 */
    fun moveDocumentToAppDir(entry: DocumentEntry) {
        val root = _state.value.storageRoot
        if (!DocumentMutations.canMoveToAppDir(entry.path, root)) {
            _state.update { it.copy(message = DocumentMutations.ALREADY_IN_APP_DIR) }
            return
        }
        if (!renameInFlight.add(entry.path)) return
        workScope.launch {
            try {
                val result = withContext(io) { documentFiles.moveToAppDir(entry.path) }
                if (!isActive) return@launch
                when (result) {
                    is FileOpResult.Success -> {
                        remapPath(entry.path, result.path)
                        _state.update { it.copy(infoEntry = null, message = "已移动到「我的文档」：${result.name}") }
                        ensureIndex(force = true)
                    }
                    is FileOpResult.Failure -> _state.update { it.copy(message = result.message) }
                }
            } finally {
                renameInFlight.remove(entry.path)
            }
        }
    }

    /** 文件改名或移动后同步内存与持久化里的路径引用，避免最近记录 / 阅读位置 / 当前阅读器指向旧路径。 */
    private fun remapPath(oldPath: String, newPath: String) {
        if (oldPath == newPath) return
        val updatedRecents = _state.value.recents.map { if (it.path == oldPath) it.copy(path = newPath) else it }
        if (updatedRecents != _state.value.recents) recentStore.save(updatedRecents)
        val updatedPositions = positions.map {
            if (it.path == oldPath) ReadingPosition(path = newPath, page = it.page, scroll = it.scroll) else it
        }
        if (updatedPositions != positions) {
            positions = updatedPositions
            positionStore.save(positions)
        }
        if (cachedPdfPages?.first == oldPath) cachedPdfPages = null
        if (searchTextCache?.first == oldPath) searchTextCache = null
        if (fullTextEntries.any { it.path == oldPath }) {
            fullTextEntries = fullTextEntries.filterNot { it.path == oldPath }
            runCatching { fullTextStore.save(fullTextEntries) }
        }
        val updatedFavorites = FavoriteList.rename(_state.value.favorites, oldPath, newPath)
        if (updatedFavorites != _state.value.favorites) {
            runCatching { favoriteStore.save(updatedFavorites) }
        }
        thumbRequests.remove(oldPath)
        val route = _state.value.route
        val leavesDoc = (route as? Route.Reader)?.path == oldPath || (route as? Route.PdfReader)?.path == oldPath
        _state.update { s ->
            derive(
                s.copy(
                    recents = updatedRecents,
                    favorites = updatedFavorites,
                    thumbs = s.thumbs - oldPath,
                    route = if (leavesDoc) Route.Home else s.route,
                    reader = if (leavesDoc) null else s.reader,
                    resumePosition = if (leavesDoc) null else s.resumePosition,
                    pdfSearch = if (leavesDoc) null else s.pdfSearch,
                    pdfOutline = if (leavesDoc) emptyList() else s.pdfOutline,
                    pdfPages = if (leavesDoc) null else s.pdfPages,
                ),
            )
        }
        refreshRecentDocs()
    }

    // ---------- 多选批量操作 ----------

    /** 进入多选模式；[path] 为空时先进入空选状态，由列表点击勾选。 */
    fun enterSelection(path: String? = null) {
        val docs = _state.value.documents
        val valid = path?.takeIf { p -> docs.any { it.path == p } }
        _state.update { it.copy(selectionMode = true, selectedPaths = setOfNotNull(valid)) }
    }

    fun toggleSelection(path: String) {
        _state.update { s ->
            if (!s.selectionMode) return@update s
            val next = if (path in s.selectedPaths) s.selectedPaths - path else s.selectedPaths + path
            s.copy(selectedPaths = next)
        }
    }

    fun selectPaths(paths: List<String>) {
        _state.update { s ->
            if (!s.selectionMode) s else s.copy(selectedPaths = paths.toSet())
        }
    }

    fun exitSelection() {
        _state.update { it.copy(selectionMode = false, selectedPaths = emptySet()) }
    }

    /** 批量移入回收站：逐个复用单文件删除逻辑（各自防重入），随后退出多选。 */
    fun deleteSelected() {
        val paths = _state.value.selectedPaths
        if (paths.isEmpty()) return
        val entries = _state.value.documents.filter { it.path in paths }
        exitSelection()
        entries.forEach { deleteDocument(it) }
    }

    /** 批量把选中的外部文档移到「我的文档」：已在其中的跳过，结束后汇总提示并退出多选。 */
    fun moveSelectedToAppDir() {
        val s = _state.value
        val selected = s.documents.filter { it.path in s.selectedPaths }
        if (selected.isEmpty()) {
            exitSelection()
            return
        }
        val movable = selected.filter { DocumentMutations.canMoveToAppDir(it.path, s.storageRoot) }
        exitSelection()
        if (movable.isEmpty()) {
            _state.update { it.copy(message = "选中的文件已在「我的文档」中") }
            return
        }
        val skipped = selected.size - movable.size
        workScope.launch {
            var moved = 0
            var failed = 0
            for (entry in movable) {
                if (!renameInFlight.add(entry.path)) {
                    failed++
                    continue
                }
                try {
                    val result = withContext(io) { documentFiles.moveToAppDir(entry.path) }
                    if (!isActive) return@launch
                    when (result) {
                        is FileOpResult.Success -> {
                            remapPath(entry.path, result.path)
                            moved++
                        }
                        is FileOpResult.Failure -> failed++
                    }
                } finally {
                    renameInFlight.remove(entry.path)
                }
            }
            val parts = buildList {
                if (moved > 0) add("已移动 $moved 项到「我的文档」")
                if (skipped > 0) add("$skipped 项已在「我的文档」跳过")
                if (failed > 0) add("$failed 项移动失败")
            }
            _state.update { it.copy(message = parts.joinToString("，")) }
            if (moved > 0) ensureIndex(force = true)
        }
    }

    // ---------- PDF 工具：合并 / 拆分 / 导出图片 ----------

    /** 进入 PDF 工具页；[uris] 为外部传入的 PDF，[paths] 为本地已有 PDF 路径。 */
    fun openPdfTools(mode: PdfToolMode, uris: List<String> = emptyList(), paths: List<String> = emptyList()) {
        readerJob?.cancel()
        searchJob?.cancel()
        outlineJob?.cancel()
        _state.update { s ->
            s.copy(
                route = Route.PdfTools,
                infoEntry = null,
                reader = null,
                resumePosition = null,
                pdfSearch = null,
                pdfOutline = emptyList(),
                pdfPages = null,
                pdfTools = PdfToolsState(mode = mode),
            )
        }
        if (uris.isNotEmpty() || paths.isNotEmpty()) addPdfToolInputs(uris = uris, paths = paths)
    }

    /** 多选模式下把选中的 PDF 带入合并工具；未选 PDF 时仅提示。 */
    fun openPdfToolsForSelection() {
        val s = _state.value
        val pdfPaths = s.documents
            .filter { it.path in s.selectedPaths && it.kind == DocumentKind.PDF }
            .map { it.path }
        if (pdfPaths.isEmpty()) {
            _state.update { it.copy(message = "请至少选择 1 个 PDF 文件") }
            return
        }
        exitSelection()
        openPdfTools(PdfToolMode.MERGE, paths = pdfPaths)
    }

    /** PDF 工具页内通过文件选择器继续添加 PDF。 */
    fun addPdfToolUris(uris: List<String>) {
        if (uris.isEmpty()) return
        addPdfToolInputs(uris = uris)
    }

    private fun addPdfToolInputs(uris: List<String> = emptyList(), paths: List<String> = emptyList()) {
        val current = _state.value.pdfTools ?: return
        if (current.busy) return
        setPdfToolsBusy(true)
        workScope.launch {
            val result: PdfStageResult = withContext(io) {
                if (uris.isNotEmpty()) {
                    documentFiles.stagePdfInputs(uris)
                } else {
                    val staged = mutableListOf<StagedPdf>()
                    var failure: PdfStageResult.Failure? = null
                    for (path in paths) {
                        val name = DocumentPath.nameOf(path)
                        when (val count = documentFiles.pdfPageCount(path)) {
                            is PdfPageCountResult.Ok -> staged += StagedPdf(path, name, count.pageCount)
                            PdfPageCountResult.Encrypted -> {
                                failure = PdfStageResult.Failure("$name 已加密或受密码保护，暂不支持合并 / 拆分")
                                break
                            }
                            PdfPageCountResult.Unreadable -> {
                                failure = PdfStageResult.Failure("$name 已损坏或不是有效的 PDF 文件")
                                break
                            }
                        }
                    }
                    failure ?: PdfStageResult.Success(staged)
                }
            }
            if (!isActive) return@launch
            _state.update { s ->
                val tools = s.pdfTools ?: return@update s
                when (result) {
                    is PdfStageResult.Failure ->
                        s.copy(pdfTools = tools.copy(busy = false), message = result.message)
                    is PdfStageResult.Success -> {
                        val seen = tools.sources.mapTo(HashSet()) { it.path }
                        val added = result.items.filter { seen.add(it.path) }.map {
                            PdfToolSource(path = it.path, name = it.name, pageCount = it.pageCount)
                        }
                        val merged = tools.sources + added
                        s.copy(
                            pdfTools = tools.copy(
                                sources = merged,
                                targetPath = tools.targetPath ?: merged.firstOrNull()?.path,
                                busy = false,
                            ),
                        )
                    }
                }
            }
        }
    }

    /** 从输入列表中移除一个 PDF（同时清理暂存文件引用）。 */
    fun removePdfToolSource(path: String) {
        _state.update { s ->
            val tools = s.pdfTools ?: return@update s
            if (tools.busy) return@update s
            val remaining = tools.sources.filterNot { it.path == path }
            val nextTarget = tools.targetPath?.takeIf { t -> remaining.any { it.path == t } }
                ?: remaining.firstOrNull()?.path
            s.copy(pdfTools = tools.copy(sources = remaining, targetPath = nextTarget))
        }
    }

    /** 调整合并顺序：把 [index] 处的文件上移 / 下移 [delta] 位。 */
    fun movePdfToolSource(index: Int, delta: Int) {
        _state.update { s ->
            val tools = s.pdfTools ?: return@update s
            if (tools.busy) return@update s
            val moved = PdfToolPlans.moveSource(tools.sources, index, delta)
            if (moved == tools.sources) s else s.copy(pdfTools = tools.copy(sources = moved))
        }
    }

    /** 拆分 / 导出图片前选择当前操作的源文件。 */
    fun selectPdfToolTarget(path: String) {
        _state.update { s ->
            val tools = s.pdfTools ?: return@update s
            if (tools.busy || tools.sources.none { it.path == path }) {
                s
            } else {
                s.copy(pdfTools = tools.copy(targetPath = path))
            }
        }
    }

    fun setPdfToolMode(mode: PdfToolMode) {
        _state.update { s ->
            val tools = s.pdfTools ?: return@update s
            if (tools.busy || tools.mode == mode) s else s.copy(pdfTools = tools.copy(mode = mode))
        }
    }

    /** 切换输出目录：null 表示「我的文档」，否则为用户通过系统目录选择器选定的 SAF 目录树。 */
    fun setPdfToolDestination(treeUri: String?) {
        _state.update { s ->
            val tools = s.pdfTools ?: return@update s
            if (tools.busy) s else s.copy(pdfTools = tools.copy(destinationTreeUri = treeUri))
        }
    }

    /** 合并：按当前顺序把所有输入合并为一个 PDF。 */
    fun runPdfMerge() {
        val tools = _state.value.pdfTools ?: return
        if (tools.busy) return
        val sources = tools.sources
        if (sources.size < 2) {
            _state.update { it.copy(message = "请至少添加 2 个 PDF 文件再合并") }
            return
        }
        val invalid = sources.firstOrNull { !it.valid }
        if (invalid != null) {
            _state.update { it.copy(message = "「${invalid.name}」没有可读取的页面，无法合并") }
            return
        }
        val treeUri = tools.destinationTreeUri
        setPdfToolsBusy(true)
        workScope.launch {
            val result = withContext(io) { documentFiles.mergePdfs(sources.map { it.path }, treeUri) }
            if (!isActive) return@launch
            when (result) {
                is FileOpResult.Success -> finishPdfTool("已合并为：${result.name}（${destinationLabel(treeUri)}）")
                is FileOpResult.Failure -> failPdfTool(result.message)
            }
        }
    }

    /** 按页码范围拆分：每个区间拆成一个文件（如 1-3,5,7-9）。 */
    fun runPdfSplit(rangeText: String) {
        val tools = _state.value.pdfTools ?: return
        if (tools.busy) return
        val target = tools.target
        if (target == null || !target.valid) {
            _state.update { it.copy(message = "请先选择要拆分的 PDF 文件") }
            return
        }
        val segments = when (val parsed = PdfPageRange.parse(rangeText, target.pageCount)) {
            is PdfRangeResult.Success -> parsed.segments
            is PdfRangeResult.Failure -> {
                _state.update { it.copy(message = parsed.message) }
                return
            }
        }
        if (segments.size > PdfToolPlans.SPLIT_MAX_OUTPUTS) {
            _state.update {
                it.copy(message = "拆分出的文件过多（上限 ${PdfToolPlans.SPLIT_MAX_OUTPUTS} 个），请减少分段")
            }
            return
        }
        executePdfSplit(target, segments.map { it.pages }, "已将「${target.name}」拆分为 ${segments.size} 个文件")
    }

    /** 每页拆成单独文件。 */
    fun runPdfSplitEveryPage() {
        val tools = _state.value.pdfTools ?: return
        if (tools.busy) return
        val target = tools.target
        if (target == null || !target.valid) {
            _state.update { it.copy(message = "请先选择要拆分的 PDF 文件") }
            return
        }
        if (target.pageCount > PdfToolPlans.SPLIT_MAX_OUTPUTS) {
            _state.update {
                it.copy(
                    message = "页数过多（共 ${target.pageCount} 页，每页拆分上限 ${PdfToolPlans.SPLIT_MAX_OUTPUTS} 个文件），请改用按范围拆分",
                )
            }
            return
        }
        val groups = (0 until target.pageCount).map { listOf(it) }
        executePdfSplit(target, groups, "已将「${target.name}」拆分为 ${target.pageCount} 个文件")
    }

    private fun executePdfSplit(target: PdfToolSource, groups: List<List<Int>>, successMessage: String) {
        val treeUri = _state.value.pdfTools?.destinationTreeUri
        setPdfToolsBusy(true)
        workScope.launch {
            val result = withContext(io) { documentFiles.splitPdf(target.path, groups, treeUri) }
            if (!isActive) return@launch
            when (result) {
                is PdfBatchResult.Success -> finishPdfTool("$successMessage（${destinationLabel(treeUri)}）")
                is PdfBatchResult.Failure -> failPdfTool(result.message)
            }
        }
    }

    /** 导出图片：[rangeText] 留空表示全部页，否则按页码范围解析；格式支持 PNG / JPG。 */
    fun runPdfExportImages(rangeText: String, format: PdfImageFormat) {
        val tools = _state.value.pdfTools ?: return
        if (tools.busy) return
        val target = tools.target
        if (target == null || !target.valid) {
            _state.update { it.copy(message = "请先选择要导出图片的 PDF 文件") }
            return
        }
        val pageIndices = if (rangeText.isBlank()) {
            (0 until target.pageCount).toList()
        } else {
            when (val parsed = PdfPageRange.parse(rangeText, target.pageCount)) {
                is PdfRangeResult.Success -> parsed.segments.flatMap { it.pages }
                is PdfRangeResult.Failure -> {
                    _state.update { it.copy(message = parsed.message) }
                    return
                }
            }
        }
        if (pageIndices.isEmpty()) {
            _state.update { it.copy(message = "请先选择要导出的页面") }
            return
        }
        if (pageIndices.size > PdfToolPlans.EXPORT_MAX_IMAGES) {
            _state.update {
                it.copy(message = "导出的图片过多（上限 ${PdfToolPlans.EXPORT_MAX_IMAGES} 张），请缩小页码范围")
            }
            return
        }
        val treeUri = tools.destinationTreeUri
        setPdfToolsBusy(true)
        workScope.launch {
            val result = withContext(io) { documentFiles.exportPdfImages(target.path, pageIndices, format, treeUri) }
            if (!isActive) return@launch
            when (result) {
                is PdfBatchResult.Success ->
                    finishPdfTool("已导出 ${result.items.size} 张${format.label}图片（${destinationLabel(treeUri)}）")
                is PdfBatchResult.Failure -> failPdfTool(result.message)
            }
        }
    }

    private fun setPdfToolsBusy(busy: Boolean) {
        _state.update { s -> s.pdfTools?.let { s.copy(pdfTools = it.copy(busy = busy)) } ?: s }
    }

    private fun failPdfTool(message: String) {
        _state.update { s ->
            s.pdfTools?.let { s.copy(pdfTools = it.copy(busy = false), message = message) } ?: s
        }
    }

    /** 工具完成后回到首页「最近」并强制重扫，让新生成的产物立刻出现在列表里。 */
    private fun finishPdfTool(message: String) {
        _state.update { s ->
            derive(
                s.copy(
                    route = Route.Home,
                    tab = HomeTab.RECENT,
                    pdfTools = null,
                    selectionMode = false,
                    selectedPaths = emptySet(),
                    message = message,
                ),
            )
        }
        ensureIndex(force = true)
    }

    private fun destinationLabel(treeUri: String?): String =
        if (treeUri.isNullOrBlank()) "我的文档" else "所选目录"

    // ---------- 外部传入的 PDF（系统分享 / 打开 / scanner 导出） ----------

    /** 接收外部传入的 PDF（content:// 或 file://）：授权后立即导入，未授权时先暂存待授权补处理。 */
    fun onIncomingUris(uris: List<String>) {
        val cleaned = uris.filter { it.isNotBlank() }
        if (cleaned.isEmpty()) return
        if (!repository.hasAccess()) {
            pendingIncomingUris = (pendingIncomingUris + cleaned).distinct()
            refreshAccess()
            return
        }
        workScope.launch {
            val results = withContext(io) {
                cleaned.map { uri -> documentFiles.importFromUri(uri) }
            }
            if (!isActive) return@launch
            val successes = results.filterIsInstance<FileOpResult.Success>()
            val firstFailure = results.filterIsInstance<FileOpResult.Failure>().firstOrNull()?.message
            when {
                successes.isEmpty() -> _state.update { it.copy(message = firstFailure ?: "无法打开传入的 PDF") }
                successes.size == 1 -> {
                    val item = successes.single()
                    val entry = fileEntry(item.path)
                    _state.update { it.copy(message = "已导入：${item.name}") }
                    openDocument(entry)
                    ensureIndex(force = true)
                }
                else -> {
                    val partial = firstFailure?.let { "（部分文件未能导入：$it）" }.orEmpty()
                    _state.update { it.copy(message = "已导入 ${successes.size} 个文件，可直接合并$partial") }
                    openPdfTools(PdfToolMode.MERGE, paths = successes.map { it.path })
                    ensureIndex(force = true)
                }
            }
        }
    }

    private fun flushPendingIncoming() {
        if (pendingIncomingUris.isEmpty() || !repository.hasAccess()) return
        val pending = pendingIncomingUris
        pendingIncomingUris = emptyList()
        onIncomingUris(pending)
    }

    /** 展示一次性提示（如批量分享失败原因）。 */
    fun showMessage(text: String) {
        _state.update { it.copy(message = text) }
    }

    // ---------- 删除进回收站 / 恢复 / 彻底删除 ----------

    /** 将文档移入回收站：同步从索引与最近记录 / 阅读位置里移除，并触发重扫对齐磁盘。 */
    fun deleteDocument(entry: DocumentEntry) {
        if (!deleteInFlight.add(entry.path)) return
        val deletedAt = now()
        workScope.launch {
            try {
                val record = withContext(io) { recycleBin.moveToRecycle(entry, deletedAt) }
                if (!isActive) return@launch
                if (record == null) {
                    _state.update { it.copy(message = "移入回收站失败：${entry.name}") }
                    return@launch
                }
                val addResult = RecycleList.addWithOverflow(_state.value.recycle, record)
                val updatedRecycle = addResult.entries
                recycleStore.save(updatedRecycle)
                // 超出上限被挤出的旧回收记录，其文件一并彻底删除，避免在回收目录里留下孤儿文件
                if (addResult.dropped.isNotEmpty()) {
                    withContext(io) { addResult.dropped.forEach { recycleBin.purge(it) } }
                    if (!isActive) return@launch
                }
                // 文件已移走，对应路径的 PDF 文本缓存随之失效，避免同一路径后续新文件复用旧内容
                if (cachedPdfPages?.first == entry.path) cachedPdfPages = null
                if (searchTextCache?.first == entry.path) searchTextCache = null
                thumbRequests.remove(entry.path)
                val s0 = _state.value
                val newRecents = s0.recents.filterNot { it.path == entry.path }
                if (newRecents.size != s0.recents.size) recentStore.save(newRecents)
                val newPositions = positions.filterNot { it.path == entry.path }
                if (newPositions.size != positions.size) {
                    positions = newPositions
                    positionStore.save(newPositions)
                }
                val newFavorites = FavoriteList.remove(_state.value.favorites, entry.path)
                if (newFavorites != _state.value.favorites) {
                    runCatching { favoriteStore.save(newFavorites) }
                }
                _state.update { s ->
                    derive(
                        s.copy(
                            recycle = updatedRecycle,
                            infoEntry = s.infoEntry?.takeUnless { it.path == entry.path },
                            documents = s.documents.filterNot { it.path == entry.path },
                            recents = newRecents,
                            recentDocs = s.recentDocs.filterNot { it.entry.path == entry.path },
                            favorites = newFavorites,
                            favoriteDocs = s.favoriteDocs.filterNot { it.entry.path == entry.path },
                            reader = s.reader?.takeUnless { it.path == entry.path },
                            route = if ((s.route as? Route.Reader)?.path == entry.path ||
                                (s.route as? Route.PdfReader)?.path == entry.path
                            ) Route.Home else s.route,
                            pdfSearch = if ((s.route as? Route.PdfReader)?.path == entry.path) null else s.pdfSearch,
                            pdfOutline = if ((s.route as? Route.PdfReader)?.path == entry.path) emptyList() else s.pdfOutline,
                            pdfPages = if ((s.route as? Route.PdfReader)?.path == entry.path) null else s.pdfPages,
                            thumbs = s.thumbs - entry.path,
                            message = "已移入回收站：${entry.name}",
                        ),
                    )
                }
                ensureIndex(force = true)
            } finally {
                deleteInFlight.remove(entry.path)
            }
        }
    }

    /** 从回收站恢复到原位置（重名自动追加序号）；成功后在后台重扫。 */
    fun restoreRecycle(id: String) {
        // 清空进行中或同一记录已有请求在处理时直接忽略，避免重复点击对已移走的文件再次恢复
        if (clearingRecycle.get() || !recycleInFlight.add(id)) return
        val record = RecycleList.find(_state.value.recycle, id)
        if (record == null) {
            recycleInFlight.remove(id)
            return
        }
        workScope.launch {
            try {
                val restoredPath = withContext(io) { recycleBin.restore(record) }
                if (!isActive) return@launch
                if (restoredPath == null) {
                    _state.update { it.copy(message = "恢复失败：${record.name}") }
                    return@launch
                }
                val updated = RecycleList.remove(_state.value.recycle, id)
                recycleStore.save(updated)
                val restoredName = DocumentPath.nameOf(restoredPath)
                _state.update { it.copy(recycle = updated, message = "已恢复：$restoredName") }
                ensureIndex(force = true)
            } finally {
                recycleInFlight.remove(id)
            }
        }
    }

    /** 彻底删除回收站中的一条记录（不可恢复）。 */
    fun purgeRecycle(id: String) {
        if (clearingRecycle.get() || !recycleInFlight.add(id)) return
        val record = RecycleList.find(_state.value.recycle, id)
        if (record == null) {
            recycleInFlight.remove(id)
            return
        }
        workScope.launch {
            try {
                val ok = withContext(io) { recycleBin.purge(record) }
                if (!isActive) return@launch
                if (!ok) {
                    _state.update { it.copy(message = "彻底删除失败：${record.name}") }
                    return@launch
                }
                val updated = RecycleList.remove(_state.value.recycle, id)
                recycleStore.save(updated)
                _state.update { it.copy(recycle = updated, message = "已彻底删除：${record.name}") }
            } finally {
                recycleInFlight.remove(id)
            }
        }
    }

    /** 清空回收站：逐条彻底删除，删除失败的文件保留在列表里；正在恢复 / 删除的单条记录不重复处理。 */
    fun clearRecycle() {
        val entries = _state.value.recycle.filterNot { it.id in recycleInFlight }
        if (entries.isEmpty()) return
        if (!clearingRecycle.compareAndSet(false, true)) return
        workScope.launch {
            try {
                val kept = withContext(io) { entries.filterNot { recycleBin.purge(it) } }
                if (!isActive) return@launch
                recycleStore.save(kept)
                _state.update {
                    it.copy(
                        recycle = kept,
                        message = if (kept.isEmpty()) "回收站已清空" else "部分文件未能删除",
                    )
                }
            } finally {
                clearingRecycle.set(false)
            }
        }
    }

    // ---------- 内部工具 ----------

    /** 在后台读取文本类文档并解析出阅读内容；切回或打开新文档时结果自动丢弃。 */
    private fun loadReader(entry: DocumentEntry, encodingOverride: TextEncoding? = null) {
        readerJob?.cancel()
        _state.update {
            it.copy(
                reader = ReaderState(
                    path = entry.path,
                    title = entry.name,
                    kind = entry.kind,
                    encodingOverride = encodingOverride,
                ),
            )
        }
        readerJob = workScope.launch {
            val content = withContext(io) {
                runCatching { readContent(entry, encodingOverride) }
                    .getOrElse { ReaderContent.Unsupported(UnsupportedReason.READ_FAILED) }
            }
            if (!isActive) return@launch
            _state.update { s ->
                val current = s.reader
                if (current != null && current.path == entry.path && current.encodingOverride == encodingOverride) {
                    s.copy(reader = current.copy(loading = false, content = content))
                } else {
                    s
                }
            }
        }
    }

    private fun readContent(entry: DocumentEntry, encodingOverride: TextEncoding?): ReaderContent = when (entry.kind) {
        DocumentKind.TEXT -> textContent(repository.readTextDocument(entry.path, encodingOverride))
        DocumentKind.MARKDOWN -> when (val result = repository.readTextDocument(entry.path, encodingOverride)) {
            is TextLoadResult.Success -> ReaderContent.Markdown(
                blocks = MarkdownParser.parse(result.text),
                encodingName = result.encoding?.displayName,
                truncated = result.truncated,
            )

            is TextLoadResult.Failure -> ReaderContent.Unsupported(result.reason)
        }

        DocumentKind.WORD -> when (entry.extension) {
            "docx" -> textContent(repository.readWordDocument(entry.path))
            "rtf" -> textContent(repository.readRtfDocument(entry.path))
            // .doc / .wps 旧版格式不做解析，提示用户使用其他应用打开
            else -> ReaderContent.Unsupported(UnsupportedReason.LEGACY_DOC)
        }

        // PDF 走独立阅读器；可预览的压缩文档格式提取纯文本，其余格式提示暂不支持
        DocumentKind.PDF -> ReaderContent.Unsupported(UnsupportedReason.READ_FAILED)
        DocumentKind.IMAGE -> ReaderContent.Image(entry.path)
        DocumentKind.OTHER -> if (OfficeTextExtractor.supports(entry.extension)) {
            textContent(repository.readOfficeDocument(entry.path))
        } else {
            ReaderContent.Unsupported(UnsupportedReason.UNSUPPORTED_FORMAT)
        }
    }

    private fun textContent(result: TextLoadResult): ReaderContent = when (result) {
        is TextLoadResult.Success -> ReaderContent.Text(
            text = result.text,
            encodingName = result.encoding?.displayName,
            truncated = result.truncated,
        )

        is TextLoadResult.Failure -> ReaderContent.Unsupported(result.reason)
    }

    private fun derive(state: DocumentsUiState): DocumentsUiState {
        val categoryDocs = DocumentSorter.sort(
            TypeCategory.filter(state.documents, state.category),
            SortOrder.MODIFIED_DESC,
        )
        val appDir = DocumentNaming.appDir(state.storageRoot)
        val nameMatched = DocumentSearch.filter(categoryDocs, state.query).mapTo(HashSet()) { it.path }
        return state.copy(
            visible = DocumentSorter.visible(
                docs = state.documents,
                query = state.query,
                filter = state.filter,
                order = state.sortOrder,
                reversed = state.sortReversed,
            ),
            counts = DocumentSorter.counts(state.documents),
            categoryDocs = categoryDocs,
            availableCategories = TypeCategory.available(state.documents),
            dateGroups = DocumentDateGroups.group(categoryDocs, now()),
            searchResults = DocumentSearch.filter(categoryDocs, state.query),
            bodyHits = bodyHitsFor(state, categoryDocs, nameMatched),
            sourceGroups = DocumentSourceGroups.group(state.documents, state.storageRoot, appDir),
            createdDocs = state.documents
                .filter { DocumentNaming.isInside(it.path, appDir) }
                .sortedWith(compareByDescending<DocumentEntry> { it.modifiedAt }.thenBy { it.name.lowercase() })
                .take(3),
        )
    }

    /** 正文命中：限定在当前类型 chip 内，并排除文件名已命中的条目不重复展示。 */
    private fun bodyHitsFor(
        state: DocumentsUiState,
        categoryDocs: List<DocumentEntry>,
        nameMatched: Set<String>,
    ): List<BodyHit> {
        if (state.query.isBlank() || fullTextEntries.isEmpty()) return emptyList()
        val allowed = categoryDocs.associateBy { it.path }
        return FullTextIndex.search(fullTextEntries, state.query).mapNotNull { hit ->
            if (hit.path in nameMatched) return@mapNotNull null
            val entry = allowed[hit.path] ?: return@mapNotNull null
            BodyHit(entry, hit.snippet)
        }
    }

    private fun updateSettings(transform: (DocumentsUiState) -> DocumentsUiState) {
        _state.update(transform)
        val s = _state.value
        settingsStore.save(
            ReaderSettings(
                fontSizeSp = s.fontSizeSp,
                lineSpacing = s.lineSpacing,
                eyeCare = s.eyeCare,
                themeMode = s.themeMode,
                viewMode = s.viewMode,
                sortOrder = s.sortOrder,
                sortReversed = s.sortReversed,
                filter = s.filter,
            ),
        )
    }

    private fun removeRecent(path: String) {
        val kept = _state.value.recents.filterNot { it.path == path }
        if (kept.size == _state.value.recents.size) return
        recentStore.save(kept)
        _state.update { it.copy(recents = kept) }
        refreshRecentDocs()
    }

    /**
     * 把最近记录与当前索引 / 磁盘对齐：
     * - 扫描完成前只做轻量展示（按路径取文件名），避免无权限时误删记录；
     * - 扫描完成后，已在索引中的取完整元数据，不在索引但仍存在的用路径兜底，已不存在的移除。
     */
    private fun refreshRecentDocs() {
        val s = _state.value
        if (!s.indexReady) {
            val placeholder = s.recents.map { recent ->
                RecentDocument(entry = fileEntry(recent.path), openedAt = recent.openedAt)
            }
            _state.update { it.copy(recentDocs = placeholder) }
            return
        }
        val byPath = s.documents.associateBy { it.path }
        val keptRecents = ArrayList<RecentEntry>()
        val docs = ArrayList<RecentDocument>()
        for (recent in s.recents) {
            val doc = byPath[recent.path]
            when {
                doc != null -> {
                    keptRecents += recent
                    docs += RecentDocument(doc, recent.openedAt)
                }

                repository.exists(recent.path) -> {
                    keptRecents += recent
                    docs += RecentDocument(fileEntry(recent.path), recent.openedAt)
                }

                else -> Unit
            }
        }
        if (keptRecents.size != s.recents.size) recentStore.save(keptRecents)
        val keptFavorites = ArrayList<FavoriteEntry>()
        val favDocs = ArrayList<RecentDocument>()
        for (fav in s.favorites) {
            val doc = byPath[fav.path]
            when {
                doc != null -> {
                    keptFavorites += fav
                    favDocs += RecentDocument(doc, fav.addedAt)
                }

                repository.exists(fav.path) -> {
                    keptFavorites += fav
                    favDocs += RecentDocument(fileEntry(fav.path), fav.addedAt)
                }

                else -> Unit
            }
        }
        if (keptFavorites.size != s.favorites.size) runCatching { favoriteStore.save(keptFavorites) }
        _state.update { it.copy(recents = keptRecents, recentDocs = docs, favorites = keptFavorites, favoriteDocs = favDocs) }
    }

    companion object {
        const val MSG_SCAN_FAILED = "扫描文档时出错，请点击刷新重试"

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                DocumentsViewModel(
                    repository = container.repository,
                    recentStore = container.recentStore,
                    settingsStore = container.settingsStore,
                    positionStore = container.positionStore,
                    recycleBin = container.recycleBin,
                    recycleStore = container.recycleStore,
                    documentFiles = container.documentFiles,
                    thumbnailLoader = container.thumbnailLoader,
                    fullTextStore = container.fullTextStore,
                    favoriteStore = container.favoriteStore,
                    searchHistoryStore = container.searchHistoryStore,
                )
            }
        }
    }
}
