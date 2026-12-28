package com.zenkit.documents.ui

import com.zenkit.documents.domain.CategoryFilter
import com.zenkit.documents.domain.DocumentEntry
import com.zenkit.documents.domain.DocumentIndex
import com.zenkit.documents.domain.DocumentRepository
import com.zenkit.documents.domain.FontSizeSpec
import com.zenkit.documents.domain.ReaderSettings
import com.zenkit.documents.domain.RecentEntry
import com.zenkit.documents.domain.RecentStore
import com.zenkit.documents.domain.SettingsStore
import com.zenkit.documents.domain.SortOrder
import com.zenkit.documents.domain.TextLoadResult
import com.zenkit.documents.domain.ThemeMode
import com.zenkit.documents.domain.UnsupportedReason
import com.zenkit.documents.domain.ViewMode
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

class DocumentsViewModelTest {

    private class FakeRepository : DocumentRepository {
        var granted = true
        var root = "/storage/emulated/0"
        var index = DocumentIndex(emptyList(), truncated = false, visitedCount = 0)
        var scanError: Exception? = null
        var scanCalls = 0
        val existing = mutableSetOf<String>()

        fun publish(docs: List<DocumentEntry>, truncated: Boolean = false) {
            index = DocumentIndex(docs, truncated, docs.size)
            existing.clear()
            existing += docs.map { it.path }
        }

        override fun hasAccess(): Boolean = granted

        override fun storageRoot(): String = root

        override suspend fun scan(isCancelled: () -> Boolean): DocumentIndex {
            scanCalls++
            scanError?.let { throw it }
            return index
        }

        override fun readTextDocument(path: String): TextLoadResult =
            TextLoadResult.Failure(UnsupportedReason.READ_FAILED)

        override fun readWordDocument(path: String): TextLoadResult =
            TextLoadResult.Failure(UnsupportedReason.READ_FAILED)

        override fun readPdfTextPages(path: String): List<String> = emptyList()

        override fun exists(path: String): Boolean = path in existing
    }

    private class FakeRecentStore(initial: List<RecentEntry> = emptyList()) : RecentStore {
        var stored: List<RecentEntry> = initial
        var saveCalls = 0

        override fun load(): List<RecentEntry> = stored

        override fun save(entries: List<RecentEntry>) {
            stored = entries
            saveCalls++
        }
    }

    private class FakeSettingsStore(initial: ReaderSettings = ReaderSettings()) : SettingsStore {
        var stored: ReaderSettings = initial
        var saveCalls = 0

        override fun load(): ReaderSettings = stored

        override fun save(settings: ReaderSettings) {
            stored = settings
            saveCalls++
        }
    }

    private fun doc(name: String, size: Long = 100, modifiedAt: Long = 0, dir: String = "") =
        DocumentEntry(
            path = "/storage/emulated/0/${if (dir.isEmpty()) "" else "$dir/"}$name",
            name = name,
            size = size,
            modifiedAt = modifiedAt,
        )

    private fun newViewModel(
        repository: FakeRepository = FakeRepository(),
        recents: FakeRecentStore = FakeRecentStore(),
        settings: FakeSettingsStore = FakeSettingsStore(),
        now: () -> Long = { 1_000L },
    ): DocumentsViewModel = DocumentsViewModel(
        repository = repository,
        recentStore = recents,
        settingsStore = settings,
        io = Dispatchers.Unconfined,
        scope = CoroutineScope(Dispatchers.Unconfined),
        now = now,
    )

    // ---------- 初始化、权限与扫描 ----------

