package com.zenkit.documents.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zenkit.documents.data.DocumentShare
import com.zenkit.documents.data.ShareResult
import com.zenkit.documents.domain.DocumentKind
import com.zenkit.documents.domain.DocumentMutations
import com.zenkit.documents.domain.DocumentNaming
import com.zenkit.documents.domain.DocumentSourceClassifier
import com.zenkit.documents.ui.components.AccentPillButton
import com.zenkit.documents.ui.components.DocIcon
import com.zenkit.documents.ui.components.DocIconKind
import com.zenkit.documents.ui.components.DocumentsBackdrop
import com.zenkit.documents.ui.components.DocumentsLoading
import com.zenkit.documents.ui.components.DocumentsSnackbarHost
import com.zenkit.documents.ui.components.EmptyState
import com.zenkit.documents.ui.components.HeaderIconButton
import com.zenkit.documents.ui.components.RecentCard
import com.zenkit.documents.ui.components.SecondaryPillButton
import com.zenkit.documents.ui.components.ThinDivider
import com.zenkit.documents.ui.components.pressClickable
import com.zenkit.documents.ui.theme.DocumentsShapes
import com.zenkit.documents.ui.theme.LocalDocumentsPalette

/**
 * 首页外壳：大标题 + 右上角搜索 / 更多按钮，底部胶囊 Tab（最近 / 工具 / 管理），
 * 右下角蓝色「+」新建按钮，内容区按 Tab 切换。
 */
@Composable
fun HomeScreen(
    state: DocumentsUiState,
    snackbarHostState: SnackbarHostState,
    viewModel: DocumentsViewModel,
) {
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importDocument(it.toString()) }
    }
    val textPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.convertTextToPdf(it.toString()) }
    }
    val imagePdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.convertImagesToPdf(uris.map { it.toString() })
    }
    val pdfMergeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.openPdfTools(PdfToolMode.MERGE, uris = uris.map { it.toString() })
    }
    var pendingPdfMode by remember { mutableStateOf(PdfToolMode.SPLIT) }
    val pdfSingleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.openPdfTools(pendingPdfMode, uris = listOf(it.toString())) }
    }
    var newSheetOpen by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current

    DocumentsBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { DocumentsSnackbarHost(snackbarHostState) },
            bottomBar = {
                if (state.selectionMode) {
                    SelectionActionBar(
                        count = state.selectedPaths.size,
                        movableCount = state.documents.count {
                            it.path in state.selectedPaths && DocumentMutations.canMoveToAppDir(it.path, state.storageRoot)
                        },
                        pdfCount = state.documents.count {
                            it.path in state.selectedPaths && it.kind == DocumentKind.PDF
                        },
                        onMoveToAppDir = viewModel::moveSelectedToAppDir,
                        onPdfMerge = viewModel::openPdfToolsForSelection,
                        onDelete = viewModel::deleteSelected,
                        onShare = {
                            val entries = state.documents.filter { it.path in state.selectedPaths }
                            when (DocumentShare.shareMultiple(context, entries)) {
                                ShareResult.LAUNCHED -> viewModel.exitSelection()
                                ShareResult.MISSING -> viewModel.showMessage("选中的文件已不存在")
                                ShareResult.NO_APP -> viewModel.showMessage("没有可用于分享的应用")
                            }
                        },
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(bottom = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        PillTabBar(
                            current = state.tab,
                            onSelect = viewModel::selectTab,
                        )
                    }
                }
            },
            floatingActionButton = {
                if (!state.selectionMode) {
                    NewFab(onClick = { newSheetOpen = true })
                }
            },
            floatingActionButtonPosition = androidx.compose.material3.FabPosition.End,
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                if (state.selectionMode) {
                    val allSelected = state.categoryDocs.isNotEmpty() &&
                        state.categoryDocs.all { it.path in state.selectedPaths }
                    SelectionTopBar(
                        selectedCount = state.selectedPaths.size,
                        allSelected = allSelected,
                        onToggleAll = {
                            if (allSelected) {
                                viewModel.selectPaths(emptyList())
                            } else {
                                viewModel.selectPaths(state.categoryDocs.map { it.path })
                            }
                        },
                        onCancel = viewModel::exitSelection,
                    )
                } else {
                    HomeTopBar(
                        title = if (state.tab == HomeTab.RECENT) "文档" else state.tab.label,
                        menuOpen = menuOpen,
                        onSearch = viewModel::openSearch,
                        onMenuOpen = { menuOpen = true },
                        onMenuDismiss = { menuOpen = false },
                        onAbout = {
                            menuOpen = false
                            viewModel.openAbout()
                        },
                        onSettings = {
                            menuOpen = false
                            viewModel.openSettings()
                        },
                        onRefresh = {
                            menuOpen = false
                            viewModel.refresh()
                        },
                        onMultiSelect = {
                            menuOpen = false
                            viewModel.enterSelection()
                        },
                    )
                }
                when (state.tab) {
                    HomeTab.RECENT -> RecentTabContent(state, viewModel)
                    HomeTab.TOOLS -> ToolsTabContent(
                        onTextToPdf = { textPdfLauncher.launch(arrayOf("*/*")) },
                        onImagesToPdf = { imagePdfLauncher.launch(arrayOf("image/*")) },
                        onPdfMerge = { pdfMergeLauncher.launch(arrayOf("application/pdf")) },
                        onPdfSplit = {
                            pendingPdfMode = PdfToolMode.SPLIT
                            pdfSingleLauncher.launch(arrayOf("application/pdf"))
                        },
                        onPdfExport = {
                            pendingPdfMode = PdfToolMode.EXPORT_IMAGES
                            pdfSingleLauncher.launch(arrayOf("application/pdf"))
                        },
                    )
                    HomeTab.MANAGE -> ManageTabContent(state, viewModel)
                }
            }
        }
        if (newSheetOpen) {
            NewDocumentSheet(
                onDismiss = { newSheetOpen = false },
                onNewText = {
                    newSheetOpen = false
                    viewModel.openNewText()
                },
                onImport = {
                    newSheetOpen = false
                    importLauncher.launch(arrayOf("*/*"))
                },
            )
        }
    }
}

