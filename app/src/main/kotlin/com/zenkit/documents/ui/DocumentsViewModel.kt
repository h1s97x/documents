package com.zenkit.documents.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.zenkit.documents.data.AppContainer
import com.zenkit.documents.domain.CategoryFilter
import com.zenkit.documents.domain.DocumentEntry
import com.zenkit.documents.domain.DocumentIndex
import com.zenkit.documents.domain.DocumentKind
import com.zenkit.documents.domain.DocumentPath
import com.zenkit.documents.domain.DocumentRepository
import com.zenkit.documents.domain.DocumentSorter
import com.zenkit.documents.domain.FontSizeSpec
import com.zenkit.documents.domain.MarkdownParser
import com.zenkit.documents.domain.MdBlock
import com.zenkit.documents.domain.OfficeTextExtractor
import com.zenkit.documents.domain.PdfSearch
import com.zenkit.documents.domain.PdfSearchHit
import com.zenkit.documents.domain.ReaderSettings
import com.zenkit.documents.domain.ReadingPosition
import com.zenkit.documents.domain.ReadingPositionList
import com.zenkit.documents.domain.ReadingPositionStore
import com.zenkit.documents.domain.RecentEntry
import com.zenkit.documents.domain.RecentList
import com.zenkit.documents.domain.RecentStore
import com.zenkit.documents.domain.SettingsStore
import com.zenkit.documents.domain.SortOrder
import com.zenkit.documents.domain.TextEncoding
import com.zenkit.documents.domain.TextLoadResult
import com.zenkit.documents.domain.ThemeMode
import com.zenkit.documents.domain.UnsupportedReason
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

/** 应用内页面路由：首页、文本 / Markdown / Word 阅读器、PDF 阅读器。 */
sealed interface Route {
    data object Home : Route
    data class Reader(val path: String) : Route
    data class PdfReader(val path: String) : Route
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
    val filter: CategoryFilter = CategoryFilter.ALL,
    val sortOrder: SortOrder = SortOrder.MODIFIED_DESC,
    /** 是否在当前排序方式的默认方向基础上整体倒序。 */
    val sortReversed: Boolean = false,
    val viewMode: ViewMode = ViewMode.LIST,
    val fontSizeSp: Int = FontSizeSpec.DEFAULT,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val recents: List<RecentEntry> = emptyList(),
    val recentDocs: List<RecentDocument> = emptyList(),
    val route: Route = Route.Home,
    val reader: ReaderState? = null,
    /** 打开阅读器时读取到的上次阅读位置，用于恢复 PDF 页码或文本滚动偏移。 */
    val resumePosition: ReadingPosition? = null,
    val pdfSearch: PdfSearchState? = null,
    val settingsOpen: Boolean = false,
    val infoEntry: DocumentEntry? = null,
    val message: String? = null,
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
) : ViewModel() {

    private val workScope: CoroutineScope = scope ?: viewModelScope

    private val _state = MutableStateFlow(DocumentsUiState(storageRoot = repository.storageRoot()))
    val state: StateFlow<DocumentsUiState> = _state.asStateFlow()

    private var scanJob: Job? = null
    private var readerJob: Job? = null
    private var searchJob: Job? = null
    private var indexValid = false

    /** 最近一次提取的 PDF 页面文本缓存（仅保留一个文档，避免重复解析）。 */
    private var cachedPdfPages: Pair<String, List<String>>? = null

    /** 各文档的阅读位置（最近使用在前），落盘由 [positionStore] 负责。 */
    private var positions: List<ReadingPosition> = emptyList()

    init {
        val settings = settingsStore.load()
        _state.update { s ->
            s.copy(
                fontSizeSp = settings.fontSizeSp,
                themeMode = settings.themeMode,
                viewMode = settings.viewMode,
                sortOrder = settings.sortOrder,
                sortReversed = settings.sortReversed,
                filter = settings.filter,
            )
        }
        positions = positionStore.load()
        val storedRecents = recentStore.load()
        _state.update { it.copy(recents = storedRecents) }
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
        }
    }

    // ---------- 首页筛选、搜索、排序、视图 ----------

    fun onQueryChange(query: String) {
        _state.update { derive(it.copy(query = query)) }
    }

    fun clearQuery() = onQueryChange("")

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
            _state.update {
                it.copy(
                    recents = updated,
                    route = Route.PdfReader(entry.path),
                    reader = null,
                    resumePosition = resume,
                    pdfSearch = PdfSearchState(path = entry.path),
                )
            }
        } else {
            searchJob?.cancel()
            _state.update {
                it.copy(
                    recents = updated,
                    route = Route.Reader(entry.path),
                    resumePosition = resume,
                    pdfSearch = null,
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
        if (_state.value.route == Route.Home) return
        readerJob?.cancel()
        searchJob?.cancel()
        _state.update { it.copy(route = Route.Home, reader = null, resumePosition = null, pdfSearch = null) }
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

    private fun derive(state: DocumentsUiState): DocumentsUiState = state.copy(
        visible = DocumentSorter.visible(
            docs = state.documents,
            query = state.query,
            filter = state.filter,
            order = state.sortOrder,
            reversed = state.sortReversed,
        ),
        counts = DocumentSorter.counts(state.documents),
    )

    private fun updateSettings(transform: (DocumentsUiState) -> DocumentsUiState) {
        _state.update(transform)
        val s = _state.value
        settingsStore.save(
            ReaderSettings(
                fontSizeSp = s.fontSizeSp,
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
        if (s.recents.isEmpty()) {
            _state.update { it.copy(recentDocs = emptyList()) }
            return
        }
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
        _state.update { it.copy(recents = keptRecents, recentDocs = docs) }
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
                )
            }
        }
    }
}
