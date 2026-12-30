package com.zenkit.documents.ui

import com.zenkit.documents.domain.CategoryFilter
import com.zenkit.documents.domain.DocumentEntry
import com.zenkit.documents.domain.DocumentIndex
import com.zenkit.documents.domain.DocumentKind
import com.zenkit.documents.domain.DocumentRepository
import com.zenkit.documents.domain.FontSizeSpec
import com.zenkit.documents.domain.FullTextIndexStore
import com.zenkit.documents.domain.InMemoryFullTextIndexStore
import com.zenkit.documents.domain.MdBlock
import com.zenkit.documents.domain.MdInline
import com.zenkit.documents.domain.PdfOutlineItem
import com.zenkit.documents.domain.ReaderSettings
import com.zenkit.documents.domain.ReadingPosition
import com.zenkit.documents.domain.ReadingPositionStore
import com.zenkit.documents.domain.RecentEntry
import com.zenkit.documents.domain.RecentStore
import com.zenkit.documents.domain.SettingsStore
import com.zenkit.documents.domain.SortOrder
import com.zenkit.documents.domain.TextEncoding
import com.zenkit.documents.domain.TextLoadResult
import com.zenkit.documents.domain.ThemeMode
import com.zenkit.documents.domain.ThumbnailLoader
import com.zenkit.documents.domain.UnsupportedReason
import com.zenkit.documents.domain.ViewMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DocumentsViewModelTest {

    private class FakeRepository : DocumentRepository {
        var granted = true
        var root = "/storage/emulated/0"
        var index = DocumentIndex(emptyList(), truncated = false, visitedCount = 0)
        var scanError: Exception? = null
        var scanCalls = 0
        val existing = mutableSetOf<String>()
        var textResult: TextLoadResult = TextLoadResult.Failure(UnsupportedReason.READ_FAILED)

        /** 指定编码时的返回结果；为 null 时回退到 textResult */
        var forcedTextResult: TextLoadResult? = null
        val textEncodings = mutableListOf<TextEncoding?>()
        var wordResult: TextLoadResult = TextLoadResult.Failure(UnsupportedReason.READ_FAILED)
        var rtfResult: TextLoadResult = TextLoadResult.Failure(UnsupportedReason.READ_FAILED)
        var officeResult: TextLoadResult = TextLoadResult.Failure(UnsupportedReason.READ_FAILED)
        var textError: Exception? = null
        var textCalls = 0
        var wordCalls = 0
        var rtfCalls = 0
        var officeCalls = 0
        var pdfPages: List<String> = emptyList()
        var pdfError: Exception? = null
        var pdfCalls = 0
        var pdfOutline: List<PdfOutlineItem> = emptyList()
        var outlineError: Exception? = null
        var outlineCalls = 0
        val searchTexts = mutableMapOf<String, String>()
        var searchTextCalls = 0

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

        override fun readTextDocument(path: String, encoding: TextEncoding?): TextLoadResult {
            textCalls++
            textEncodings += encoding
            textError?.let { throw it }
            return if (encoding != null) forcedTextResult ?: textResult else textResult
        }

        override fun readWordDocument(path: String): TextLoadResult {
            wordCalls++
            return wordResult
        }

        override fun readRtfDocument(path: String): TextLoadResult {
            rtfCalls++
            return rtfResult
        }

        override fun readOfficeDocument(path: String): TextLoadResult {
            officeCalls++
            return officeResult
        }

        override fun readPdfTextPages(path: String): List<String> {
            pdfCalls++
            pdfError?.let { throw it }
            return pdfPages
        }

        override fun readPdfOutline(path: String): List<PdfOutlineItem> {
            outlineCalls++
            outlineError?.let { throw it }
            return pdfOutline
        }

        override fun readSearchableText(path: String): String {
            searchTextCalls++
            return searchTexts[path].orEmpty()
        }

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

    private class FakePositionStore(initial: List<ReadingPosition> = emptyList()) : ReadingPositionStore {
        var stored: List<ReadingPosition> = initial
        var saveCalls = 0

        override fun load(): List<ReadingPosition> = stored

        override fun save(positions: List<ReadingPosition>) {
            stored = positions
            saveCalls++
        }
    }

    private class FakeThumbnailLoader : ThumbnailLoader {
        var result: String? = "/cache/thumbs/default.png"
        var error: Exception? = null
        val prepared = mutableListOf<DocumentEntry>()

        override suspend fun prepare(entry: DocumentEntry): String? {
            prepared += entry
            error?.let { throw it }
            return result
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
        positions: FakePositionStore = FakePositionStore(),
        now: () -> Long = { 1_000L },
        thumbnails: FakeThumbnailLoader = FakeThumbnailLoader(),
        fullTextStore: FullTextIndexStore = InMemoryFullTextIndexStore(),
    ): DocumentsViewModel = DocumentsViewModel(
        repository = repository,
        recentStore = recents,
        settingsStore = settings,
        positionStore = positions,
        io = Dispatchers.Unconfined,
        scope = CoroutineScope(Dispatchers.Unconfined),
        now = now,
        searchDebounceMs = 0L,
        thumbnailLoader = thumbnails,
        fullTextStore = fullTextStore,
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
    fun recentOutOfIndexGetsRealFileStats() {
        val file = java.nio.file.Files.createTempFile("documents-recent", ".txt").toFile()
        try {
            file.writeBytes(ByteArray(128) { 2 })
            val repository = FakeRepository()
            repository.publish(emptyList())
            repository.existing += file.absolutePath
            val recents = FakeRecentStore(listOf(RecentEntry(file.absolutePath, 9_000L)))
            val vm = newViewModel(repository = repository, recents = recents)

            vm.refreshAccess()

            val entry = vm.state.value.recentDocs.single().entry
            assertEquals(file.name, entry.name)
            assertEquals(128L, entry.size)
            assertTrue(entry.modifiedAt > 0L)
        } finally {
            file.delete()
        }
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
    fun toggleSortDirectionReversesVisibleAndPersists() {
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

        assertEquals(listOf("A.md", "c.txt", "b.pdf"), vm.state.value.visible.map { it.name })
        assertFalse(vm.state.value.sortReversed)

        vm.toggleSortDirection()
        assertTrue(vm.state.value.sortReversed)
        assertEquals(listOf("b.pdf", "c.txt", "A.md"), vm.state.value.visible.map { it.name })
        assertTrue(settings.stored.sortReversed)

        // 倒序开关对其它排序方式同样生效，切换排序方式时保持
        vm.setSortOrder(SortOrder.TYPE_ASC)
        assertEquals(listOf("A.md", "c.txt", "b.pdf"), vm.state.value.visible.map { it.name })
        assertTrue(vm.state.value.sortReversed)

        vm.toggleSortDirection()
        assertFalse(vm.state.value.sortReversed)
        assertEquals(listOf("b.pdf", "c.txt", "A.md"), vm.state.value.visible.map { it.name })
        assertFalse(settings.stored.sortReversed)

        // 启动时从设置恢复倒序偏好
        val restored = newViewModel(
            repository = FakeRepository(),
            settings = FakeSettingsStore(ReaderSettings(sortReversed = true)),
        )
        assertTrue(restored.state.value.sortReversed)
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

    // ---------- 文本 / Markdown / Word 阅读器 ----------

    @Test
    fun openTextDocumentLoadsDecodedTextIntoReader() {
        val repository = FakeRepository()
        val entry = doc("notes.txt")
        repository.publish(listOf(entry))
        repository.textResult = TextLoadResult.Success("你好，文档", TextEncoding.UTF_8, truncated = true)
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        vm.openDocument(entry)

        val reader = vm.state.value.reader
        assertTrue(reader != null)
        assertEquals(entry.path, reader.path)
        assertEquals("notes.txt", reader.title)
        assertEquals(DocumentKind.TEXT, reader.kind)
        assertFalse(reader.loading)
        val content = reader.content as ReaderContent.Text
        assertEquals("你好，文档", content.text)
        assertEquals(TextEncoding.UTF_8.displayName, content.encodingName)
        assertTrue(content.truncated)
        assertEquals(1, repository.textCalls)
        assertEquals(0, repository.wordCalls)
    }

    @Test
    fun openMarkdownDocumentParsesBlocksWithEncoding() {
        val repository = FakeRepository()
        val entry = doc("readme.md")
        repository.publish(listOf(entry))
        repository.textResult = TextLoadResult.Success(
            "# 标题\n\n正文 **加粗**",
            TextEncoding.GB18030,
            truncated = false,
        )
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        vm.openDocument(entry)

        val reader = vm.state.value.reader!!
        assertEquals(DocumentKind.MARKDOWN, reader.kind)
        assertFalse(reader.loading)
        val content = reader.content as ReaderContent.Markdown
        assertEquals(TextEncoding.GB18030.displayName, content.encodingName)
        assertFalse(content.truncated)
        assertEquals(2, content.blocks.size)
        assertTrue(content.blocks[0] is MdBlock.Heading)
        assertEquals(1, (content.blocks[0] as MdBlock.Heading).level)
        assertTrue(content.blocks[1] is MdBlock.Paragraph)
    }

    @Test
    fun setEncodingOverrideReloadsTextAndMarkdownWithSelectedEncoding() {
        val repository = FakeRepository()
        val md = doc("note.md")
        val txt = doc("note.txt")
        repository.publish(listOf(md, txt))
        repository.textResult = TextLoadResult.Success("# 乱码", TextEncoding.UTF_8, truncated = false)
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        vm.openDocument(md)
        assertEquals(listOf<TextEncoding?>(null), repository.textEncodings)
        assertEquals(
            TextEncoding.UTF_8.displayName,
            (vm.state.value.reader!!.content as ReaderContent.Markdown).encodingName,
        )

        repository.forcedTextResult = TextLoadResult.Success("# 正确", TextEncoding.GB18030, truncated = false)
        vm.setEncodingOverride(TextEncoding.GB18030)

        val reader = vm.state.value.reader!!
        assertFalse(reader.loading)
        assertEquals(TextEncoding.GB18030, reader.encodingOverride)
        val content = reader.content as ReaderContent.Markdown
        assertEquals(TextEncoding.GB18030.displayName, content.encodingName)
        assertEquals(MdBlock.Heading(1, listOf(MdInline.Text("正确"))), content.blocks.single())
        assertEquals(listOf(null, TextEncoding.GB18030), repository.textEncodings)

        // 重复选择同一编码不重新读取
        vm.setEncodingOverride(TextEncoding.GB18030)
        assertEquals(2, repository.textCalls)

        // 恢复自动识别
        vm.setEncodingOverride(null)
        val auto = vm.state.value.reader!!
        assertNull(auto.encodingOverride)
        assertEquals(TextEncoding.UTF_8.displayName, (auto.content as ReaderContent.Markdown).encodingName)
        assertEquals(listOf(null, TextEncoding.GB18030, null), repository.textEncodings)

        // 纯文本同样生效
        repository.forcedTextResult = TextLoadResult.Success("解码文本", TextEncoding.UTF_16_LE, truncated = false)
        vm.openDocument(txt)
        vm.setEncodingOverride(TextEncoding.UTF_16_LE)
        val textReader = vm.state.value.reader!!
        assertEquals(TextEncoding.UTF_16_LE, textReader.encodingOverride)
        val text = textReader.content as ReaderContent.Text
        assertEquals("解码文本", text.text)
        assertEquals(TextEncoding.UTF_16_LE.displayName, text.encodingName)
    }

    @Test
    fun setEncodingOverrideIgnoresDocxAndReopenResetsOverride() {
        val repository = FakeRepository()
        val docx = doc("report.docx")
        val txt = doc("notes.txt")
        repository.publish(listOf(docx, txt))
        repository.textResult = TextLoadResult.Success("正文", TextEncoding.UTF_8, truncated = false)
        repository.wordResult = TextLoadResult.Success("Word 内容", encoding = null, truncated = false)
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        vm.openDocument(docx)
        vm.setEncodingOverride(TextEncoding.GB18030)
        assertNull(vm.state.value.reader!!.encodingOverride)
        assertEquals(0, repository.textCalls)
        assertEquals(1, repository.wordCalls)

        vm.back()
        vm.openDocument(txt)
        vm.setEncodingOverride(TextEncoding.GB18030)
        assertEquals(TextEncoding.GB18030, vm.state.value.reader!!.encodingOverride)
        vm.back()
        vm.openDocument(txt)
        assertNull(vm.state.value.reader!!.encodingOverride)
        assertEquals(listOf(null, TextEncoding.GB18030, null), repository.textEncodings)
    }

    @Test
    fun openDocxExtractsPlainTextViaWordReader() {
        val repository = FakeRepository()
        val entry = doc("report.docx")
        repository.publish(listOf(entry))
        repository.wordResult = TextLoadResult.Success("Word 内容\n第二段", encoding = null, truncated = false)
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        vm.openDocument(entry)

        val reader = vm.state.value.reader!!
        assertEquals(DocumentKind.WORD, reader.kind)
        val content = reader.content as ReaderContent.Text
        assertEquals("Word 内容\n第二段", content.text)
        assertNull(content.encodingName)
        assertFalse(content.truncated)
        assertEquals(1, repository.wordCalls)
        assertEquals(0, repository.textCalls)
    }

    @Test
    fun openRtfExtractsPlainTextViaRtfReader() {
        val repository = FakeRepository()
        val entry = doc("note.rtf")
        repository.publish(listOf(entry))
        repository.rtfResult = TextLoadResult.Success("RTF 正文\n第二段", encoding = null, truncated = true)
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        vm.openDocument(entry)

        val reader = vm.state.value.reader!!
        assertEquals(DocumentKind.WORD, reader.kind)
        val content = reader.content as ReaderContent.Text
        assertEquals("RTF 正文\n第二段", content.text)
        assertNull(content.encodingName)
        assertTrue(content.truncated)
        assertEquals(1, repository.rtfCalls)
        assertEquals(0, repository.wordCalls)
        assertEquals(0, repository.textCalls)
    }

    @Test
    fun openLegacyWordFormatsReportLegacyDocWithoutReading() {
        val repository = FakeRepository()
        val legacy = listOf(doc("old.doc"), doc("w.wps"))
        repository.publish(legacy)
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        legacy.forEach { entry ->
            vm.openDocument(entry)
            val reader = vm.state.value.reader!!
            assertEquals(DocumentKind.WORD, reader.kind)
            assertFalse(reader.loading)
            assertEquals(
                ReaderContent.Unsupported(UnsupportedReason.LEGACY_DOC),
                reader.content,
            )
            vm.back()
        }
        assertEquals(0, repository.wordCalls)
        assertEquals(0, repository.rtfCalls)
        assertEquals(0, repository.textCalls)
    }

    @Test
    fun openXlsxExtractsTextViaOfficeReader() {
        val repository = FakeRepository()
        val entry = doc("sheet.xlsx")
        repository.publish(listOf(entry))
        repository.officeResult = TextLoadResult.Success("[Sheet1]\n姓名\t分数\n张三\t90", encoding = null, truncated = false)
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        vm.openDocument(entry)

        val reader = vm.state.value.reader!!
        assertEquals(DocumentKind.OTHER, reader.kind)
        val content = reader.content as ReaderContent.Text
        assertEquals("[Sheet1]\n姓名\t分数\n张三\t90", content.text)
        assertNull(content.encodingName)
        assertEquals(1, repository.officeCalls)
        assertEquals(0, repository.textCalls)
    }

    @Test
    fun openOtherFormatReportsUnsupportedWithoutReading() {
        val repository = FakeRepository()
        val entry = doc("legacy.xls")
        repository.publish(listOf(entry))
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        vm.openDocument(entry)

        val reader = vm.state.value.reader!!
        assertEquals(DocumentKind.OTHER, reader.kind)
        assertEquals(ReaderContent.Unsupported(UnsupportedReason.UNSUPPORTED_FORMAT), reader.content)
        assertEquals(0, repository.textCalls)
        assertEquals(0, repository.wordCalls)
        assertEquals(0, repository.officeCalls)
    }

    @Test
    fun readFailureAndExceptionSurfaceAsUnsupported() {
        val repository = FakeRepository()
        val big = doc("big.txt")
        val broken = doc("broken.md")
        repository.publish(listOf(big, broken))
        repository.textResult = TextLoadResult.Failure(UnsupportedReason.TOO_LARGE)
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        vm.openDocument(big)
        assertEquals(
            ReaderContent.Unsupported(UnsupportedReason.TOO_LARGE),
            vm.state.value.reader?.content,
        )

        vm.back()
        repository.textError = IllegalStateException("bad bytes")
        vm.openDocument(broken)
        val reader = vm.state.value.reader!!
        assertFalse(reader.loading)
        assertEquals(ReaderContent.Unsupported(UnsupportedReason.READ_FAILED), reader.content)
    }

    @Test
    fun openingPdfClearsTextReaderAndBackClearsReader() {
        val repository = FakeRepository()
        val pdf = doc("a.pdf")
        val txt = doc("b.txt")
        repository.publish(listOf(pdf, txt))
        repository.textResult = TextLoadResult.Success("内容", TextEncoding.UTF_8, truncated = false)
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        vm.openDocument(txt)
        assertEquals(Route.Reader(txt.path), vm.state.value.route)
        assertTrue(vm.state.value.reader != null)

        vm.back()
        assertEquals(Route.Home, vm.state.value.route)
        assertNull(vm.state.value.reader)

        vm.openDocument(pdf)
        assertEquals(Route.PdfReader(pdf.path), vm.state.value.route)
        assertNull(vm.state.value.reader)
        assertEquals(pdf.path, vm.state.value.pdfSearch?.path)

        vm.back()
        assertNull(vm.state.value.pdfSearch)

        vm.openDocument(txt)
        assertNull(vm.state.value.pdfSearch)
    }

    // ---------- PDF 页面搜索 ----------

    @Test
    fun openPdfInitializesSearchState() {
        val repository = FakeRepository()
        val pdf = doc("manual.pdf")
        repository.publish(listOf(pdf))
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        vm.openDocument(pdf)

        val search = vm.state.value.pdfSearch!!
        assertEquals(pdf.path, search.path)
        assertEquals("", search.query)
        assertFalse(search.searching)
        assertFalse(search.performed)
        assertTrue(search.hits.isEmpty())
        assertFalse(search.noTextLayer)
    }

    @Test
    fun pdfSearchFindsHitsAndCachesExtractedPages() {
        val repository = FakeRepository()
        val pdf = doc("manual.pdf")
        repository.publish(listOf(pdf))
        repository.pdfPages = listOf("Hello World", "Nothing here", "hello again", "Another page")
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()
        vm.openDocument(pdf)

        vm.onPdfQueryChange("hello")

        val first = vm.state.value.pdfSearch!!
        assertEquals("hello", first.query)
        assertFalse(first.searching)
        assertTrue(first.performed)
        assertFalse(first.noTextLayer)
        assertEquals(listOf(0, 2), first.hits.map { it.pageIndex })
        assertTrue(first.hits.first().snippet.contains("Hello"))
        assertEquals(1, repository.pdfCalls)

        // 再次搜索复用已提取的页面文本，不重复解析
        vm.onPdfQueryChange("again")
        val second = vm.state.value.pdfSearch!!
        assertEquals(listOf(2), second.hits.map { it.pageIndex })
        assertEquals(1, repository.pdfCalls)
    }

    @Test
    fun pdfSearchReportsNoHitsWithoutNoTextLayer() {
        val repository = FakeRepository()
        val pdf = doc("manual.pdf")
        repository.publish(listOf(pdf))
        repository.pdfPages = listOf("alpha", "beta")
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()
        vm.openDocument(pdf)

        vm.onPdfQueryChange("zzz")

        val search = vm.state.value.pdfSearch!!
        assertTrue(search.performed)
        assertFalse(search.searching)
        assertTrue(search.hits.isEmpty())
        assertFalse(search.noTextLayer)
    }

    @Test
    fun pdfWithoutTextLayerIsReported() {
        val repository = FakeRepository()
        val pdf = doc("scan.pdf")
        repository.publish(listOf(pdf))
        repository.pdfPages = listOf("", "   ")
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()
        vm.openDocument(pdf)

        vm.onPdfQueryChange("合同")

        val search = vm.state.value.pdfSearch!!
        assertTrue(search.performed)
        assertTrue(search.hits.isEmpty())
        assertTrue(search.noTextLayer)
    }

    @Test
    fun pdfSearchExceptionIsTreatedAsNoTextLayer() {
        val repository = FakeRepository()
        val pdf = doc("broken.pdf")
        repository.publish(listOf(pdf))
        repository.pdfError = IllegalStateException("cannot parse")
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()
        vm.openDocument(pdf)

        vm.onPdfQueryChange("hello")

        val search = vm.state.value.pdfSearch!!
        assertTrue(search.performed)
        assertFalse(search.searching)
        assertTrue(search.hits.isEmpty())
        assertTrue(search.noTextLayer)
    }

    @Test
    fun clearingPdfQueryResetsSearchState() {
        val repository = FakeRepository()
        val pdf = doc("manual.pdf")
        repository.publish(listOf(pdf))
        repository.pdfPages = listOf("hello world")
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()
        vm.openDocument(pdf)
        vm.onPdfQueryChange("hello")
        assertEquals(1, vm.state.value.pdfSearch!!.hits.size)

        vm.onPdfQueryChange("")

        val search = vm.state.value.pdfSearch!!
        assertEquals("", search.query)
        assertFalse(search.searching)
        assertFalse(search.performed)
        assertTrue(search.hits.isEmpty())
        assertFalse(search.noTextLayer)
    }

    @Test
    fun openingPdfLoadsOutlineAndClearsOnBack() {
        val repository = FakeRepository()
        val pdf = doc("manual.pdf")
        val txt = doc("note.txt")
        repository.publish(listOf(pdf, txt))
        repository.pdfOutline = listOf(
            PdfOutlineItem("第一章", pageIndex = 0, level = 0),
            PdfOutlineItem("1.1 概述", pageIndex = 1, level = 1),
        )
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        vm.openDocument(pdf)
        assertEquals(1, repository.outlineCalls)
        assertEquals(repository.pdfOutline, vm.state.value.pdfOutline)

        vm.back()
        assertTrue(vm.state.value.pdfOutline.isEmpty())

        // 非 PDF 文档不解析大纲
        vm.openDocument(txt)
        assertTrue(vm.state.value.pdfOutline.isEmpty())
        assertEquals(1, repository.outlineCalls)
    }

    @Test
    fun outlineReadFailureYieldsEmptyOutline() {
        val repository = FakeRepository()
        val pdf = doc("broken.pdf")
        repository.publish(listOf(pdf))
        repository.outlineError = IllegalStateException("bad outline")
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        vm.openDocument(pdf)

        assertEquals(1, repository.outlineCalls)
        assertTrue(vm.state.value.pdfOutline.isEmpty())
    }

    @Test
    fun ensureThumbnailLoadsPdfOnceAndRegeneratesWhenFileChanges() {
        val repository = FakeRepository()
        val pdf = doc("manual.pdf", size = 100, modifiedAt = 10)
        val txt = doc("notes.txt")
        repository.publish(listOf(pdf, txt))
        val loader = FakeThumbnailLoader().apply { result = "/cache/thumbs/manual.png" }
        val vm = newViewModel(repository = repository, thumbnails = loader)
        vm.refreshAccess()

        vm.ensureThumbnail(pdf)
        assertEquals(1, loader.prepared.size)
        assertEquals("/cache/thumbs/manual.png", vm.state.value.thumbs[pdf.path])

        // 同一文件重复请求直接复用已有结果，不再调用加载器
        vm.ensureThumbnail(pdf)
        assertEquals(1, loader.prepared.size)

        // 非 PDF 文档不生成缩略图
        vm.ensureThumbnail(txt)
        assertEquals(1, loader.prepared.size)
        assertNull(vm.state.value.thumbs[txt.path])

        // 文件修改时间变化后重新生成
        loader.result = "/cache/thumbs/manual-v2.png"
        vm.ensureThumbnail(pdf.copy(modifiedAt = 20))
        assertEquals(2, loader.prepared.size)
        assertEquals("/cache/thumbs/manual-v2.png", vm.state.value.thumbs[pdf.path])
    }

    @Test
    fun ensureThumbnailSwallowsFailureAndDoesNotRetrySameFile() {
        val repository = FakeRepository()
        val pdf = doc("broken.pdf")
        repository.publish(listOf(pdf))
        val loader = FakeThumbnailLoader().apply { error = IllegalStateException("render failed") }
        val vm = newViewModel(repository = repository, thumbnails = loader)
        vm.refreshAccess()

        vm.ensureThumbnail(pdf)
        assertEquals(1, loader.prepared.size)
        assertTrue(vm.state.value.thumbs.isEmpty())

        vm.ensureThumbnail(pdf)
        assertEquals(1, loader.prepared.size)
        assertTrue(vm.state.value.thumbs.isEmpty())
    }

    @Test
    fun openingAnotherPdfExtractsItsOwnPages() {
        val repository = FakeRepository()
        val first = doc("one.pdf")
        val second = doc("two.pdf")
        repository.publish(listOf(first, second))
        repository.pdfPages = listOf("first document text")
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        vm.openDocument(first)
        vm.onPdfQueryChange("first")
        assertEquals(1, vm.state.value.pdfSearch!!.hits.size)
        vm.back()

        repository.pdfPages = listOf("second document text")
        vm.openDocument(second)
        vm.onPdfQueryChange("first")

        val search = vm.state.value.pdfSearch!!
        assertEquals(second.path, search.path)
        assertTrue(search.performed)
        assertTrue(search.hits.isEmpty())
        assertFalse(search.noTextLayer)
        assertEquals(2, repository.pdfCalls)
    }

    @Test
    fun openingPdfLoadsOutlineAndPageTextOnceForSelection() {
        val repository = FakeRepository()
        val pdf = doc("report.pdf")
        repository.publish(listOf(pdf))
        repository.pdfOutline = listOf(PdfOutlineItem("第一章", 0, 0))
        repository.pdfPages = listOf("第一页正文", "第二页正文")
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        vm.openDocument(pdf)
        assertEquals(listOf(PdfOutlineItem("第一章", 0, 0)), vm.state.value.pdfOutline)
        assertEquals(listOf("第一页正文", "第二页正文"), vm.state.value.pdfPages)
        assertEquals(1, repository.pdfCalls)

        vm.onPdfQueryChange("第二页")
        assertEquals(1, repository.pdfCalls)
        assertEquals(1, vm.state.value.pdfSearch!!.hits.size)

        vm.back()
        assertNull(vm.state.value.pdfPages)
    }

    @Test
    fun scanIndexesBodyTextForFullTextSearch() {
        val repository = FakeRepository()
        val note = doc("note.txt", size = 100)
        val report = doc("预算说明.txt", size = 100)
        repository.publish(listOf(note, report))
        repository.searchTexts[note.path] = "本季度市场推广预算为十万元"
        repository.searchTexts[report.path] = "预算说明正文"
        val store = InMemoryFullTextIndexStore()
        val vm = newViewModel(repository = repository, fullTextStore = store)
        vm.refreshAccess()
        assertEquals(2, store.stored.size)

        vm.onQueryChange("推广 预算")
        assertEquals(1, vm.state.value.bodyHits.size)
        assertEquals(note.path, vm.state.value.bodyHits[0].entry.path)
        assertTrue(vm.state.value.bodyHits[0].snippet.contains("推广"))

        // 文件名已命中的条目不重复进入正文命中
        vm.onQueryChange("预算说明")
        assertTrue(vm.state.value.searchResults.any { it.path == report.path })
        assertTrue(vm.state.value.bodyHits.none { it.entry.path == report.path })

        // 再次刷新扫描时未变化的文档复用索引，不重复提取正文
        val callsBefore = repository.searchTextCalls
        vm.refresh()
        assertEquals(callsBefore, repository.searchTextCalls)
    }

    @Test
    fun settingsSheetOpensAndCloses() {
        val vm = newViewModel()
        assertFalse(vm.state.value.settingsOpen)

        vm.openSettings()
        assertTrue(vm.state.value.settingsOpen)
        vm.closeSettings()
        assertFalse(vm.state.value.settingsOpen)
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
    fun showInfoForPathPrefersIndexedEntry() {
        val repository = FakeRepository()
        val entry = doc("manual.pdf", size = 2048, modifiedAt = 8_000)
        repository.publish(listOf(entry))
        val vm = newViewModel(repository = repository)
        vm.refreshAccess()

        vm.showInfoForPath(entry.path)

        assertEquals(entry, vm.state.value.infoEntry)
    }

    @Test
    fun showInfoForPathFallsBackToPathPlaceholder() {
        val vm = newViewModel()

        vm.showInfoForPath("/storage/emulated/0/elsewhere/report.pdf")

        val info = vm.state.value.infoEntry
        assertEquals("/storage/emulated/0/elsewhere/report.pdf", info?.path)
        assertEquals("report.pdf", info?.name)
        assertEquals(0L, info?.size)
        assertEquals(0L, info?.modifiedAt)
        vm.dismissInfo()
        assertNull(vm.state.value.infoEntry)
    }

    @Test
    fun showInfoForPathReadsFileStatsWhenNotIndexed() {
        val file = java.nio.file.Files.createTempFile("documents-info", ".txt").toFile()
        try {
            file.writeBytes(ByteArray(321) { 1 })
            val vm = newViewModel()

            vm.showInfoForPath(file.absolutePath)

            val info = vm.state.value.infoEntry
            assertEquals(file.absolutePath, info?.path)
            assertEquals(file.name, info?.name)
            assertEquals(321L, info?.size)
            assertTrue((info?.modifiedAt ?: 0L) > 0L)
        } finally {
            file.delete()
        }
    }

    // ---------- 阅读位置记忆 ----------

    @Test
    fun openingPdfRestoresSavedPageAndRecordsPageChanges() {
        val repository = FakeRepository()
        val pdf = doc("manual.pdf")
        repository.publish(listOf(pdf))
        val positions = FakePositionStore(listOf(ReadingPosition(pdf.path, page = 3)))
        val vm = newViewModel(repository = repository, positions = positions)
        vm.refreshAccess()

        vm.openDocument(pdf)
        assertEquals(Route.PdfReader(pdf.path), vm.state.value.route)
        assertEquals(3, vm.state.value.resumePosition?.page)

        vm.onPdfPageChanged(pdf.path, 6)
        assertEquals(ReadingPosition(pdf.path, page = 6), positions.stored.first())
        assertEquals(6, vm.state.value.resumePosition?.page)

        vm.back()
        assertNull(vm.state.value.resumePosition)
        vm.openDocument(pdf)
        assertEquals(6, vm.state.value.resumePosition?.page)
    }

    @Test
    fun openingTextRestoresSavedScrollAndRecordsScrollChanges() {
        val repository = FakeRepository()
        val text = doc("notes.txt")
        repository.publish(listOf(text))
        repository.textResult = TextLoadResult.Success("正文", TextEncoding.UTF_8, truncated = false)
        val positions = FakePositionStore(listOf(ReadingPosition(text.path, scroll = 720)))
        val vm = newViewModel(repository = repository, positions = positions)
        vm.refreshAccess()

        vm.openDocument(text)
        assertEquals(Route.Reader(text.path), vm.state.value.route)
        assertEquals(720, vm.state.value.resumePosition?.scroll)

        vm.onTextScroll(text.path, 1480)
        assertEquals(ReadingPosition(text.path, scroll = 1480), positions.stored.first())

        // 回到顶部视为从头阅读：移除记录，下次打开不再恢复
        vm.onTextScroll(text.path, 0)
        assertTrue(positions.stored.isEmpty())
        assertNull(vm.state.value.resumePosition)
    }

    @Test
    fun scrollRecordsForOtherPathsDoNotTouchCurrentRoute() {
        val repository = FakeRepository()
        val pdf = doc("manual.pdf")
        repository.publish(listOf(pdf))
        val positions = FakePositionStore()
        val vm = newViewModel(repository = repository, positions = positions)
        vm.refreshAccess()
        vm.openDocument(pdf)

        vm.onTextScroll("/storage/emulated/0/other.txt", 300)
        vm.onPdfPageChanged("", 4)
        vm.onTextScroll("", 10)

        assertNull(vm.state.value.resumePosition)
        assertEquals(listOf(ReadingPosition("/storage/emulated/0/other.txt", scroll = 300)), positions.stored)
        assertEquals(1, positions.saveCalls)
    }

    @Test
    fun backOnHomeIsNoOp() {
        val vm = newViewModel()
        vm.back()
        assertEquals(Route.Home, vm.state.value.route)
    }
}