    @Test
    fun initLoadsSettingsAndShowsStoredRecentsAsPlaceholders() {
        val repository = FakeRepository()
        val recents = FakeRecentStore(listOf(RecentEntry("/storage/emulated/0/docs/report.pdf", 5_000L)))
        val settings = FakeSettingsStore(
            ReaderSettings(
                fontSizeSp = 22,
                themeMode = ThemeMode.DARK,
                viewMode = ViewMode.GRID,
                sortOrder = SortOrder.NAME_ASC,
                filter = CategoryFilter.PDF,
            ),
        )
        val vm = newViewModel(repository = repository, recents = recents, settings = settings)

        val state = vm.state.value
        assertEquals(22, state.fontSizeSp)
        assertEquals(ThemeMode.DARK, state.themeMode)
        assertEquals(ViewMode.GRID, state.viewMode)
        assertEquals(SortOrder.NAME_ASC, state.sortOrder)
        assertEquals(CategoryFilter.PDF, state.filter)
        assertFalse(state.hasAccess)
        assertEquals("/storage/emulated/0", state.storageRoot)
        // 扫描完成前先用路径兜底展示最近记录，不删除存储中的记录
        assertEquals(1, state.recentDocs.size)
        assertEquals("report.pdf", state.recentDocs.first().entry.name)
        assertEquals(5_000L, state.recentDocs.first().openedAt)
        assertEquals(0, recents.saveCalls)
        assertEquals(0, repository.scanCalls)
    }

    @Test
    fun noAccessDoesNotScan() {
        val repository = FakeRepository().apply { granted = false }
        val vm = newViewModel(repository = repository)

        vm.refreshAccess()
        vm.refresh()

        assertFalse(vm.state.value.hasAccess)
        assertFalse(vm.state.value.indexReady)
        assertEquals(0, repository.scanCalls)
    }

    @Test
    fun accessGrantedScansAndDerivesVisibleAndCounts() {
        val repository = FakeRepository()
        repository.publish(
            listOf(
                doc("b.pdf", modifiedAt = 100),
                doc("A.md", modifiedAt = 300),
                doc("c.txt", modifiedAt = 200),
            ),
        )
        val recents = FakeRecentStore(listOf(RecentEntry("/storage/emulated/0/A.md", 1L)))
        val vm = newViewModel(repository = repository, recents = recents)

        vm.refreshAccess()

        val state = vm.state.value
        assertTrue(state.hasAccess)
        assertTrue(state.indexReady)
        assertFalse(state.scanning)
        assertEquals(1, repository.scanCalls)
        assertEquals(listOf("A.md", "c.txt", "b.pdf"), state.visible.map { it.name })
        assertEquals(3, state.counts[CategoryFilter.ALL])
        assertEquals(1, state.counts[CategoryFilter.PDF])
        assertEquals(1, state.counts[CategoryFilter.MARKDOWN])
        // 扫描完成后最近记录换成索引里的完整元数据（大小不再是占位 0）
        assertEquals(100L, state.recentDocs.single().entry.size)
        assertEquals(300L, state.recentDocs.single().entry.modifiedAt)
    }

    @Test
    fun rescanKeepsTruncatedFlag() {
        val repository = FakeRepository()
        repository.publish(listOf(doc("a.pdf")), truncated = true)
        val vm = newViewModel(repository = repository)

        vm.refreshAccess()

        assertTrue(vm.state.value.truncated)
        assertEquals(1, vm.state.value.documents.size)
    }

    @Test
    fun scanFailureReportsMessageAndRetryCanSucceed() {
        val repository = FakeRepository()
        repository.scanError = IOException("boom")
        val vm = newViewModel(repository = repository)

        vm.refreshAccess()
        assertEquals(DocumentsViewModel.MSG_SCAN_FAILED, vm.state.value.message)
        assertFalse(vm.state.value.scanning)
        assertFalse(vm.state.value.indexReady)
        vm.consumeMessage()
        assertNull(vm.state.value.message)

        repository.scanError = null
        repository.publish(listOf(doc("a.txt")))
        vm.refresh()

        assertEquals(2, repository.scanCalls)
        assertTrue(vm.state.value.indexReady)
        assertEquals(listOf("a.txt"), vm.state.value.visible.map { it.name })
        assertNull(vm.state.value.message)
    }