@Composable
private fun HomeTopBar(
    title: String,
    menuOpen: Boolean,
    onSearch: () -> Unit,
    onMenuOpen: () -> Unit,
    onMenuDismiss: () -> Unit,
    onAbout: () -> Unit,
    onSettings: () -> Unit,
    onRefresh: () -> Unit,
    onMultiSelect: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 10.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLarge,
            color = palette.text,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        HeaderIconButton(
            icon = DocIconKind.Search,
            contentDescription = "搜索",
            onClick = onSearch,
        )
        Spacer(Modifier.width(4.dp))
        Box {
            HeaderIconButton(
                icon = DocIconKind.More,
                contentDescription = "更多",
                onClick = onMenuOpen,
            )
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = onMenuDismiss,
                containerColor = palette.surfaceHigh,
                shape = DocumentsShapes.Card,
            ) {
                DropdownMenuItem(
                    text = { Text("多选文档", color = palette.text) },
                    onClick = onMultiSelect,
                )
                DropdownMenuItem(
                    text = { Text("关于文档", color = palette.text) },
                    onClick = onAbout,
                )
                DropdownMenuItem(
                    text = { Text("阅读设置", color = palette.text) },
                    onClick = onSettings,
                    leadingIcon = {
                        DocIcon(
                            kind = DocIconKind.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = palette.muted,
                        )
                    },
                )
                DropdownMenuItem(
                    text = { Text("重新扫描", color = palette.text) },
                    onClick = onRefresh,
                    leadingIcon = {
                        DocIcon(
                            kind = DocIconKind.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = palette.muted,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun SelectionTopBar(
    selectedCount: Int,
    allSelected: Boolean,
    onToggleAll: () -> Unit,
    onCancel: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "已选 $selectedCount 项",
            style = MaterialTheme.typography.headlineSmall,
            color = palette.text,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (allSelected) "取消全选" else "全选",
            style = MaterialTheme.typography.labelLarge,
            color = palette.accentText,
            modifier = Modifier
                .pressClickable(role = Role.Button, pressedScale = 0.94f, onClick = onToggleAll)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            maxLines = 1,
        )
        Text(
            text = "完成",
            style = MaterialTheme.typography.labelLarge,
            color = palette.accentText,
            modifier = Modifier
                .pressClickable(role = Role.Button, pressedScale = 0.94f, onClick = onCancel)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            maxLines = 1,
        )
    }
}

@Composable
private fun SelectionActionBar(
    count: Int,
    movableCount: Int,
    pdfCount: Int,
    onMoveToAppDir: () -> Unit,
    onPdfMerge: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SecondaryPillButton(
            text = if (movableCount > 0) "移到「我的文档」($movableCount)" else "移到「我的文档」",
            onClick = onMoveToAppDir,
            enabled = movableCount > 0,
            modifier = Modifier.fillMaxWidth(),
        )
        if (pdfCount > 0) {
            SecondaryPillButton(
                text = "合并 PDF($pdfCount)",
                onClick = onPdfMerge,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SecondaryPillButton(
                text = "移入回收站",
                onClick = onDelete,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            AccentPillButton(
                text = if (count > 0) "分享($count)" else "分享",
                onClick = onShare,
                enabled = count > 0,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

// ---------- 最近 ----------

@Composable
private fun RecentTabContent(state: DocumentsUiState, viewModel: DocumentsViewModel) {
    val palette = LocalDocumentsPalette.current
    val now = System.currentTimeMillis()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 120.dp),
    ) {
        if (!state.selectionMode && state.favoriteDocs.isNotEmpty()) {
            item(key = "favorites") {
                Column(modifier = Modifier.padding(bottom = 14.dp)) {
                    Text(
                        text = "收藏",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.text,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(state.favoriteDocs, key = { "fav_${it.entry.path}" }) { item ->
                            RecentCard(
                                item = item,
                                now = now,
                                onClick = { viewModel.openDocument(item.entry) },
                            )
                        }
                    }
                }
            }
        }
        if (!state.selectionMode && state.recentDocs.isNotEmpty()) {
            item(key = "recentTimeline") {
                Column(modifier = Modifier.padding(bottom = 14.dp)) {
                    Text(
                        text = "最近阅读",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.text,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(state.recentDocs, key = { "recent_${it.entry.path}" }) { item ->
                            RecentCard(
                                item = item,
                                now = now,
                                onClick = { viewModel.openRecent(item) },
                            )
                        }
                    }
                }
            }
        }
        item(key = "meta") {
            Text(
                text = "共 ${state.categoryDocs.size} 项",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.muted,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
        item(key = "chips") {
            TypeChipRow(
                categories = state.availableCategories,
                selected = state.category,
                onSelect = viewModel::setCategory,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        when {
            !state.indexReady -> item(key = "loading") {
                DocumentsLoading(
                    text = if (state.scanning) "正在扫描本机文档…" else "正在准备文档索引…",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    skeletonCount = 5,
                )
            }

            state.documents.isEmpty() -> item(key = "empty") {
                EmptyState(
                    title = "还没有找到文档",
                    description = "把文档放到手机存储，或点右下角 + 新建 / 导入，就会出现在这里。",
                    modifier = Modifier.padding(top = 40.dp),
                    icon = DocIconKind.Document,
                )
            }

            state.categoryDocs.isEmpty() -> item(key = "emptyCategory") {
                EmptyState(
                    title = "没有此类文档",
                    description = "换一个类型看看，或点右下角 + 新建 / 导入。",
                    modifier = Modifier.padding(top = 40.dp),
                    icon = DocIconKind.Document,
                )
            }

            else -> {
                state.dateGroups.forEach { group ->
                    item(key = "header_${group.key}") {
                        DateGroupHeader(
                            group = group,
                            collapsed = group.key in state.collapsedDateKeys,
                            onToggle = { viewModel.toggleDateGroup(group.key) },
                        )
                    }
                    if (group.key !in state.collapsedDateKeys) {
                        items(group.documents, key = { it.path }) { entry ->
                            DocumentListRow(
                                entry = entry,
                                root = state.storageRoot,
                                now = now,
                                onClick = {
                                    if (state.selectionMode) {
                                        viewModel.toggleSelection(entry.path)
                                    } else {
                                        viewModel.openDocument(entry)
                                    }
                                },
                                onMore = { if (!state.selectionMode) viewModel.showInfo(entry) },
                                thumbPath = state.thumbs[entry.path],
                                onNeedThumbnail = viewModel::ensureThumbnail,
                                selected = if (state.selectionMode) entry.path in state.selectedPaths else null,
                            )
                        }
                    }
                }
            }
        }
        item(key = "note") {
            LocalOnlyNote(modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
        }
    }
}

// ---------- 工具 ----------

@Composable
private fun ToolsTabContent(
    onTextToPdf: () -> Unit,
    onImagesToPdf: () -> Unit,
    onPdfMerge: () -> Unit,
    onPdfSplit: () -> Unit,
    onPdfExport: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 8.dp, bottom = 120.dp),
    ) {
        Text(
            text = "本地离线工具",
            style = MaterialTheme.typography.titleMedium,
            color = palette.text,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "生成的 PDF 统一保存到「我的文档」目录。",
            style = MaterialTheme.typography.bodySmall,
            color = palette.muted,
        )
        Spacer(Modifier.height(14.dp))
        ToolCard(
            icon = DocIconKind.Pdf,
            title = "PDF 合并",
            description = "多选 PDF 按顺序合并为一个文件，可调整顺序，合前显示总页数。",
            actionLabel = "选择多个 PDF",
            onClick = onPdfMerge,
        )
        Spacer(Modifier.height(12.dp))
        ToolCard(
            icon = DocIconKind.Convert,
            title = "PDF 拆分",
            description = "按页码范围（如 1-3,5,7-9）拆出新文件，或每页拆成单独文件。",
            actionLabel = "选择 PDF",
            onClick = onPdfSplit,
        )
        Spacer(Modifier.height(12.dp))
        ToolCard(
            icon = DocIconKind.Image,
            title = "PDF 转图片",
            description = "把 PDF 页面导出为 PNG / JPG 图片，可选页码范围，产物可搜索可打开。",
            actionLabel = "选择 PDF",
            onClick = onPdfExport,
        )
        Spacer(Modifier.height(12.dp))
        ToolCard(
            icon = DocIconKind.Convert,
            title = "文本 / Markdown 转 PDF",
            description = "选择 txt、md 等文本文件，按 A4 分页离线生成 PDF，中文与折行自动适配。",
            actionLabel = "选择文本文件",
            onClick = onTextToPdf,
        )
        Spacer(Modifier.height(12.dp))
        ToolCard(
            icon = DocIconKind.Image,
            title = "图片转 PDF",
            description = "选择一张或多张图片，每张一页离线合成 PDF，自动居中缩放。",
            actionLabel = "选择图片",
            onClick = onImagesToPdf,
        )
        Spacer(Modifier.height(16.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = DocumentsShapes.Card,
            color = palette.surfaceAlt,
            border = BorderStroke(1.dp, palette.hairline),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "全部工具在本机离线完成，不联网、不上传文件。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.text,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "扫描文档、去手写、云转换、AI 摘要 / 翻译等需要联网或第三方服务的能力不在此提供。",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        LocalOnlyNote()
    }
}

// ---------- 管理 ----------

@Composable
private fun ManageTabContent(state: DocumentsUiState, viewModel: DocumentsViewModel) {
    val palette = LocalDocumentsPalette.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 120.dp),
    ) {
        item(key = "meta") {
            Text(
                text = "共 ${state.documents.size} 项，来自 ${state.sourceGroups.size} 个来源",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.muted,
            )
        }
        item(key = "created") {
            Spacer(Modifier.height(12.dp))
            CreatedDocsCard(
                docs = state.createdDocs,
                onOpen = viewModel::openDocument,
                onCreate = viewModel::openNewText,
                thumbs = state.thumbs,
                onNeedThumbnail = viewModel::ensureThumbnail,
            )
        }
        item(key = "sourceTitle") {
            Text(
                text = "来源",
                style = MaterialTheme.typography.titleMedium,
                color = palette.text,
                modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
            )
        }
        item(key = "sources") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = DocumentsShapes.Card,
                color = palette.surface,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    if (state.sourceGroups.isEmpty()) {
                        Text(
                            text = "还没有扫描到来源目录，点右上角菜单重新扫描。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.muted,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        )
                    } else {
                        state.sourceGroups.forEachIndexed { index, group ->
                            if (index > 0) {
                                Box(modifier = Modifier.padding(start = 66.dp)) { ThinDivider() }
                            }
                            SourceRow(
                                sourceKey = group.key,
                                label = group.label,
                                count = group.documents.size,
                                onClick = { viewModel.openSource(group.key) },
                            )
                        }
                    }
                    Box(modifier = Modifier.padding(start = 66.dp)) { ThinDivider() }
                    SourceRow(
                        sourceKey = "recycle",
                        label = "最近删除",
                        count = state.recycle.size,
                        onClick = viewModel::openRecycleBin,
                        onClear = if (state.recycle.isNotEmpty()) viewModel::clearRecycle else null,
                    )
                }
            }
        }
        item(key = "appDir") {
            Text(
                text = "新建与导入的文档保存在：内部存储 / Documents / ${DocumentNaming.APP_DIR_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                modifier = Modifier.padding(top = 10.dp, start = 4.dp, end = 4.dp),
            )
        }
        item(key = "note") {
            LocalOnlyNote(modifier = Modifier.padding(top = 18.dp))
        }
    }
}

internal fun sourceLabel(state: DocumentsUiState, key: String): String {
    state.sourceGroups.firstOrNull { it.key == key }?.label?.let { return it }
    return when (key) {
        DocumentSourceClassifier.KEY_DOWNLOAD -> "下载"
        DocumentSourceClassifier.KEY_WECHAT -> "微信"
        DocumentSourceClassifier.KEY_QQ -> "QQ"
        DocumentSourceClassifier.KEY_BLUETOOTH -> "蓝牙"
        DocumentSourceClassifier.KEY_DOCUMENTS -> "文档"
        DocumentSourceClassifier.KEY_APP -> "我的文档"
        DocumentSourceClassifier.KEY_OTHER -> "其他"
        else -> key.substringAfter("other:", key)
    }
}
