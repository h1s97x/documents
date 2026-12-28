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
import com.zenkit.documents.domain.ReaderSettings
import com.zenkit.documents.domain.RecentEntry
import com.zenkit.documents.domain.RecentList
import com.zenkit.documents.domain.RecentStore
import com.zenkit.documents.domain.SettingsStore
import com.zenkit.documents.domain.SortOrder
import com.zenkit.documents.domain.ThemeMode
import com.zenkit.documents.domain.ViewMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val viewMode: ViewMode = ViewMode.LIST,
    val fontSizeSp: Int = FontSizeSpec.DEFAULT,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val recents: List<RecentEntry> = emptyList(),
    val recentDocs: List<RecentDocument> = emptyList(),
    val route: Route = Route.Home,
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
    private val io: CoroutineDispatcher = Dispatchers.IO,
    scope: CoroutineScope? = null,
    private val now: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    private val workScope: CoroutineScope = scope ?: viewModelScope

    private val _state = MutableStateFlow(DocumentsUiState(storageRoot = repository.storageRoot()))
    val state: StateFlow<DocumentsUiState> = _state.asStateFlow()

    private var scanJob: Job? = null
    private var indexValid = false

    init {
        val settings = settingsStore.load()
        _state.update { s ->
            s.copy(
                fontSizeSp = settings.fontSizeSp,
                themeMode = settings.themeMode,
                viewMode = settings.viewMode,
                sortOrder = settings.sortOrder,
                filter = settings.filter,
            )
        }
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

    fun setViewMode(mode: ViewMode) {
        if (_state.value.viewMode == mode) return
        updateSettings { it.copy(viewMode = mode) }
    }

    fun toggleViewMode() {
        val next = if (_state.value.viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
        setViewMode(next)
    }

    // ---------- 阅读设置 ----------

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
        val route = if (entry.kind == DocumentKind.PDF) Route.PdfReader(entry.path) else Route.Reader(entry.path)
        _state.update { it.copy(recents = updated, route = route) }
        refreshRecentDocs()
    }

    fun openRecent(recent: RecentDocument) {
        val resolved = _state.value.documents.firstOrNull { it.path == recent.entry.path } ?: recent.entry
        openDocument(resolved)
    }

    fun back() {
        _state.update { if (it.route == Route.Home) it else it.copy(route = Route.Home) }
    }

    fun showInfo(entry: DocumentEntry) {
        _state.update { it.copy(infoEntry = entry) }
    }

    fun dismissInfo() {
        _state.update { it.copy(infoEntry = null) }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    // ---------- 内部工具 ----------

    private fun derive(state: DocumentsUiState): DocumentsUiState = state.copy(
        visible = DocumentSorter.visible(state.documents, state.query, state.filter, state.sortOrder),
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
                RecentDocument(
                    entry = DocumentEntry(recent.path, DocumentPath.nameOf(recent.path), 0L, 0L),
                    openedAt = recent.openedAt,
                )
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
                    docs += RecentDocument(
                        DocumentEntry(recent.path, DocumentPath.nameOf(recent.path), 0L, 0L),
                        recent.openedAt,
                    )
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
                )
            }
        }
    }
}