    @Test
    fun onResumeReusesValidIndexAndRefreshForcesRescan() {
        val repository = FakeRepository()
        repository.publish(listOf(doc("a.pdf")))
        val vm = newViewModel(repository = repository)

        vm.refreshAccess()
        vm.onResume()
        assertEquals(1, repository.scanCalls)

        repository.publish(listOf(doc("a.pdf"), doc("b.txt")))
        vm.refresh()
        assertEquals(2, repository.scanCalls)
        assertEquals(2, vm.state.value.documents.size)
    }

    @Test
    fun losingAccessStopsAndRegainingRescans() {
        val repository = FakeRepository()
        repository.publish(listOf(doc("a.pdf")))
        val vm = newViewModel(repository = repository)

        vm.refreshAccess()
        assertEquals(1, repository.scanCalls)

        repository.granted = false
        vm.refreshAccess()
        assertFalse(vm.state.value.hasAccess)
        assertFalse(vm.state.value.scanning)

        repository.granted = true
        vm.refreshAccess()
        assertEquals(2, repository.scanCalls)
        assertTrue(vm.state.value.hasAccess)
        assertTrue(vm.state.value.indexReady)
    }

    // ---------- 搜索、筛选、排序、视图 ----------

    @Test
    fun queryFilterAndSortDriveVisibleList() {
        val repository = FakeRepository()
        repository.publish(
            listOf(
                doc("b.pdf", size = 300, modifiedAt = 100),
                doc("A.md", size = 100, modifiedAt = 300),
                doc("c.txt", size = 200, modifiedAt = 200),
            ),
        )
        val settings = FakeSettingsStore()
        val vm = newViewModel(repository = repository, settings = settings)
        vm.refreshAccess()

        vm.onQueryChange("c")
        assertEquals(listOf("c.txt"), vm.state.value.visible.map { it.name })
        // 搜索只缩小可见列表，不改全量文档与分类计数
        assertEquals(3, vm.state.value.documents.size)
        assertEquals(3, vm.state.value.counts[CategoryFilter.ALL])

        vm.clearQuery()
        assertEquals(3, vm.state.value.visible.size)

        vm.setFilter(CategoryFilter.PDF)
        assertEquals(listOf("b.pdf"), vm.state.value.visible.map { it.name })
        assertEquals(CategoryFilter.PDF, settings.stored.filter)

        // 筛选与搜索叠加
        vm.onQueryChange("zzz")
        assertTrue(vm.state.value.visible.isEmpty())
        vm.clearQuery()

        vm.setFilter(CategoryFilter.ALL)
        assertEquals(3, vm.state.value.visible.size)

        vm.setSortOrder(SortOrder.SIZE_DESC)
        assertEquals(listOf("b.pdf", "c.txt", "A.md"), vm.state.value.visible.map { it.name })
        assertEquals(SortOrder.SIZE_DESC, settings.stored.sortOrder)

        vm.setSortOrder(SortOrder.NAME_ASC)
        assertEquals(listOf("A.md", "b.pdf", "c.txt"), vm.state.value.visible.map { it.name })
        assertEquals(SortOrder.NAME_ASC, settings.stored.sortOrder)
    }

    @Test
    fun settingSameFilterOrSortSkipsSave() {
        val settings = FakeSettingsStore()
        val vm = newViewModel(settings = settings)

        vm.setFilter(CategoryFilter.ALL)
        vm.setSortOrder(SortOrder.MODIFIED_DESC)
        vm.setViewMode(ViewMode.LIST)
        vm.setThemeMode(ThemeMode.SYSTEM)

        assertEquals(0, settings.saveCalls)
    }

    @Test
    fun viewModeTogglePersistsSelection() {
        val settings = FakeSettingsStore()
        val vm = newViewModel(settings = settings)

        vm.toggleViewMode()
        assertEquals(ViewMode.GRID, vm.state.value.viewMode)
        assertEquals(ViewMode.GRID, settings.stored.viewMode)

        vm.setViewMode(ViewMode.LIST)
        assertEquals(ViewMode.LIST, vm.state.value.viewMode)
        assertEquals(ViewMode.LIST, settings.stored.viewMode)
        assertEquals(2, settings.saveCalls)
    }

