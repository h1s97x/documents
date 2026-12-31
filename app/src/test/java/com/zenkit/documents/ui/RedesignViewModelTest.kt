package com.zenkit.documents.ui

import com.zenkit.documents.domain.DocumentEntry
import com.zenkit.documents.domain.DocumentFiles
import com.zenkit.documents.domain.DocumentIndex
import com.zenkit.documents.domain.DocumentMutations
import com.zenkit.documents.domain.DocumentNaming
import com.zenkit.documents.domain.DocumentPath
import com.zenkit.documents.domain.DocumentRepository
import com.zenkit.documents.domain.FavoriteEntry
import com.zenkit.documents.domain.FileOpResult
import com.zenkit.documents.domain.InMemoryFavoriteStore
import com.zenkit.documents.domain.InMemorySearchHistoryStore
import com.zenkit.documents.domain.LineSpacing
import com.zenkit.documents.domain.PdfBatchResult
import com.zenkit.documents.domain.PdfImageFormat
import com.zenkit.documents.domain.PdfPageCountResult
import com.zenkit.documents.domain.PdfStageResult
import com.zenkit.documents.domain.PlainTextResult
import com.zenkit.documents.domain.ReaderSettings
import com.zenkit.documents.domain.ReadingPosition
import com.zenkit.documents.domain.ReadingPositionStore
import com.zenkit.documents.domain.RecentEntry
import com.zenkit.documents.domain.RecentStore
import com.zenkit.documents.domain.RecycleBin
import com.zenkit.documents.domain.RecycleEntry
import com.zenkit.documents.domain.RecycleStore
import com.zenkit.documents.domain.SettingsStore
import com.zenkit.documents.domain.TextEncoding
import com.zenkit.documents.domain.TextLoadResult
import com.zenkit.documents.domain.ThumbnailLoader
import com.zenkit.documents.domain.TypeCategory
import com.zenkit.documents.domain.UnsupportedReason
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RedesignViewModelTest {

    private val root = "/storage/emulated/0"
    private val appDir = DocumentNaming.appDir(root)

    private fun millis(y: Int, m: Int, d: Int, h: Int = 10): Long =
        LocalDateTime.of(y, m, d, h, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private class FakeRepository : DocumentRepository {
        var granted = true
        var root = "/storage/emulated/0"
        var index = DocumentIndex(emptyList(), truncated = false, visitedCount = 0)
        var scanCalls = 0
        val existing = mutableSetOf<String>()

        fun publish(docs: List<DocumentEntry>) {
            index = DocumentIndex(docs, truncated = false, visitedCount = docs.size)
            existing.clear()
            existing += docs.map { it.path }
        }

        override fun hasAccess(): Boolean = granted

        override fun storageRoot(): String = root

        override suspend fun scan(isCancelled: () -> Boolean): DocumentIndex {
            scanCalls++
            return index
        }

        override fun readTextDocument(path: String, encoding: TextEncoding?): TextLoadResult =
            TextLoadResult.Failure(UnsupportedReason.READ_FAILED)

        override fun readWordDocument(path: String): TextLoadResult =
            TextLoadResult.Failure(UnsupportedReason.READ_FAILED)

        override fun readRtfDocument(path: String): TextLoadResult =
            TextLoadResult.Failure(UnsupportedReason.READ_FAILED)

        override fun readOfficeDocument(path: String): TextLoadResult =
            TextLoadResult.Failure(UnsupportedReason.READ_FAILED)

        override fun readPdfTextPages(path: String): List<String> = emptyList()

        override fun exists(path: String): Boolean = path in existing
    }

    private class FakeRecentStore(initial: List<RecentEntry> = emptyList()) : RecentStore {
        var stored: List<RecentEntry> = initial
        override fun load(): List<RecentEntry> = stored
        override fun save(entries: List<RecentEntry>) {
            stored = entries
        }
    }

    private class FakeSettingsStore : SettingsStore {
        var stored: ReaderSettings = ReaderSettings()
        override fun load(): ReaderSettings = stored
        override fun save(settings: ReaderSettings) {
            stored = settings
        }
    }

    private class FakePositionStore(initial: List<ReadingPosition> = emptyList()) : ReadingPositionStore {
        var stored: List<ReadingPosition> = initial
        override fun load(): List<ReadingPosition> = stored
        override fun save(positions: List<ReadingPosition>) {
            stored = positions
        }
    }

    private class FakeRecycleStore(initial: List<RecycleEntry> = emptyList()) : RecycleStore {
        var stored: List<RecycleEntry> = initial
        var saveCalls = 0
        override fun load(): List<RecycleEntry> = stored
        override fun save(entries: List<RecycleEntry>) {
            stored = entries
            saveCalls++
        }
    }

    private class FakeRecycleBin(private val repo: FakeRepository) : RecycleBin {
        val items = LinkedHashMap<String, RecycleEntry>()
        var failMove = false
        var failRestore = false
        var failPurge = false
        var moveCalls = 0
        var restoreCalls = 0
        var purgeCalls = 0
        var onMove: (() -> Unit)? = null
        var onRestore: (() -> Unit)? = null
        var onPurge: (() -> Unit)? = null
        private var counter = 0

        override fun moveToRecycle(entry: DocumentEntry, deletedAt: Long): RecycleEntry? {
            moveCalls++
            onMove?.invoke()
            if (failMove || entry.path !in repo.existing) return null
            val id = "item_${deletedAt}_${counter++}"
            repo.existing.remove(entry.path)
            repo.index = repo.index.copy(
                documents = repo.index.documents.filterNot { it.path == entry.path },
            )
            val record = RecycleEntry(id, entry.path, entry.name, entry.size, deletedAt)
            items[id] = record
            return record
        }

        override fun restore(entry: RecycleEntry): String? {
            restoreCalls++
            onRestore?.invoke()
            if (failRestore || entry.id !in items) return null
            items.remove(entry.id)
            repo.existing += entry.originalPath
            repo.index = repo.index.copy(
                documents = repo.index.documents + DocumentEntry(
                    entry.originalPath,
                    entry.name,
                    entry.size,
                    500L,
                ),
            )
            return entry.originalPath
        }

        override fun purge(entry: RecycleEntry): Boolean {
            purgeCalls++
            onPurge?.invoke()
            if (failPurge || entry.id !in items) return false
            items.remove(entry.id)
            return true
        }

        override fun exists(entry: RecycleEntry): Boolean = entry.id in items
    }

    private class FakeDocumentFiles(private val repo: FakeRepository, private val now: () -> Long) : DocumentFiles {
        var appDir = ""
        var importHandler: (String) -> FileOpResult = { FileOpResult.Failure("未设置") }
        var textPdfHandler: (String) -> FileOpResult = { FileOpResult.Failure("未设置") }
        var imagePdfHandler: (List<String>) -> FileOpResult = { FileOpResult.Failure("未设置") }
        var writeHandler: ((String?, String, String) -> FileOpResult)? = null
        var readHandler: ((String) -> PlainTextResult)? = null
        var renameHandler: ((String, String) -> FileOpResult)? = null
        var moveHandler: ((String) -> FileOpResult)? = null
        val pageCounts = mutableMapOf<String, PdfPageCountResult>()
        var stageHandler: ((List<String>) -> PdfStageResult)? = null
        var mergeHandler: ((List<String>, String?) -> FileOpResult)? = null
        var splitHandler: ((String, List<List<Int>>, String?) -> PdfBatchResult)? = null
        var exportHandler: ((String, List<Int>, PdfImageFormat, String?) -> PdfBatchResult)? = null
        val stageCalls = mutableListOf<List<String>>()
        val mergeCalls = mutableListOf<Pair<List<String>, String?>>()
        val splitCalls = mutableListOf<Triple<String, List<List<Int>>, String?>>()
        val exportCalls = mutableListOf<ExportCall>()
        val renameCalls = mutableListOf<Pair<String, String>>()
        val moveCalls = mutableListOf<String>()
        val importUris = mutableListOf<String>()
        val textPdfUris = mutableListOf<String>()
        val imagePdfCalls = mutableListOf<List<String>>()
        val writes = mutableListOf<Triple<String?, String, String>>()
        val texts = mutableMapOf<String, String>()

        fun addDoc(path: String, content: String, modifiedAt: Long): DocumentEntry {
            val name = DocumentPath.nameOf(path)
            val entry = DocumentEntry(path, name, content.toByteArray().size.toLong(), modifiedAt)
            repo.existing += path
            repo.index = repo.index.copy(documents = repo.index.documents.filterNot { it.path == path } + entry)
            texts[path] = content
            return entry
        }

        override fun appDocumentsDir(): String = appDir

        override fun importFromUri(uri: String): FileOpResult {
            importUris += uri
            return importHandler(uri)
        }

        override fun createTextPdf(uri: String): FileOpResult {
            textPdfUris += uri
            return textPdfHandler(uri)
        }

        override fun createImagePdf(uris: List<String>): FileOpResult {
            imagePdfCalls += uris
            return imagePdfHandler(uris)
        }

        data class ExportCall(val path: String, val pages: List<Int>, val format: PdfImageFormat, val treeUri: String?)

        override fun pdfPageCount(path: String): PdfPageCountResult =
            pageCounts[path] ?: PdfPageCountResult.Unreadable

        override fun stagePdfInputs(uris: List<String>): PdfStageResult {
            stageCalls += uris
            stageHandler?.let { return it(uris) }
            return PdfStageResult.Failure("未设置")
        }

        override fun mergePdfs(paths: List<String>, treeUri: String?): FileOpResult {
            mergeCalls += paths to treeUri
            mergeHandler?.let { return it(paths, treeUri) }
            return FileOpResult.Failure("未设置")
        }

        override fun splitPdf(path: String, pageGroups: List<List<Int>>, treeUri: String?): PdfBatchResult {
            splitCalls += Triple(path, pageGroups, treeUri)
            splitHandler?.let { return it(path, pageGroups, treeUri) }
            return PdfBatchResult.Failure("未设置")
        }

        override fun exportPdfImages(
            path: String,
            pageIndices: List<Int>,
            format: PdfImageFormat,
            treeUri: String?,
        ): PdfBatchResult {
            exportCalls += ExportCall(path, pageIndices, format, treeUri)
            exportHandler?.let { return it(path, pageIndices, format, treeUri) }
            return PdfBatchResult.Failure("未设置")
        }

        override fun renameDocument(path: String, newName: String): FileOpResult {
            renameCalls += path to newName
            renameHandler?.let { return it(path, newName) }
            val old = repo.index.documents.firstOrNull { it.path == path } ?: return FileOpResult.Failure("文件已不存在")
            val parent = DocumentPath.parentOf(path)
            val siblings = repo.index.documents
                .filter { DocumentPath.parentOf(it.path) == parent && it.path != path }
                .map { it.name }
            val unique = DocumentNaming.uniqueName(DocumentNaming.sanitizeFileName(newName), siblings)
            val target = "$parent/$unique"
            relocate(old, target, unique)
            return FileOpResult.Success(target, unique)
        }

        override fun moveToAppDir(path: String): FileOpResult {
            moveCalls += path
            moveHandler?.let { return it(path) }
            val old = repo.index.documents.firstOrNull { it.path == path } ?: return FileOpResult.Failure("文件已不存在")
            val siblings = repo.index.documents
                .filter { DocumentNaming.isInside(it.path, appDir) }
                .map { it.name }
            val unique = DocumentNaming.uniqueName(old.name, siblings)
            val target = "$appDir/$unique"
            relocate(old, target, unique)
            return FileOpResult.Success(target, unique)
        }

        private fun relocate(old: DocumentEntry, target: String, newName: String) {
            repo.index = repo.index.copy(
                documents = repo.index.documents.map {
                    if (it.path == old.path) it.copy(path = target, name = newName) else it
                },
            )
            repo.existing.remove(old.path)
            repo.existing += target
            texts[target] = texts.remove(old.path).orEmpty()
        }

        override fun writeTextFile(path: String?, name: String, content: String): FileOpResult {
            writes += Triple(path, name, content)
            writeHandler?.let { return it(path, name, content) }
            if (path != null) {
                if (path !in texts && path !in repo.existing) return FileOpResult.Failure("无法覆盖文件")
                texts[path] = content
                repo.index = repo.index.copy(
                    documents = repo.index.documents.map {
                        if (it.path == path) it.copy(size = content.toByteArray().size.toLong(), modifiedAt = now()) else it
                    },
                )
                return FileOpResult.Success(path, DocumentPath.nameOf(path))
            }
            val desired = DocumentNaming.ensureTextFileName(name)
            val siblings = repo.index.documents.filter { DocumentNaming.isInside(it.path, appDir) }.map { it.name }
            val unique = DocumentNaming.uniqueName(desired, siblings)
            val target = "$appDir/$unique"
            val entry = addDoc(target, content, now())
            return FileOpResult.Success(entry.path, entry.name)
        }

        override fun readPlainText(path: String): PlainTextResult {
            readHandler?.let { return it(path) }
            val text = texts[path] ?: return PlainTextResult.Unreadable
            return PlainTextResult.Success(text, TextEncoding.UTF_8)
        }
    }

    private class FakeThumbnailLoader(private val result: String?) : ThumbnailLoader {
        val prepared = mutableListOf<DocumentEntry>()

        override suspend fun prepare(entry: DocumentEntry): String? {
            prepared += entry
            return result
        }
    }

    private fun newViewModel(
        repository: FakeRepository = FakeRepository(),
        recents: FakeRecentStore = FakeRecentStore(),
        positions: FakePositionStore = FakePositionStore(),
        recycleBin: FakeRecycleBin = FakeRecycleBin(repository),
        recycleStore: FakeRecycleStore = FakeRecycleStore(),
        files: FakeDocumentFiles = FakeDocumentFiles(repository) { 1_000L },
        now: () -> Long = { 1_000L },
        thumbnailLoader: ThumbnailLoader? = null,
        settings: FakeSettingsStore = FakeSettingsStore(),
        favorites: InMemoryFavoriteStore = InMemoryFavoriteStore(),
        searchHistory: InMemorySearchHistoryStore = InMemorySearchHistoryStore(),
    ): DocumentsViewModel = DocumentsViewModel(
        repository = repository,
        recentStore = recents,
        settingsStore = settings,
        positionStore = positions,
        io = Dispatchers.Unconfined,
        scope = CoroutineScope(Dispatchers.Unconfined),
        now = now,
        searchDebounceMs = 0L,
        recycleBin = recycleBin,
        recycleStore = recycleStore,
        documentFiles = files,
        thumbnailLoader = thumbnailLoader ?: FakeThumbnailLoader(null),
        favoriteStore = favorites,
        searchHistoryStore = searchHistory,
    )

    private fun doc(name: String, size: Long = 100, modifiedAt: Long = 0, dir: String = ""): DocumentEntry =
        DocumentEntry(
            path = "$root/${if (dir.isEmpty()) "" else "$dir/"}$name",
            name = name,
            size = size,
            modifiedAt = modifiedAt,
        )

    @Test
    fun derivesCategoryChipsDateGroupsSourcesAndCreatedDocs() {
        val now = millis(2026, 12, 29)
        val repo = FakeRepository()
        val tToday = millis(2026, 12, 29, 9)
        val tYesterday = millis(2026, 12, 28, 9)
        val tDec10 = millis(2026, 12, 10, 9)
        repo.publish(
            listOf(
                doc("report.pdf", modifiedAt = tToday),
                doc("a.pdf", modifiedAt = tDec10, dir = "Download"),
                doc("w.docx", modifiedAt = tYesterday, dir = "Tencent/MicroMsg/Download"),
                doc("n2.txt", modifiedAt = tDec10, dir = "Documents/我的文档"),
                doc("n1.txt", modifiedAt = tToday, dir = "Documents/我的文档"),
                doc("n3.md", modifiedAt = tYesterday, dir = "Documents/我的文档"),
                doc("n4.txt", modifiedAt = tDec10, dir = "Documents/我的文档"),
                doc("sys.txt", modifiedAt = tDec10, dir = "Documents"),
            ),
        )
        val vm = newViewModel(repository = repo, now = { now })
        vm.refreshAccess()

        val state = vm.state.value
        assertEquals(HomeTab.RECENT, state.tab)
        assertEquals(TypeCategory.ALL, state.category)
        assertEquals(
            listOf(TypeCategory.ALL, TypeCategory.DOC, TypeCategory.PDF, TypeCategory.TXT),
            state.availableCategories,
        )
        assertEquals(8, state.categoryDocs.size)
        assertEquals(listOf("今天", "昨天", "12月10日"), state.dateGroups.map { it.label })
        assertEquals("今天 | 2项", com.zenkit.documents.domain.DocumentDateGroups.headerText(state.dateGroups[0]))
        assertEquals(3, state.createdDocs.size)
        assertEquals(listOf("n1.txt", "n3.md", "n2.txt"), state.createdDocs.map { it.name })

        val sourceLabels = state.sourceGroups.map { it.label }
        assertEquals(listOf("下载", "微信", "文档", "我的文档", "其他"), sourceLabels)
        assertEquals(1, state.sourceGroups[0].documents.size)

        vm.setCategory(TypeCategory.PDF)
        assertEquals(listOf("report.pdf", "a.pdf"), vm.state.value.categoryDocs.map { it.name })
        assertEquals(listOf("今天", "12月10日"), vm.state.value.dateGroups.map { it.label })
        assertEquals(listOf(TypeCategory.ALL, TypeCategory.DOC, TypeCategory.PDF, TypeCategory.TXT), vm.state.value.availableCategories)

        val key = vm.state.value.dateGroups[0].key
        assertFalse(key in vm.state.value.collapsedDateKeys)
        vm.toggleDateGroup(key)
        assertTrue(key in vm.state.value.collapsedDateKeys)
        vm.toggleDateGroup(key)
        assertFalse(key in vm.state.value.collapsedDateKeys)

        vm.selectTab(HomeTab.MANAGE)
        assertEquals(HomeTab.MANAGE, vm.state.value.tab)
        vm.selectTab(HomeTab.MANAGE)
        assertEquals(HomeTab.MANAGE, vm.state.value.tab)
    }

    @Test
    fun searchRouteFiltersByCategoryAndQueryAndResetsOnCancel() {
        val repo = FakeRepository()
        repo.publish(
            listOf(
                doc("Annual_Report.pdf", modifiedAt = 300),
                doc("report_notes.txt", modifiedAt = 200),
                doc("other.docx", modifiedAt = 100),
            ),
        )
        val vm = newViewModel(repository = repo)
        vm.refreshAccess()
        vm.setCategory(TypeCategory.PDF)

        vm.openSearch()
        assertEquals(Route.Search, vm.state.value.route)
        assertEquals("", vm.state.value.query)
        assertEquals(TypeCategory.ALL, vm.state.value.category)
        assertEquals(3, vm.state.value.searchResults.size)

        vm.onQueryChange("report")
        assertEquals(listOf("Annual_Report.pdf", "report_notes.txt"), vm.state.value.searchResults.map { it.name })

        vm.setCategory(TypeCategory.TXT)
        assertEquals(listOf("report_notes.txt"), vm.state.value.searchResults.map { it.name })

        vm.cancelSearch()
        assertEquals(Route.Home, vm.state.value.route)
        assertEquals("", vm.state.value.query)
        assertEquals(listOf("report_notes.txt"), vm.state.value.searchResults.map { it.name })

        vm.openSearch()
        vm.onQueryChange("annual")
        assertEquals(listOf("Annual_Report.pdf"), vm.state.value.searchResults.map { it.name })
        vm.back()
        assertEquals(Route.Home, vm.state.value.route)
        assertEquals("", vm.state.value.query)
        vm.back()
        assertEquals(Route.Home, vm.state.value.route)
    }

    @Test
    fun newTextEditorSavesIntoAppDirectoryWithUniqueNames() {
        val repo = FakeRepository()
        val files = FakeDocumentFiles(repo) { 1_000L }.apply { appDir = this@RedesignViewModelTest.appDir }
        val nowList = mutableListOf(1_000L)
        val vm = newViewModel(repository = repo, files = files, now = { nowList.first() })
        vm.refreshAccess()

        vm.openNewText()
        assertEquals(Route.Editor, vm.state.value.route)
        assertEquals("新建文本", vm.state.value.editor?.title)
        assertEquals("", vm.state.value.editor?.content)
        assertNull(vm.state.value.editor?.path)

        vm.onEditorTitleChange("会议纪要")
        vm.onEditorContentChange("第一行\n第二行")
        nowList[0] = 2_000L
        vm.saveEditor()

        assertEquals(Route.Home, vm.state.value.route)
        assertNull(vm.state.value.editor)
        assertEquals("已保存：会议纪要.txt", vm.state.value.message)
        assertEquals(Triple(null, "会议纪要", "第一行\n第二行"), files.writes.last())
        val savedPath = "$appDir/会议纪要.txt"
        assertTrue(savedPath in repo.existing)
        assertEquals(1, vm.state.value.createdDocs.size)
        assertEquals("会议纪要.txt", vm.state.value.createdDocs.first().name)
        assertTrue(vm.state.value.documents.any { it.path == savedPath })

        // 同名再建：自动追加 (1)
        vm.openNewText()
        vm.onEditorTitleChange("会议纪要")
        vm.onEditorContentChange("第二份")
        vm.saveEditor()
        assertEquals("已保存：会议纪要 (1).txt", vm.state.value.message)
        assertTrue("$appDir/会议纪要 (1).txt" in repo.existing)

        // 标题留空回退为「新建文本.txt」
        vm.openNewText()
        vm.onEditorTitleChange("")
        vm.onEditorContentChange("内容")
        vm.saveEditor()
        assertEquals("已保存：新建文本.txt", vm.state.value.message)
    }

    @Test
    fun editorOpensExistingTextAndOverwritesOnSave() {
        val repo = FakeRepository()
        val files = FakeDocumentFiles(repo) { 9_000L }.apply { appDir = this@RedesignViewModelTest.appDir }
        val path = "$appDir/notes.txt"
        files.addDoc(path, "旧内容", 500L)
        repo.publish(listOf(doc("a.pdf", modifiedAt = 100), doc("notes.txt", modifiedAt = 500L, dir = "Documents/我的文档")))
        val vm = newViewModel(repository = repo, files = files)
        vm.refreshAccess()

        vm.openEditorFor(doc("a.pdf", modifiedAt = 100))
        assertEquals(Route.Home, vm.state.value.route)
        assertEquals("仅支持编辑纯文本文件", vm.state.value.message)
        vm.consumeMessage()

        val entry = repo.index.documents.first { it.name == "notes.txt" }
        vm.openEditorFor(entry)
        assertEquals(Route.Editor, vm.state.value.route)
        assertEquals(path, vm.state.value.editor?.path)
        assertEquals("notes.txt", vm.state.value.editor?.title)
        assertEquals("旧内容", vm.state.value.editor?.content)
        assertFalse(vm.state.value.editor?.loading ?: true)

        vm.onEditorContentChange("新内容")
        vm.saveEditor()
        assertEquals(Route.Home, vm.state.value.route)
        assertEquals("已保存：notes.txt", vm.state.value.message)
        assertEquals(Triple(path, "notes.txt", "新内容"), files.writes.last())
        assertEquals("新内容", files.texts[path])

        // 读取失败：提示并回首页；文件过大单独提示大小上限
        files.readHandler = { PlainTextResult.Unreadable }
        vm.openEditorFor(entry)
        assertEquals(Route.Home, vm.state.value.route)
        assertNull(vm.state.value.editor)
        assertEquals("无法打开文件：notes.txt", vm.state.value.message)
        vm.consumeMessage()
        files.readHandler = { PlainTextResult.TooLarge }
        vm.openEditorFor(entry)
        assertEquals(Route.Home, vm.state.value.route)
        assertNull(vm.state.value.editor)
        assertEquals("文件超过 4 MB，无法在应用内编辑：notes.txt", vm.state.value.message)
    }

    @Test
    fun editorLoadsDecodedPlainTextAndStartsClean() {
        val repo = FakeRepository()
        val files = FakeDocumentFiles(repo) { 1_000L }.apply { appDir = this@RedesignViewModelTest.appDir }
        val path = "$appDir/gbk.txt"
        files.addDoc(path, "占位", 500L)
        repo.publish(listOf(doc("gbk.txt", modifiedAt = 500L, dir = "Documents/我的文档")))
        files.readHandler = { PlainTextResult.Success("中文内容", TextEncoding.GB18030) }
        val vm = newViewModel(repository = repo, files = files)
        vm.refreshAccess()

        val entry = repo.index.documents.first { it.name == "gbk.txt" }
        vm.openEditorFor(entry)
        val editor = checkNotNull(vm.state.value.editor)
        assertEquals(Route.Editor, vm.state.value.route)
        assertEquals("中文内容", editor.content)
        assertFalse(editor.loading)
        assertFalse(editor.dirty)
        vm.back()
        assertEquals(Route.Home, vm.state.value.route)
    }

    @Test
    fun editorSaveFailureKeepsEditorAndShowsMessage() {
        val repo = FakeRepository()
        val files = FakeDocumentFiles(repo) { 1_000L }.apply { appDir = this@RedesignViewModelTest.appDir }
        files.writeHandler = { _, _, _ -> FileOpResult.Failure("保存失败，请检查存储空间后重试") }
        val vm = newViewModel(repository = repo, files = files)

        vm.openNewText()
        vm.onEditorContentChange("x")
        vm.saveEditor()
        assertEquals(Route.Editor, vm.state.value.route)
        assertEquals("保存失败，请检查存储空间后重试", vm.state.value.message)
        assertFalse(vm.state.value.editor?.saving ?: true)
        // 有未保存修改时按返回先弹确认，不直接丢弃
        vm.back()
        assertEquals(Route.Editor, vm.state.value.route)
        assertTrue(vm.state.value.discardConfirm)
        vm.confirmDiscardEditor()
        assertEquals(Route.Home, vm.state.value.route)
        assertNull(vm.state.value.editor)
        assertFalse(vm.state.value.discardConfirm)
    }

    @Test
    fun deleteRestorePurgeAndClearRecycleBin() {
        val repo = FakeRepository()
        val recents = FakeRecentStore(listOf(RecentEntry("$root/Download/a.pdf", 50L)))
        val positions = FakePositionStore(listOf(ReadingPosition("$root/Download/a.pdf", page = 2, scroll = 0)))
        val store = FakeRecycleStore()
        val bin = FakeRecycleBin(repo)
        val vm = newViewModel(
            repository = repo,
            recents = recents,
            positions = positions,
            recycleBin = bin,
            recycleStore = store,
            now = { 7_000L },
        )
        val a = doc("a.pdf", size = 10, modifiedAt = 300, dir = "Download")
        val b = doc("b.txt", size = 20, modifiedAt = 200)
        repo.publish(listOf(a, b))
        vm.refreshAccess()
        assertEquals(1, vm.state.value.recentDocs.size)

        vm.deleteDocument(a)
        val record = vm.state.value.recycle.single()
        assertEquals("a.pdf", record.name)
        assertEquals(a.path, record.originalPath)
        assertEquals(7_000L, record.deletedAt)
        assertEquals("已移入回收站：a.pdf", vm.state.value.message)
        assertEquals(listOf(record), store.stored)
        assertEquals(listOf("b.txt"), vm.state.value.documents.map { it.name })
        assertTrue(vm.state.value.recentDocs.isEmpty())
        assertEquals(emptyList(), recents.stored)
        assertEquals(emptyList(), positions.stored)
        assertTrue(vm.state.value.dateGroups.flatMap { it.documents }.none { it.name == "a.pdf" })

        vm.restoreRecycle(record.id)
        assertEquals(emptyList(), vm.state.value.recycle)
        assertEquals(emptyList(), store.stored)
        assertEquals("已恢复：a.pdf", vm.state.value.message)
        assertTrue(vm.state.value.documents.any { it.name == "a.pdf" })

        // 再次删除后彻底删除
        val again = vm.state.value.documents.first { it.name == "a.pdf" }
        vm.deleteDocument(again)
        val record2 = vm.state.value.recycle.single()
        vm.purgeRecycle(record2.id)
        assertEquals(emptyList(), vm.state.value.recycle)
        assertEquals("已彻底删除：a.pdf", vm.state.value.message)
        assertTrue(bin.items.isEmpty())

        // 清空回收站
        val remaining = vm.state.value.documents.toList()
        for (d in remaining) vm.deleteDocument(d)
        assertEquals(1, vm.state.value.recycle.size)
        vm.clearRecycle()
        assertEquals(emptyList(), vm.state.value.recycle)
        assertEquals("回收站已清空", vm.state.value.message)
    }

    @Test
    fun recycleBinFailurePathsKeepStateConsistent() {
        val repo = FakeRepository()
        val bin = FakeRecycleBin(repo)
        val store = FakeRecycleStore()
        val vm = newViewModel(repository = repo, recycleBin = bin, recycleStore = store)
        val a = doc("a.pdf", size = 10, modifiedAt = 300, dir = "Download")
        repo.publish(listOf(a))
        vm.refreshAccess()

        bin.failMove = true
        vm.deleteDocument(a)
        assertEquals("移入回收站失败：a.pdf", vm.state.value.message)
        assertEquals(1, vm.state.value.documents.size)
        assertTrue(vm.state.value.recycle.isEmpty())

        bin.failMove = false
        vm.deleteDocument(a)
        val record = vm.state.value.recycle.single()
        bin.failRestore = true
        vm.restoreRecycle(record.id)
        assertEquals("恢复失败：a.pdf", vm.state.value.message)
        assertEquals(1, vm.state.value.recycle.size)

        bin.failPurge = true
        vm.purgeRecycle(record.id)
        assertEquals("彻底删除失败：a.pdf", vm.state.value.message)
        assertEquals(1, vm.state.value.recycle.size)

        vm.clearRecycle()
        assertEquals("部分文件未能删除", vm.state.value.message)
        assertEquals(1, vm.state.value.recycle.size)
    }

    @Test
    fun duplicateDeleteRestorePurgeAreIgnoredWhileInFlight() {
        val repo = FakeRepository()
        val bin = FakeRecycleBin(repo)
        val store = FakeRecycleStore()
        val vm = newViewModel(repository = repo, recycleBin = bin, recycleStore = store, now = { 7_000L })
        val a = doc("a.pdf", size = 10, modifiedAt = 300, dir = "Download")
        repo.publish(listOf(a))
        vm.refreshAccess()

        // 移入回收站处理中再次点击同一文件：只执行一次
        bin.onMove = { vm.deleteDocument(a) }
        vm.deleteDocument(a)
        bin.onMove = null
        assertEquals(1, bin.moveCalls)
        assertEquals("已移入回收站：a.pdf", vm.state.value.message)
        assertEquals(1, vm.state.value.recycle.size)
        val record = vm.state.value.recycle.single()

        // 恢复处理中再次点击同一条记录：只执行一次
        bin.onRestore = { vm.restoreRecycle(record.id) }
        vm.restoreRecycle(record.id)
        bin.onRestore = null
        assertEquals(1, bin.restoreCalls)
        assertEquals("已恢复：a.pdf", vm.state.value.message)
        assertTrue(vm.state.value.recycle.isEmpty())
        assertEquals(1, vm.state.value.documents.count { it.path == a.path })

        // 再次删除后彻底删除，处理中再次点击同一条记录：只执行一次
        vm.deleteDocument(a)
        val record2 = vm.state.value.recycle.single()
        bin.onPurge = { vm.purgeRecycle(record2.id) }
        vm.purgeRecycle(record2.id)
        bin.onPurge = null
        assertEquals(1, bin.purgeCalls)
        assertEquals("已彻底删除：a.pdf", vm.state.value.message)
        assertEquals(emptyList<RecycleEntry>(), vm.state.value.recycle)
    }

    @Test
    fun initLoadsStoredRecycleEntries() {
        val repo = FakeRepository()
        val stored = listOf(RecycleEntry("item_1", "$root/a.pdf", "a.pdf", 10L, 5L))
        val vm = newViewModel(repository = repo, recycleStore = FakeRecycleStore(stored))
        assertEquals(stored, vm.state.value.recycle)
    }

    @Test
    fun importAndConvertToolsReportSuccessAndFailure() {
        val repo = FakeRepository()
        val files = FakeDocumentFiles(repo) { 3_000L }.apply { appDir = this@RedesignViewModelTest.appDir }
        val vm = newViewModel(repository = repo, files = files)
        vm.refreshAccess()
        val scanBefore = repo.scanCalls

        files.importHandler = { uri ->
            val entry = files.addDoc("$appDir/imported.pdf", "pdf", 3_000L)
            FileOpResult.Success(entry.path, entry.name)
        }
        vm.importDocument("content://test/imported")
        assertEquals(listOf("content://test/imported"), files.importUris)
        assertEquals("已导入：imported.pdf", vm.state.value.message)
        assertTrue(repo.scanCalls > scanBefore)
        assertTrue(vm.state.value.documents.any { it.name == "imported.pdf" })

        files.importHandler = { FileOpResult.Failure("不支持的文档类型：x.bin") }
        vm.importDocument("content://test/x.bin")
        assertEquals("不支持的文档类型：x.bin", vm.state.value.message)

        files.textPdfHandler = { uri ->
            val entry = files.addDoc("$appDir/note.pdf", "pdf", 3_000L)
            FileOpResult.Success(entry.path, entry.name)
        }
        vm.convertTextToPdf("content://test/note.md")
        assertEquals(listOf("content://test/note.md"), files.textPdfUris)
        assertEquals("已生成 PDF：note.pdf（我的文档）", vm.state.value.message)
        assertTrue(vm.state.value.documents.any { it.name == "note.pdf" })

        files.textPdfHandler = { FileOpResult.Failure("仅支持文本或 Markdown 文件（txt / md 等）") }
        vm.convertTextToPdf("content://test/a.png")
        assertEquals("仅支持文本或 Markdown 文件（txt / md 等）", vm.state.value.message)

        vm.convertImagesToPdf(emptyList())
        assertTrue(files.imagePdfCalls.isEmpty())

        files.imagePdfHandler = { uris ->
            val entry = files.addDoc("$appDir/图片转PDF.pdf", "pdf", 3_000L)
            FileOpResult.Success(entry.path, entry.name)
        }
        vm.convertImagesToPdf(listOf("content://img/1", "content://img/2"))
        assertEquals(listOf(listOf("content://img/1", "content://img/2")), files.imagePdfCalls)
        assertEquals("已生成 PDF：图片转PDF.pdf（我的文档）", vm.state.value.message)
        assertTrue(vm.state.value.documents.any { it.name == "图片转PDF.pdf" })

        files.imagePdfHandler = { FileOpResult.Failure("无法读取所选图片") }
        vm.convertImagesToPdf(listOf("content://img/bad"))
        assertEquals("无法读取所选图片", vm.state.value.message)
    }

    @Test
    fun routeHelpersNavigateAndReturnHome() {
        val repo = FakeRepository()
        repo.publish(listOf(doc("a.txt", modifiedAt = 100, dir = "Download")))
        val vm = newViewModel(repository = repo)
        vm.refreshAccess()
        val entry = vm.state.value.documents.single()

        vm.showInfo(entry)
        assertEquals(entry, vm.state.value.infoEntry)
        vm.dismissInfo()
        assertNull(vm.state.value.infoEntry)

        vm.openAbout()
        assertEquals(Route.About, vm.state.value.route)
        vm.back()
        assertEquals(Route.Home, vm.state.value.route)

        vm.openSource("download")
        assertEquals(Route.Source("download"), vm.state.value.route)
        assertEquals(entry, vm.state.value.sourceGroups.first { it.key == "download" }.documents.single())
        vm.back()
        assertEquals(Route.Home, vm.state.value.route)

        vm.openRecycleBin()
        assertEquals(Route.RecycleBin, vm.state.value.route)
        vm.back()
        assertEquals(Route.Home, vm.state.value.route)

        // 删除当前信息面板中展示的文档时一并关闭信息面板
        vm.showInfo(entry)
        vm.deleteDocument(entry)
        assertNull(vm.state.value.infoEntry)
        assertEquals(Route.Home, vm.state.value.route)

        // back 在首页是空操作
        vm.back()
        assertEquals(Route.Home, vm.state.value.route)
    }

    @Test
    fun editorBackAsksConfirmationOnlyWhenDirty() {
        val repo = FakeRepository()
        val files = FakeDocumentFiles(repo) { 9_000L }.apply { appDir = this@RedesignViewModelTest.appDir }
        val path = "$appDir/notes.txt"
        files.addDoc(path, "旧内容", 500L)
        repo.publish(listOf(doc("notes.txt", modifiedAt = 500L, dir = "Documents/我的文档")))
        val vm = newViewModel(repository = repo, files = files)
        vm.refreshAccess()

        // 新建后未输入：返回不确认直接回首页
        vm.openNewText()
        assertFalse(vm.state.value.editor?.dirty ?: true)
        vm.back()
        assertEquals(Route.Home, vm.state.value.route)
        assertFalse(vm.state.value.discardConfirm)

        // 改了标题或内容：返回先弹确认；取消后仍留在编辑器；确认后才丢弃
        vm.openNewText()
        vm.onEditorTitleChange("改名")
        assertTrue(vm.state.value.editor?.dirty == true)
        vm.back()
        assertEquals(Route.Editor, vm.state.value.route)
        assertTrue(vm.state.value.discardConfirm)
        vm.cancelDiscardEditor()
        assertFalse(vm.state.value.discardConfirm)
        assertEquals(Route.Editor, vm.state.value.route)
        assertEquals("改名", vm.state.value.editor?.title)
        vm.onEditorTitleChange(DocumentNaming.UNTITLED_TEXT)
        vm.onEditorContentChange("新内容")
        vm.back()
        assertTrue(vm.state.value.discardConfirm)
        vm.confirmDiscardEditor()
        assertEquals(Route.Home, vm.state.value.route)
        assertNull(vm.state.value.editor)

        // 打开已有文件后未修改：返回直接回首页
        val entry = repo.index.documents.first { it.name == "notes.txt" }
        vm.openEditorFor(entry)
        assertFalse(vm.state.value.editor?.dirty ?: true)
        vm.back()
        assertEquals(Route.Home, vm.state.value.route)
        // 改回原文后也不算未保存
        vm.openEditorFor(entry)
        vm.onEditorContentChange("改一下")
        assertTrue(vm.state.value.editor?.dirty == true)
        vm.onEditorContentChange("旧内容")
        vm.back()
        assertEquals(Route.Home, vm.state.value.route)
    }

    @Test
    fun openRecycleBinPrunesOrphanRecordsWhoseFileIsGone() {
        val repo = FakeRepository()
        val keep = RecycleEntry("item_1", "$root/keep.pdf", "keep.pdf", 10L, 5L)
        val orphan = RecycleEntry("item_2", "$root/orphan.pdf", "orphan.pdf", 20L, 6L)
        val bin = FakeRecycleBin(repo).apply { items[keep.id] = keep }
        val store = FakeRecycleStore(listOf(orphan, keep))
        val vm = newViewModel(repository = repo, recycleBin = bin, recycleStore = store)
        assertEquals(listOf(orphan, keep), vm.state.value.recycle)

        vm.openRecycleBin()
        assertEquals(Route.RecycleBin, vm.state.value.route)
        assertEquals(listOf(keep), vm.state.value.recycle)
        assertEquals(listOf(keep), store.stored)
    }

    @Test
    fun deleteOverLimitPurgesDroppedRecordFiles() {
        val repo = FakeRepository()
        val bin = FakeRecycleBin(repo)
        val old = (0 until com.zenkit.documents.domain.RecycleList.DEFAULT_LIMIT).map { i ->
            RecycleEntry("old_$i", "$root/old_$i.txt", "old_$i.txt", 1L, i.toLong())
        }
        old.forEach { bin.items[it.id] = it }
        val store = FakeRecycleStore(old)
        val vm = newViewModel(
            repository = repo,
            recycleBin = bin,
            recycleStore = store,
            now = { 9_999L },
        )
        val a = doc("a.pdf", size = 10, modifiedAt = 300, dir = "Download")
        repo.publish(listOf(a))
        vm.refreshAccess()

        vm.deleteDocument(a)
        val recycle = vm.state.value.recycle
        assertEquals(com.zenkit.documents.domain.RecycleList.DEFAULT_LIMIT, recycle.size)
        assertEquals("a.pdf", recycle.first().name)
        assertEquals(recycle.size, store.stored.size)
        // 最后一条旧记录被挤出并彻底删除文件
        val dropped = old.last()
        assertTrue(recycle.none { it.id == dropped.id })
        assertFalse(bin.exists(dropped))
    }

    @Test
    fun deleteDocumentRemovesCachedThumbnail() {
        val repo = FakeRepository()
        val pdf = doc("report.pdf")
        repo.publish(listOf(pdf))
        val loader = FakeThumbnailLoader("/cache/thumbs/report.png")
        val vm = newViewModel(repository = repo, thumbnailLoader = loader)
        vm.refreshAccess()

        vm.ensureThumbnail(pdf)
        assertEquals("/cache/thumbs/report.png", vm.state.value.thumbs[pdf.path])

        vm.deleteDocument(pdf)
        assertTrue(vm.state.value.thumbs.isEmpty())
        assertEquals(1, loader.prepared.size)
    }

    @Test
    fun renameInsideAppDirRemapsRecentsPositionsAndDropsStalePath() {
        val repo = FakeRepository()
        val files = FakeDocumentFiles(repo) { 1_000L }
        files.appDir = appDir
        val oldPath = "$appDir/草稿.txt"
        val doc = files.addDoc(oldPath, "正文内容", 500L)
        val recents = FakeRecentStore(listOf(RecentEntry(oldPath, 900L)))
        val positions = FakePositionStore(listOf(ReadingPosition(oldPath, page = 2, scroll = 30)))
        val vm = newViewModel(repository = repo, recents = recents, positions = positions, files = files)
        vm.refreshAccess()
        vm.showInfo(doc)

        vm.renameDocument(doc, "年度总结")

        val newPath = "$appDir/年度总结.txt"
        val state = vm.state.value
        assertEquals(listOf(oldPath to "年度总结.txt"), files.renameCalls)
        assertNull(state.infoEntry)
        assertEquals("已重命名为 年度总结.txt", state.message)
        assertEquals(listOf(RecentEntry(newPath, 900L)), recents.stored)
        assertEquals(listOf(newPath), positions.stored.map { it.path })
        assertTrue(state.documents.any { it.path == newPath && it.name == "年度总结.txt" })
        assertTrue(state.documents.none { it.path == oldPath })
        assertEquals(listOf(newPath), state.recentDocs.map { it.entry.path })
    }

    @Test
    fun renameRejectsExternalFilesAndReportsFailures() {
        val repo = FakeRepository()
        val files = FakeDocumentFiles(repo) { 1_000L }
        files.appDir = appDir
        val ext = doc("report.pdf", dir = "Download")
        val inner = files.addDoc("$appDir/notes.txt", "文字", 500L)
        repo.publish(repo.index.documents.filterNot { it.path == ext.path } + ext)
        val vm = newViewModel(repository = repo, files = files)
        vm.refreshAccess()

        vm.renameDocument(ext, "新名字")
        assertTrue(files.renameCalls.isEmpty())
        assertEquals(DocumentMutations.EXTERNAL_RENAME_HINT, vm.state.value.message)

        files.renameHandler = { _, _ -> FileOpResult.Failure("重命名失败，请检查存储权限后重试") }
        vm.renameDocument(inner, "改过")
        assertEquals("重命名失败，请检查存储权限后重试", vm.state.value.message)
        assertTrue(vm.state.value.documents.any { it.path == inner.path })
    }

    @Test
    fun moveToAppDirRelocatesExternalDocumentAndGuardsDuplicates() {
        val repo = FakeRepository()
        val files = FakeDocumentFiles(repo) { 1_000L }
        files.appDir = appDir
        val ext = doc("report.pdf", dir = "Download")
        repo.publish(listOf(ext))
        val vm = newViewModel(repository = repo, files = files)
        vm.refreshAccess()

        vm.moveDocumentToAppDir(ext)

        val target = "$appDir/report.pdf"
        assertEquals(listOf(ext.path), files.moveCalls)
        assertEquals("已移动到「我的文档」：report.pdf", vm.state.value.message)
        assertTrue(vm.state.value.documents.any { it.path == target })
        assertTrue(vm.state.value.documents.none { it.path == ext.path })

        vm.moveDocumentToAppDir(vm.state.value.documents.first { it.path == target })
        assertEquals(1, files.moveCalls.size)
        assertEquals(DocumentMutations.ALREADY_IN_APP_DIR, vm.state.value.message)

        val ext2 = doc("plan.docx", dir = "Download")
        repo.publish(repo.index.documents + ext2)
        vm.refresh()
        files.moveHandler = { FileOpResult.Failure("移动失败，请检查存储权限后重试") }
        vm.moveDocumentToAppDir(ext2)
        assertEquals("移动失败，请检查存储权限后重试", vm.state.value.message)
        assertTrue(vm.state.value.documents.any { it.path == ext2.path })
    }

    @Test
    fun moveSelectedToAppDirMovesExternalSkipsInternalAndReportsSummary() {
        val repo = FakeRepository()
        val files = FakeDocumentFiles(repo) { 1_000L }
        files.appDir = appDir
        val inner = files.addDoc("$appDir/inner.txt", "内部", 400L)
        val extA = doc("a.pdf", dir = "Download")
        val extB = doc("b.txt", dir = "Download")
        repo.publish(listOf(inner, extA, extB))
        val vm = newViewModel(repository = repo, files = files)
        vm.refreshAccess()

        vm.enterSelection()
        vm.selectPaths(listOf(inner.path, extA.path, extB.path))
        vm.moveSelectedToAppDir()

        assertFalse(vm.state.value.selectionMode)
        assertTrue(vm.state.value.selectedPaths.isEmpty())
        assertEquals(listOf(extA.path, extB.path), files.moveCalls)
        assertEquals("已移动 2 项到「我的文档」，1 项已在「我的文档」跳过", vm.state.value.message)
        assertTrue(vm.state.value.documents.any { it.path == "$appDir/a.pdf" })
        assertTrue(vm.state.value.documents.any { it.path == "$appDir/b.txt" })
        assertTrue(vm.state.value.documents.none { it.path == extA.path || it.path == extB.path })
        assertTrue(vm.state.value.documents.any { it.path == inner.path })
    }

    @Test
    fun moveSelectedToAppDirHandlesAllInternalAndFailures() {
        val repo = FakeRepository()
        val files = FakeDocumentFiles(repo) { 1_000L }
        files.appDir = appDir
        val inner = files.addDoc("$appDir/inner.txt", "内部", 400L)
        val ext = doc("a.pdf", dir = "Download")
        repo.publish(listOf(inner, ext))
        val vm = newViewModel(repository = repo, files = files)
        vm.refreshAccess()

        vm.enterSelection()
        vm.selectPaths(listOf(inner.path))
        vm.moveSelectedToAppDir()
        assertTrue(files.moveCalls.isEmpty())
        assertFalse(vm.state.value.selectionMode)
        assertEquals("选中的文件已在「我的文档」中", vm.state.value.message)

        files.moveHandler = { FileOpResult.Failure("移动失败") }
        vm.enterSelection()
        vm.selectPaths(listOf(ext.path))
        vm.moveSelectedToAppDir()
        assertEquals("1 项移动失败", vm.state.value.message)
        assertTrue(vm.state.value.documents.any { it.path == ext.path })
    }

    @Test
    fun selectionModeTogglesSelectsAllAndDeletesBatch() {
        val repo = FakeRepository()
        val a = doc("a.pdf")
        val b = doc("b.txt")
        val c = doc("c.md")
        repo.publish(listOf(a, b, c))
        val bin = FakeRecycleBin(repo)
        val store = FakeRecycleStore()
        val vm = newViewModel(repository = repo, recycleBin = bin, recycleStore = store)
        vm.refreshAccess()

        vm.toggleSelection(a.path)
        assertTrue(vm.state.value.selectedPaths.isEmpty())

        vm.enterSelection()
        assertTrue(vm.state.value.selectionMode)
        vm.toggleSelection(a.path)
        vm.toggleSelection(b.path)
        assertEquals(setOf(a.path, b.path), vm.state.value.selectedPaths)
        vm.toggleSelection(a.path)
        assertEquals(setOf(b.path), vm.state.value.selectedPaths)
        vm.selectPaths(listOf(a.path, c.path))
        assertEquals(setOf(a.path, c.path), vm.state.value.selectedPaths)

        vm.back()
        assertFalse(vm.state.value.selectionMode)
        assertTrue(vm.state.value.selectedPaths.isEmpty())

        vm.enterSelection(b.path)
        assertEquals(setOf(b.path), vm.state.value.selectedPaths)
        vm.selectPaths(listOf(a.path, c.path))
        vm.deleteSelected()
        assertFalse(vm.state.value.selectionMode)
        assertEquals(2, store.stored.size)
        assertTrue(vm.state.value.documents.none { it.path == a.path || it.path == c.path })
        assertTrue(vm.state.value.documents.any { it.path == b.path })
    }

    @Test
    fun toggleFavoritePersistsAndRemovesOnRepeat() {
        val repo = FakeRepository()
        val a = doc("a.pdf")
        val b = doc("b.txt")
        repo.publish(listOf(a, b))
        val favorites = InMemoryFavoriteStore()
        val vm = newViewModel(repository = repo, favorites = favorites, now = { 50_000L })
        vm.refreshAccess()

        vm.toggleFavorite(a)
        assertEquals(listOf(FavoriteEntry(a.path, 50_000L)), vm.state.value.favorites)
        assertEquals(listOf(a.path), vm.state.value.favoriteDocs.map { it.entry.path })
        assertEquals("已收藏：a.pdf", vm.state.value.message)
        assertEquals(listOf(FavoriteEntry(a.path, 50_000L)), favorites.stored)

        vm.toggleFavorite(a)
        assertTrue(vm.state.value.favorites.isEmpty())
        assertTrue(vm.state.value.favoriteDocs.isEmpty())
        assertEquals("已取消收藏：a.pdf", vm.state.value.message)
        assertTrue(favorites.stored.isEmpty())
    }

    @Test
    fun favoriteFollowsRenameAndDisappearsOnDelete() {
        val repo = FakeRepository()
        val files = FakeDocumentFiles(repo) { 1_000L }
        files.appDir = appDir
        val inner = files.addDoc("$appDir/notes.txt", "文字", 500L)
        repo.publish(listOf(inner))
        val favorites = InMemoryFavoriteStore()
        val bin = FakeRecycleBin(repo)
        val vm = newViewModel(repository = repo, files = files, favorites = favorites, recycleBin = bin)
        vm.refreshAccess()

        vm.toggleFavorite(inner)
        assertEquals(listOf(inner.path), vm.state.value.favorites.map { it.path })

        vm.renameDocument(inner, "改过")
        val renamed = vm.state.value.favorites.single().path
        assertEquals("$appDir/改过.txt", renamed)
        assertEquals(renamed, favorites.stored.single().path)
        assertEquals(renamed, vm.state.value.favoriteDocs.single().entry.path)

        vm.deleteDocument(vm.state.value.documents.first { it.path == renamed })
        assertTrue(vm.state.value.favorites.isEmpty())
        assertTrue(vm.state.value.favoriteDocs.isEmpty())
        assertTrue(favorites.stored.isEmpty())
    }

    @Test
    fun lineSpacingAndEyeCarePersistAcrossRestart() {
        val repo = FakeRepository()
        repo.publish(listOf(doc("a.pdf")))
        val settings = FakeSettingsStore()
        val vm = newViewModel(repository = repo, settings = settings)
        vm.refreshAccess()

        vm.setLineSpacing(LineSpacing.RELAXED)
        vm.setEyeCare(true)
        assertEquals(LineSpacing.RELAXED, vm.state.value.lineSpacing)
        assertTrue(vm.state.value.eyeCare)
        assertEquals(LineSpacing.RELAXED, settings.stored.lineSpacing)
        assertTrue(settings.stored.eyeCare)

        val restarted = newViewModel(repository = repo, settings = settings)
        restarted.refreshAccess()
        assertEquals(LineSpacing.RELAXED, restarted.state.value.lineSpacing)
        assertTrue(restarted.state.value.eyeCare)
    }

    @Test
    fun searchHistoryRecordsDedupesPersistsAndReplays() {
        val repo = FakeRepository()
        repo.publish(listOf(doc("Annual_Report.pdf", modifiedAt = 300)))
        val history = InMemorySearchHistoryStore()
        val vm = newViewModel(repository = repo, searchHistory = history)
        vm.refreshAccess()
        vm.openSearch()
        vm.onQueryChange("  report  ")
        vm.recordSearch()
        assertEquals(listOf("report"), vm.state.value.recentSearches)
        assertEquals(listOf("report"), history.stored)

        vm.onQueryChange("annual")
        vm.recordSearch()
        vm.onQueryChange("REPORT")
        vm.recordSearch()
        assertEquals(listOf("REPORT", "annual"), vm.state.value.recentSearches)

        val restarted = newViewModel(repository = repo, searchHistory = history)
        restarted.refreshAccess()
        assertEquals(listOf("REPORT", "annual"), restarted.state.value.recentSearches)

        restarted.onQueryChange("")
        restarted.applyRecentSearch("annual")
        assertEquals("annual", restarted.state.value.query)
        assertEquals(listOf("annual", "REPORT"), restarted.state.value.recentSearches)
        assertEquals(listOf("Annual_Report.pdf"), restarted.state.value.searchResults.map { it.name })

        restarted.removeRecentSearch("annual")
        assertEquals(listOf("REPORT"), restarted.state.value.recentSearches)
        restarted.clearSearchHistory()
        assertTrue(restarted.state.value.recentSearches.isEmpty())
        assertTrue(history.stored.isEmpty())
    }

    @Test
    fun openSearchResultRecordsQueryAndOpensDocument() {
        val repo = FakeRepository()
        repo.publish(listOf(doc("report.txt", modifiedAt = 300)))
        val history = InMemorySearchHistoryStore()
        val vm = newViewModel(repository = repo, searchHistory = history)
        vm.refreshAccess()
        vm.openSearch()
        vm.onQueryChange("rep")
        val entry = vm.state.value.searchResults.single()
        vm.openSearchResult(entry)
        assertEquals(listOf("rep"), vm.state.value.recentSearches)
        assertEquals(Route.Reader(entry.path), vm.state.value.route)
    }

    @Test
    fun editorStateDirtySemantics() {
        val fresh = EditorState()
        assertFalse(fresh.dirty)
        assertTrue(fresh.copy(title = "改名").dirty)
        assertTrue(fresh.copy(content = "内容").dirty)
        assertFalse(fresh.copy(saving = true, content = "内容").dirty)
        assertFalse(fresh.copy(loading = true, content = "内容").dirty)
        assertFalse(fresh.copy(content = "原文", initialContent = "原文").dirty)
        val existing = EditorState(path = "/root/a.txt", title = "a.txt", content = "原文", initialTitle = "a.txt", initialContent = "原文")
        assertFalse(existing.dirty)
        assertTrue(existing.copy(content = "改过").dirty)
    }

    // ---------- PDF 工具 ----------

    private fun pdfToolFiles(repo: FakeRepository, vararg pages: Pair<String, Int>): FakeDocumentFiles =
        FakeDocumentFiles(repo) { 3_000L }.apply {
            appDir = this@RedesignViewModelTest.appDir
            pages.forEach { (path, count) -> pageCounts[path] = PdfPageCountResult.Ok(count) }
        }

    @Test
    fun pdfMergeOrdersSourcesAndReturnsHomeOnSuccess() {
        val repo = FakeRepository()
        val a = doc("a.pdf", modifiedAt = 100)
        val b = doc("b.pdf", modifiedAt = 200)
        repo.publish(listOf(a, b))
        val files = pdfToolFiles(repo, a.path to 2, b.path to 3)
        val vm = newViewModel(repository = repo, files = files)
        vm.refreshAccess()
        val scanBefore = repo.scanCalls

        vm.openPdfTools(PdfToolMode.MERGE, paths = listOf(a.path, b.path))
        assertEquals(Route.PdfTools, vm.state.value.route)
        val tools = vm.state.value.pdfTools!!
        assertEquals(listOf(a.path, b.path), tools.sources.map { it.path })
        assertEquals(5, tools.totalPages)

        vm.movePdfToolSource(1, -1)
        assertEquals(listOf(b.path, a.path), vm.state.value.pdfTools!!.sources.map { it.path })

        files.mergeHandler = { _, _ ->
            val entry = files.addDoc("$appDir/b-合并.pdf", "pdf", 3_000L)
            FileOpResult.Success(entry.path, entry.name)
        }
        vm.runPdfMerge()
        assertEquals(listOf(listOf(b.path, a.path) to null as String?), files.mergeCalls)
        assertEquals(Route.Home, vm.state.value.route)
        assertEquals(HomeTab.RECENT, vm.state.value.tab)
        assertNull(vm.state.value.pdfTools)
        assertEquals("已合并为：b-合并.pdf（我的文档）", vm.state.value.message)
        assertTrue(repo.scanCalls > scanBefore)
        assertTrue(vm.state.value.documents.any { it.name == "b-合并.pdf" })
    }

    @Test
    fun pdfMergeRequiresTwoSourcesAndReportsFailure() {
        val repo = FakeRepository()
        val a = doc("a.pdf", modifiedAt = 100)
        repo.publish(listOf(a))
        val files = pdfToolFiles(repo, a.path to 2)
        val vm = newViewModel(repository = repo, files = files)
        vm.refreshAccess()

        vm.openPdfTools(PdfToolMode.MERGE, paths = listOf(a.path))
        vm.runPdfMerge()
        assertEquals("请至少添加 2 个 PDF 文件再合并", vm.state.value.message)
        assertTrue(files.mergeCalls.isEmpty())

        vm.addPdfToolUris(listOf("content://pdf/b"))
        assertTrue(files.stageCalls.isNotEmpty())
        assertEquals(Route.PdfTools, vm.state.value.route)
    }

    @Test
    fun pdfToolsRejectEncryptedAndUnreadableInputs() {
        val repo = FakeRepository()
        val enc = doc("enc.pdf", modifiedAt = 100)
        val bad = doc("bad.pdf", modifiedAt = 200)
        repo.publish(listOf(enc, bad))
        val files = FakeDocumentFiles(repo) { 3_000L }.apply {
            pageCounts[enc.path] = PdfPageCountResult.Encrypted
            pageCounts[bad.path] = PdfPageCountResult.Unreadable
        }
        val vm = newViewModel(repository = repo, files = files)
        vm.refreshAccess()

        vm.openPdfTools(PdfToolMode.MERGE, paths = listOf(enc.path))
        assertEquals("enc.pdf 已加密或受密码保护，暂不支持合并 / 拆分", vm.state.value.message)
        assertTrue(vm.state.value.pdfTools!!.sources.isEmpty())
        assertFalse(vm.state.value.pdfTools!!.busy)

        vm.openPdfTools(PdfToolMode.SPLIT, paths = listOf(bad.path))
        assertEquals("bad.pdf 已损坏或不是有效的 PDF 文件", vm.state.value.message)
        assertTrue(vm.state.value.pdfTools!!.sources.isEmpty())
    }

    @Test
    fun pdfSplitParsesRangeAndEveryPage() {
        val repo = FakeRepository()
        val a = doc("a.pdf", modifiedAt = 100)
        repo.publish(listOf(a))
        val files = pdfToolFiles(repo, a.path to 5)
        val vm = newViewModel(repository = repo, files = files)
        vm.refreshAccess()
        files.splitHandler = { _, groups, _ ->
            PdfBatchResult.Success(
                groups.mapIndexed { index, _ -> FileOpResult.Success("$appDir/a_$index.pdf", "a_$index.pdf") },
            )
        }

        vm.openPdfTools(PdfToolMode.SPLIT, paths = listOf(a.path))
        vm.runPdfSplit("1-99")
        assertEquals("第 99 页超出范围：当前 PDF 共 5 页", vm.state.value.message)
        assertTrue(files.splitCalls.isEmpty())

        vm.runPdfSplit("1-3,5")
        assertEquals(listOf(listOf(0, 1, 2), listOf(4)), files.splitCalls.single().second)
        assertEquals("已将「a.pdf」拆分为 2 个文件（我的文档）", vm.state.value.message)
        assertEquals(Route.Home, vm.state.value.route)

        vm.openPdfTools(PdfToolMode.SPLIT, paths = listOf(a.path))
        vm.runPdfSplitEveryPage()
        assertEquals((0 until 5).map { listOf(it) }, files.splitCalls.last().second)
        assertEquals("已将「a.pdf」拆分为 5 个文件（我的文档）", vm.state.value.message)
    }

    @Test
    fun pdfExportImagesSupportsBlankRangeAndFormat() {
        val repo = FakeRepository()
        val a = doc("a.pdf", modifiedAt = 100)
        repo.publish(listOf(a))
        val files = pdfToolFiles(repo, a.path to 5)
        val vm = newViewModel(repository = repo, files = files)
        vm.refreshAccess()
        files.exportHandler = { _, pages, _, _ ->
            PdfBatchResult.Success(
                pages.mapIndexed { index, _ -> FileOpResult.Success("$appDir/a_$index.png", "a_$index.png") },
            )
        }

        vm.openPdfTools(PdfToolMode.EXPORT_IMAGES, paths = listOf(a.path))
        vm.runPdfExportImages("2-3", PdfImageFormat.JPEG)
        val call = files.exportCalls.single()
        assertEquals(listOf(1, 2), call.pages)
        assertEquals(PdfImageFormat.JPEG, call.format)
        assertNull(call.treeUri)
        assertEquals("已导出 2 张JPG图片（我的文档）", vm.state.value.message)

        vm.openPdfTools(PdfToolMode.EXPORT_IMAGES, paths = listOf(a.path))
        vm.runPdfExportImages("", PdfImageFormat.PNG)
        assertEquals((0 until 5).toList(), files.exportCalls.last().pages)
        assertEquals("已导出 5 张PNG图片（我的文档）", vm.state.value.message)

        vm.openPdfTools(PdfToolMode.EXPORT_IMAGES, paths = listOf(a.path))
        val callsBefore = files.exportCalls.size
        vm.runPdfExportImages("abc", PdfImageFormat.PNG)
        assertEquals(callsBefore, files.exportCalls.size)
        assertEquals(Route.PdfTools, vm.state.value.route)
    }

    @Test
    fun pdfToolsBackClearsStateAndSelectionFeedsMerge() {
        val repo = FakeRepository()
        val a = doc("a.pdf", modifiedAt = 100)
        val b = doc("b.pdf", modifiedAt = 200)
        val t = doc("c.txt", modifiedAt = 300)
        repo.publish(listOf(a, b, t))
        val files = pdfToolFiles(repo, a.path to 1, b.path to 2)
        val vm = newViewModel(repository = repo, files = files)
        vm.refreshAccess()

        vm.openPdfTools(PdfToolMode.MERGE, paths = listOf(a.path))
        vm.back()
        assertEquals(Route.Home, vm.state.value.route)
        assertNull(vm.state.value.pdfTools)

        vm.enterSelection()
        vm.selectPaths(listOf(a.path, b.path, t.path))
        vm.openPdfToolsForSelection()
        assertEquals(Route.PdfTools, vm.state.value.route)
        assertEquals(listOf(a.path, b.path), vm.state.value.pdfTools!!.sources.map { it.path })
        assertFalse(vm.state.value.selectionMode)

        vm.back()
        vm.enterSelection()
        vm.selectPaths(listOf(t.path))
        vm.openPdfToolsForSelection()
        assertEquals("请至少选择 1 个 PDF 文件", vm.state.value.message)
        assertEquals(Route.Home, vm.state.value.route)
    }

    @Test
    fun incomingPdfImportsSingleAndStagesMultiple() {
        val repo = FakeRepository()
        val files = FakeDocumentFiles(repo) { 3_000L }.apply {
            appDir = this@RedesignViewModelTest.appDir
            importHandler = { uri ->
                val entry = addDoc("$appDir/${uri.substringAfterLast('/')}.pdf", "pdf", 3_000L)
                pageCounts[entry.path] = PdfPageCountResult.Ok(2)
                FileOpResult.Success(entry.path, entry.name)
            }
        }
        val vm = newViewModel(repository = repo, files = files)
        vm.refreshAccess()

        vm.onIncomingUris(listOf("content://scan/one"))
        assertEquals("已导入：one.pdf", vm.state.value.message)
        assertEquals(Route.PdfReader("$appDir/one.pdf"), vm.state.value.route)

        vm.back()
        vm.onIncomingUris(listOf("content://scan/two", "content://scan/three"))
        assertEquals(Route.PdfTools, vm.state.value.route)
        assertEquals(PdfToolMode.MERGE, vm.state.value.pdfTools!!.mode)
        assertEquals(
            listOf("$appDir/two.pdf", "$appDir/three.pdf"),
            vm.state.value.pdfTools!!.sources.map { it.path },
        )
        assertTrue(vm.state.value.message!!.startsWith("已导入 2 个文件"))
    }

    @Test
    fun incomingPdfWaitsForAccessGrant() {
        val repo = FakeRepository().apply { granted = false }
        val files = FakeDocumentFiles(repo) { 3_000L }.apply {
            appDir = this@RedesignViewModelTest.appDir
            importHandler = { uri ->
                val entry = addDoc("$appDir/${uri.substringAfterLast('/')}.pdf", "pdf", 3_000L)
                FileOpResult.Success(entry.path, entry.name)
            }
        }
        val vm = newViewModel(repository = repo, files = files)
        vm.refreshAccess()
        assertFalse(vm.state.value.hasAccess)

        vm.onIncomingUris(listOf("content://scan/x"))
        assertTrue(files.importUris.isEmpty())

        repo.granted = true
        vm.refreshAccess()
        assertEquals(listOf("content://scan/x"), files.importUris)
        assertEquals("已导入：x.pdf", vm.state.value.message)
    }
}