    @Test
    fun themeModePersists() {
        val settings = FakeSettingsStore()
        val vm = newViewModel(settings = settings)

        vm.setThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, vm.state.value.themeMode)
        assertEquals(ThemeMode.DARK, settings.stored.themeMode)

        vm.setThemeMode(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, settings.stored.themeMode)
    }

    // ---------- 字号 ----------

    @Test
    fun fontSizeClampsAtBoundsAndSkipsSaveAtLimit() {
        val settings = FakeSettingsStore()
        val vm = newViewModel(settings = settings)

        vm.increaseFontSize()
        assertEquals(18, vm.state.value.fontSizeSp)
        assertEquals(18, settings.stored.fontSizeSp)
        assertEquals(1, settings.saveCalls)

        repeat(20) { vm.increaseFontSize() }
        assertEquals(FontSizeSpec.MAX, vm.state.value.fontSizeSp)
        val savesAtMax = settings.saveCalls

        // 已在最大值，再增不保存
        vm.increaseFontSize()
        assertEquals(savesAtMax, settings.saveCalls)

        repeat(20) { vm.decreaseFontSize() }
        assertEquals(FontSizeSpec.MIN, vm.state.value.fontSizeSp)
        val savesAtMin = settings.saveCalls

        vm.decreaseFontSize()
        assertEquals(savesAtMin, settings.saveCalls)
    }

    // ---------- 打开文档、最近记录与路由 ----------

    @Test
    fun openDocumentRecordsRecentAndRoutesByKind() {
        val repository = FakeRepository()
        val pdf = doc("a.pdf")
        val txt = doc("b.txt")
        val md = doc("c.md")
        val docx = doc("d.docx")
        val other = doc("e.xlsx")
        repository.publish(listOf(pdf, txt, md, docx, other))
        val recents = FakeRecentStore()
        val vm = newViewModel(repository = repository, recents = recents, now = { 777L })
        vm.refreshAccess()

        vm.openDocument(txt)
        assertEquals(Route.Reader(txt.path), vm.state.value.route)
        assertEquals(listOf(RecentEntry(txt.path, 777L)), recents.stored)
        assertEquals(listOf(txt.path), vm.state.value.recentDocs.map { it.entry.path })

        vm.openDocument(pdf)
        assertEquals(Route.PdfReader(pdf.path), vm.state.value.route)
        assertEquals(listOf(pdf.path, txt.path), vm.state.value.recents.map { it.path })

        vm.openDocument(md)
        assertEquals(Route.Reader(md.path), vm.state.value.route)
        vm.openDocument(docx)
        assertEquals(Route.Reader(docx.path), vm.state.value.route)
        vm.openDocument(other)
        assertEquals(Route.Reader(other.path), vm.state.value.route)

        // 重复打开同一文件只置顶，不产生重复记录
        vm.openDocument(txt)
        assertEquals(listOf(txt.path, other.path, docx.path, md.path, pdf.path), vm.state.value.recents.map { it.path })
        assertEquals(5, vm.state.value.recents.size)

        vm.back()
        assertEquals(Route.Home, vm.state.value.route)
    }

    @Test
    fun recentListRespectsLimitOnOpen() {
        val repository = FakeRepository()
        val docs = (1..15).map { doc("doc$it.txt") }
        repository.publish(docs)
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        docs.forEach { vm.openDocument(it) }

        assertEquals(12, vm.state.value.recents.size)
        assertEquals("doc15.txt", vm.state.value.recentDocs.first().entry.name)
        assertEquals("doc4.txt", vm.state.value.recentDocs.last().entry.name)
    }

    @Test
    fun openMissingDocumentShowsMessageAndPrunesRecent() {
        val repository = FakeRepository()
        val kept = doc("kept.txt")
        val gone = doc("gone.pdf")
        repository.publish(listOf(kept, gone))
        val recents = FakeRecentStore()
        val vm = newViewModel(repository = repository, recents = recents)
        vm.refreshAccess()
        vm.openDocument(gone)
        vm.back()

        // 文件在打开前被删除：索引里还留着旧条目
        repository.existing.remove(gone.path)
        vm.openDocument(gone)

        assertEquals("文件已不存在：gone.pdf", vm.state.value.message)
        assertEquals(Route.Home, vm.state.value.route)
        assertTrue(vm.state.value.recents.isEmpty())
        assertTrue(recents.stored.isEmpty())
        vm.consumeMessage()
        assertNull(vm.state.value.message)
    }

    @Test
    fun openRecentResolvesIndexEntryInsteadOfPlaceholder() {
        val repository = FakeRepository()
        val real = doc("report.pdf", size = 2048, modifiedAt = 99)
        repository.publish(listOf(real))
        val recents = FakeRecentStore(listOf(RecentEntry(real.path, 5L)))
        val vm = newViewModel(repository = repository, recents = recents, now = { 900L })
        // 扫描前：占位条目（size 为 0）
        vm.refreshAccess()

        vm.openRecent(vm.state.value.recentDocs.single())

        assertEquals(Route.PdfReader(real.path), vm.state.value.route)
        assertEquals(RecentEntry(real.path, 900L), recents.stored.single())
        val shown = vm.state.value.recentDocs.single().entry
        assertEquals(2048L, shown.size)
        assertEquals(99L, shown.modifiedAt)
    }

    @Test
    fun scanPrunesMissingRecentsAndKeepsUnindexedExistingOnes() {
        val repository = FakeRepository()
        val indexed = doc("in-index.txt")
        val unindexed = "/storage/emulated/0/Android/data/kept.txt"
        val missing = "/storage/emulated/0/deleted.txt"
        repository.publish(listOf(indexed))
        repository.existing += unindexed
        val recents = FakeRecentStore(
            listOf(
                RecentEntry(missing, 3L),
                RecentEntry(unindexed, 2L),
                RecentEntry(indexed.path, 1L),
            ),
        )
        val vm = newViewModel(repository = repository, recents = recents)

        // 未扫描前不删记录
        assertEquals(3, vm.state.value.recentDocs.size)

        vm.refreshAccess()

        assertEquals(listOf(unindexed, indexed.path), vm.state.value.recents.map { it.path })
        assertEquals(listOf(unindexed, indexed.path), recents.stored.map { it.path })
        val docs = vm.state.value.recentDocs
        assertEquals(2, docs.size)
        // 索引外的磁盘文件用占位元数据保留
        assertEquals("kept.txt", docs.first().entry.name)
        assertEquals(0L, docs.first().entry.size)
        assertEquals(2L, docs.first().openedAt)
    }

    @Test
    fun refreshRecentDocsDoesNotResaveWhenNothingPruned() {
        val repository = FakeRepository()
        val indexed = doc("in-index.txt")
        repository.publish(listOf(indexed))
        val recents = FakeRecentStore(listOf(RecentEntry(indexed.path, 1L)))
        val vm = newViewModel(repository = repository, recents = recents)

        vm.refreshAccess()

        assertEquals(1, vm.state.value.recentDocs.size)
        assertEquals(0, recents.saveCalls)
    }

    // ---------- 信息面板与提示 ----------

    @Test
    fun infoEntryCanBeShownAndDismissed() {
        val entry = doc("a.pdf")
        val vm = newViewModel()

        assertNull(vm.state.value.infoEntry)
        vm.showInfo(entry)
        assertEquals(entry, vm.state.value.infoEntry)
        vm.dismissInfo()
        assertNull(vm.state.value.infoEntry)
    }

    @Test
    fun backOnHomeIsNoOp() {
        val vm = newViewModel()
        vm.back()
        assertEquals(Route.Home, vm.state.value.route)
    }
}
