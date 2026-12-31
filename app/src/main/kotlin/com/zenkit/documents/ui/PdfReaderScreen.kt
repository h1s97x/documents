package com.zenkit.documents.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.zenkit.documents.data.DocumentShare
import com.zenkit.documents.data.PdfSession
import com.zenkit.documents.data.ShareResult
import com.zenkit.documents.domain.DocumentPath
import com.zenkit.documents.domain.PdfOutlineItem
import com.zenkit.documents.domain.PdfPageJump
import com.zenkit.documents.domain.PdfPageText
import com.zenkit.documents.domain.PdfSearch
import com.zenkit.documents.domain.PdfSearchHit
import com.zenkit.documents.ui.components.AccentPillButton
import com.zenkit.documents.ui.components.DocIconKind
import com.zenkit.documents.ui.components.DocumentsBackdrop
import com.zenkit.documents.ui.components.EmptyState
import com.zenkit.documents.ui.components.HeaderIconButton
import com.zenkit.documents.ui.components.SearchField
import com.zenkit.documents.ui.components.SecondaryPillButton
import com.zenkit.documents.ui.components.pressClickable
import com.zenkit.documents.ui.theme.DocumentsShapes
import com.zenkit.documents.ui.theme.LocalDocumentsPalette
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File

/**
 * PDF 阅读器：用系统 PdfRenderer（经 [PdfSession] 串行渲染）在横向分页里逐页查看位图，
 * 右上角可展开页内文字搜索，命中片段以芯片列出，点击跳转到对应页。
 */
@Composable
fun PdfReaderScreen(
    state: DocumentsUiState,
    viewModel: DocumentsViewModel,
) {
    val palette = LocalDocumentsPalette.current
    val path = (state.route as? Route.PdfReader)?.path ?: return
    val title = remember(path) {
        state.documents.firstOrNull { it.path == path }?.name ?: DocumentPath.nameOf(path)
    }

    // 同步打开：首帧即可拿到页数，才能按上次阅读位置直接定位到对应页
    val session = remember(path) { PdfSession.open(File(path)) }
    DisposableEffect(session) {
        onDispose { session?.close() }
    }

    var searchOpen by remember(path) { mutableStateOf(false) }
    var jumpOpen by remember(path) { mutableStateOf(false) }
    var outlineOpen by remember(path) { mutableStateOf(false) }
    var textOpen by remember(path) { mutableStateOf(false) }
    val initialPage = session?.let { opened ->
        (state.resumePosition?.page ?: 0).coerceIn(0, (opened.pageCount - 1).coerceAtLeast(0))
    } ?: 0
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { session?.pageCount ?: 0 })
    val scope = rememberCoroutineScope()

    // 翻页停稳后记录页码；离开阅读器时再按当前页补记一次
    LaunchedEffect(pagerState, path) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page -> viewModel.onPdfPageChanged(path, page) }
    }
    DisposableEffect(path) {
        onDispose { viewModel.onPdfPageChanged(path, pagerState.currentPage) }
    }

    DocumentsBackdrop {
        Column(modifier = Modifier.fillMaxSize()) {
            PdfTopBar(
                title = title,
                searchOpen = searchOpen,
                onBack = viewModel::back,
                onOutline = { outlineOpen = true },
                onText = { textOpen = true },
                onInfo = { viewModel.showInfoForPath(path) },
                onTools = { mode -> viewModel.openPdfTools(mode, paths = listOf(path)) },
                onToggleSearch = {
                    searchOpen = !searchOpen
                    if (!searchOpen) viewModel.onPdfQueryChange("")
                },
            )
            if (searchOpen) {
                PdfSearchPanel(
                    pdfSearch = state.pdfSearch,
                    onQueryChange = viewModel::onPdfQueryChange,
                    onHitClick = { hit ->
                        scope.launch { pagerState.animateScrollToPage(hit.pageIndex.coerceIn(0, (pagerState.pageCount - 1).coerceAtLeast(0))) }
                    },
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val current = session
                when {
                    current == null -> EmptyState(
                        title = "无法打开这个 PDF",
                        description = "文件可能已损坏、被密码保护或已被移动。可返回首页刷新后重试。",
                        icon = DocIconKind.Warning,
                        modifier = Modifier.align(Alignment.Center),
                    )

                    current.pageCount == 0 -> EmptyState(
                        title = "这个 PDF 没有页面",
                        description = "文件可能为空或内容已损坏。",
                        icon = DocIconKind.Warning,
                        modifier = Modifier.align(Alignment.Center),
                    )

                    else -> {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                            pageSpacing = 12.dp,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                        ) { pageIndex ->
                            PdfPage(
                                session = current,
                                index = pageIndex,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        PagePill(
                            current = pagerState.currentPage + 1,
                            total = current.pageCount,
                            onClick = { jumpOpen = true },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 6.dp),
                        )
                    }
                }
                // 护眼模式：叠加一层很淡的暖色滤光，不拦截翻页与缩放触摸
                if (state.eyeCare && session != null) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(Color(0x18F5B85A)),
                    )
                }
            }
        }
    }

    if (jumpOpen && session != null && session.pageCount > 0) {
        PdfJumpDialog(
            current = pagerState.currentPage + 1,
            total = session.pageCount,
            onJump = { pageIndex ->
                jumpOpen = false
                scope.launch { pagerState.animateScrollToPage(pageIndex) }
            },
            onDismiss = { jumpOpen = false },
        )
    }

    if (textOpen && session != null && session.pageCount > 0) {
        PdfTextSheet(
            title = title,
            pageIndex = pagerState.currentPage,
            pageCount = session.pageCount,
            pages = state.pdfPages,
            onDismiss = { textOpen = false },
        )
    }

    if (outlineOpen && session != null && session.pageCount > 0) {
        PdfOutlineSheet(
            outline = state.pdfOutline,
            session = session,
            currentPage = pagerState.currentPage,
            onJump = { pageIndex ->
                outlineOpen = false
                scope.launch {
                    pagerState.animateScrollToPage(pageIndex.coerceIn(0, (pagerState.pageCount - 1).coerceAtLeast(0)))
                }
            },
            onDismiss = { outlineOpen = false },
        )
    }
}

/** 跳页输入弹窗：只接受 1..total 的页码，输入非法时禁用跳转并提示范围。 */
@Composable
private fun PdfJumpDialog(
    current: Int,
    total: Int,
    onJump: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    var text by remember { mutableStateOf(current.toString()) }
    val focusRequester = remember { FocusRequester() }
    val target = PdfPageJump.parse(text, total)
    val invalid = text.isNotBlank() && target == null
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = DocumentsShapes.Panel,
            color = palette.surface,
            border = BorderStroke(1.dp, palette.hairline),
            shadowElevation = 8.dp,
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "跳转到页面",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.text,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "当前第 $current 页，共 $total 页",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                )
                Spacer(Modifier.height(14.dp))
                val outline = when {
                    invalid -> palette.danger.copy(alpha = 0.7f)
                    target != null -> palette.accent.copy(alpha = 0.6f)
                    else -> palette.hairline
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(DocumentsShapes.Pill)
                        .background(palette.surfaceAlt)
                        .border(1.5.dp, outline, DocumentsShapes.Pill)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        value = text,
                        onValueChange = { value ->
                            text = value.filter { it.isDigit() || it in '\uFF10'..'\uFF19' }.take(9)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.text),
                        cursorBrush = SolidColor(palette.accent),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Go,
                        ),
                        keyboardActions = KeyboardActions(
                            onGo = { target?.let(onJump) },
                        ),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (invalid) "请输入 1 到 $total 之间的页码" else "输入页码后点击跳转",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (invalid) palette.danger else palette.muted,
                    modifier = Modifier.padding(start = 4.dp),
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SecondaryPillButton(
                        text = "取消",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    AccentPillButton(
                        text = "跳转",
                        onClick = { target?.let(onJump) },
                        enabled = target != null,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfTopBar(
    title: String,
    searchOpen: Boolean,
    onBack: () -> Unit,
    onOutline: () -> Unit,
    onText: () -> Unit,
    onInfo: () -> Unit,
    onTools: (PdfToolMode) -> Unit,
    onToggleSearch: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    var toolsMenuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HeaderIconButton(
            icon = DocIconKind.Back,
            contentDescription = "返回",
            onClick = onBack,
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "PDF 文档",
                style = MaterialTheme.typography.labelSmall,
                color = palette.muted,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(4.dp))
        HeaderIconButton(
            icon = DocIconKind.List,
            contentDescription = "目录与页面缩略图",
            onClick = onOutline,
        )
        Spacer(Modifier.width(4.dp))
        HeaderIconButton(
            icon = DocIconKind.Text,
            contentDescription = "选择并复制本页文字",
            onClick = onText,
        )
        Spacer(Modifier.width(4.dp))
        Box {
            HeaderIconButton(
                icon = DocIconKind.Convert,
                contentDescription = "PDF 工具",
                onClick = { toolsMenuOpen = true },
            )
            DropdownMenu(
                expanded = toolsMenuOpen,
                onDismissRequest = { toolsMenuOpen = false },
                containerColor = palette.surfaceHigh,
                shape = DocumentsShapes.Card,
            ) {
                DropdownMenuItem(
                    text = { Text("拆分此 PDF", color = palette.text) },
                    onClick = {
                        toolsMenuOpen = false
                        onTools(PdfToolMode.SPLIT)
                    },
                )
                DropdownMenuItem(
                    text = { Text("导出为图片", color = palette.text) },
                    onClick = {
                        toolsMenuOpen = false
                        onTools(PdfToolMode.EXPORT_IMAGES)
                    },
                )
                DropdownMenuItem(
                    text = { Text("合并其他 PDF…", color = palette.text) },
                    onClick = {
                        toolsMenuOpen = false
                        onTools(PdfToolMode.MERGE)
                    },
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        HeaderIconButton(
            icon = DocIconKind.Info,
            contentDescription = "文件信息",
            onClick = onInfo,
        )
        Spacer(Modifier.width(4.dp))
        HeaderIconButton(
            icon = DocIconKind.Search,
            contentDescription = if (searchOpen) "关闭搜索" else "搜索 PDF 内容",
            onClick = onToggleSearch,
            tint = if (searchOpen) palette.onAccent else palette.text,
            background = if (searchOpen) palette.accent else palette.surfaceHigh,
        )
    }
}

/** 目录与页面缩略图弹层：有 PDF 大纲时按层级列出并跳转，没有目录时降级为页面缩略图网格。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PdfOutlineSheet(
    outline: List<PdfOutlineItem>,
    session: PdfSession,
    currentPage: Int,
    onJump: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surface,
        contentColor = palette.text,
        scrimColor = palette.scrim,
        shape = DocumentsShapes.Sheet,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(DocumentsShapes.Pill)
                    .background(palette.muted.copy(alpha = 0.35f)),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 16.dp),
        ) {
            Text(
                text = "目录",
                style = MaterialTheme.typography.titleLarge,
                color = palette.text,
            )
            Spacer(Modifier.height(4.dp))
            if (outline.isNotEmpty()) {
                Text(
                    text = "共 ${outline.size} 个条目，点击跳转到对应页",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp),
                ) {
                    itemsIndexed(
                        items = outline,
                        key = { index, item -> "$index-${item.pageIndex}-${item.title}" },
                    ) { _, item ->
                        PdfOutlineRow(
                            item = item,
                            selected = item.pageIndex == currentPage,
                            onClick = { onJump(item.pageIndex) },
                        )
                    }
                }
            } else {
                Text(
                    text = "这个 PDF 没有目录，浏览页面缩略图",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                )
                Spacer(Modifier.height(10.dp))
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(count = session.pageCount) { index ->
                        PdfThumbGridItem(
                            session = session,
                            index = index,
                            selected = index == currentPage,
                            onClick = { onJump(index) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfOutlineRow(
    item: PdfOutlineItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    val indent = (item.level.coerceIn(0, 5)) * 14
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = indent.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) palette.accentSoft else Color.Transparent)
            .pressClickable(role = Role.Button, pressedScale = 0.98f, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) palette.onAccentSoft else palette.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "第 ${item.pageIndex + 1} 页",
            style = MaterialTheme.typography.labelSmall,
            color = palette.muted,
            maxLines = 1,
        )
    }
}

private const val OUTLINE_THUMB_WIDTH_PX = 220

@Composable
private fun PdfThumbGridItem(
    session: PdfSession,
    index: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    var bitmap by remember(session, index) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(session, index) {
        bitmap = session.renderPage(index, OUTLINE_THUMB_WIDTH_PX)
    }
    val shape = RoundedCornerShape(10.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(shape)
            .background(palette.surfaceHigh)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) palette.accent else palette.hairline, shape)
            .pressClickable(role = Role.Button, pressedScale = 0.96f, onClick = onClick)
            .padding(6.dp),
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = "第 ${index + 1} 页",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
                    .clip(RoundedCornerShape(6.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = palette.accent,
                    strokeWidth = 2.dp,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "第 ${index + 1} 页",
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) palette.onAccentSoft else palette.muted,
            maxLines = 1,
        )
    }
}

/** 当前页文字面板：可长按选中部分文字复制，也可一键复制整页或经系统分享。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PdfTextSheet(
    title: String,
    pageIndex: Int,
    pageCount: Int,
    pages: List<String>?,
    onDismiss: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var hint by remember(pageIndex, pages) { mutableStateOf<String?>(null) }
    val text = PdfPageText.pageOf(pages, pageIndex)
    val clipboardText = PdfPageText.clipboardText(title, pageIndex, pageCount, text)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surface,
        contentColor = palette.text,
        scrimColor = palette.scrim,
        shape = DocumentsShapes.Sheet,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(DocumentsShapes.Pill)
                    .background(palette.muted.copy(alpha = 0.35f)),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 20.dp),
        ) {
            Text(
                text = "本页文字 · 第 ${pageIndex + 1} 页 / 共 $pageCount 页",
                style = MaterialTheme.typography.titleMedium,
                color = palette.text,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "长按正文可选中部分文字复制；文字来自 PDF 文字层，扫描件可能没有文字。",
                style = MaterialTheme.typography.labelSmall,
                color = palette.muted,
            )
            Spacer(Modifier.height(12.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 360.dp),
                shape = DocumentsShapes.Panel,
                color = palette.surfaceAlt,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                when {
                    pages == null -> Box(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                color = palette.accent,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "正在提取本页文字…",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.muted,
                            )
                        }
                    }

                    text.isEmpty() -> Box(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = PdfPageText.EMPTY_MESSAGE,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.muted,
                        )
                    }

                    else -> SelectionContainer {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.text,
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(14.dp),
                        )
                    }
                }
            }
            if (hint != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = hint.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.danger,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                AccentPillButton(
                    text = "复制整页",
                    enabled = clipboardText.isNotEmpty(),
                    onClick = {
                        val copied = copyPlainText(context, "PDF 页面文字", clipboardText)
                        hint = if (copied) {
                            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) "已复制本页文字" else null
                        } else {
                            "复制失败，请重试"
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                SecondaryPillButton(
                    text = "分享文字",
                    onClick = {
                        when (DocumentShare.shareText(context, "第 ${pageIndex + 1} 页文字", clipboardText)) {
                            ShareResult.LAUNCHED -> onDismiss()
                            ShareResult.MISSING -> hint = PdfPageText.EMPTY_MESSAGE
                            ShareResult.NO_APP -> hint = "没有可用于分享的应用"
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun copyPlainText(context: Context, label: String, text: String): Boolean {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    return runCatching { clipboard.setPrimaryClip(ClipData.newPlainText(label, text)) }.isSuccess
}

@Composable
private fun PdfSearchPanel(
    pdfSearch: PdfSearchState?,
    onQueryChange: (String) -> Unit,
    onHitClick: (PdfSearchHit) -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    val searching = pdfSearch?.searching == true
    val performed = pdfSearch?.performed == true
    val hits = pdfSearch?.hits.orEmpty()
    val noTextLayer = pdfSearch?.noTextLayer == true
    val queryText = pdfSearch?.query?.trim().orEmpty()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(tween(200)),
    ) {
        SearchField(
            value = pdfSearch?.query.orEmpty(),
            onValueChange = onQueryChange,
            hint = "搜索 PDF 中的文字",
            onClear = { onQueryChange("") },
            modifier = Modifier.padding(horizontal = 16.dp),
            requestFocus = true,
        )
        when {
            searching -> Row(
                modifier = Modifier.padding(start = 22.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    color = palette.accent,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "正在提取文字并搜索…",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                )
            }

            performed && hits.isNotEmpty() -> Column(modifier = Modifier.padding(top = 10.dp)) {
                val summary = if (hits.size >= PdfSearch.MAX_HITS) {
                    "共 ${hits.size} 处命中（仅显示前 ${PdfSearch.MAX_HITS} 处）"
                } else {
                    "共 ${hits.size} 处命中"
                }
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                    modifier = Modifier.padding(start = 22.dp, end = 22.dp, bottom = 6.dp),
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    itemsIndexed(
                        items = hits,
                        key = { index, hit -> "${hit.pageIndex}-$index" },
                    ) { _, hit ->
                        PdfHitChip(hit = hit, onClick = { onHitClick(hit) })
                    }
                }
            }

            performed && noTextLayer -> Text(
                text = "这个 PDF 没有可搜索的文字层（可能是扫描件或已加密）",
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 10.dp),
            )

            performed -> Text(
                text = "没有找到「$queryText」，换个关键词试试",
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 10.dp),
            )
        }
    }
}

@Composable
private fun PdfHitChip(
    hit: PdfSearchHit,
    onClick: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    Row(
        modifier = Modifier
            .clip(DocumentsShapes.Pill)
            .background(palette.surfaceHigh)
            .border(1.dp, palette.hairline, DocumentsShapes.Pill)
            .pressClickable(role = Role.Button, pressedScale = 0.95f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "第 ${hit.pageIndex + 1} 页",
            style = MaterialTheme.typography.labelSmall,
            color = palette.onAccentSoft,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = hit.snippet,
            style = MaterialTheme.typography.labelSmall,
            color = palette.body,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 220.dp),
        )
    }
}

@Composable
private fun PdfPage(
    session: PdfSession,
    index: Int,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    var bitmap by remember(session, index) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(session, index) { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier) {
        val widthPx = with(LocalDensity.current) {
            (maxWidth - 4.dp).roundToPx().coerceAtLeast(1)
        }
        LaunchedEffect(session, index, widthPx) {
            failed = false
            val rendered = session.renderPage(index, widthPx)
            if (rendered == null) {
                failed = true
            } else {
                bitmap = rendered
            }
        }
        val image = bitmap
        when {
            image != null -> ZoomablePage(
                image = image,
                pageNumber = index + 1,
                modifier = Modifier.fillMaxSize(),
            )

            failed -> Text(
                text = "第 ${index + 1} 页渲染失败",
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp),
            )

            else -> CircularProgressIndicator(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(26.dp),
                color = palette.accent,
                strokeWidth = 2.5.dp,
            )
        }
    }
}

private const val MAX_PDF_ZOOM = 3f
private const val DOUBLE_TAP_ZOOM = 2f

/**
 * 可缩放的一页 PDF：1x 时沿用纵向滚动查看整页；双指捏合或双击放大到 1–3x 后，
 * 单指拖动平移（横向不再触发翻页），缩回 1x 自动回到普通滚动。
 */
@Composable
private fun ZoomablePage(
    image: Bitmap,
    pageNumber: Int,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier.clipToBounds(),
    ) {
        val density = LocalDensity.current
        val viewportWidth = constraints.maxWidth.toFloat()
        val viewportHeight = constraints.maxHeight.toFloat()
        val topPadPx = with(density) { 8.dp.toPx() }
        val ratio = image.width.toFloat() / image.height.coerceAtLeast(1).toFloat()
        val baseHeight = viewportWidth / ratio
        val shape = RoundedCornerShape(10.dp)
        val pageWidth = maxWidth

        var scale by remember(image) { mutableFloatStateOf(1f) }
        var centerX by remember(image) { mutableFloatStateOf(viewportWidth / 2f) }
        var centerY by remember(image) { mutableFloatStateOf(baseHeight / 2f) }
        val scrollState = rememberScrollState()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(image, viewportWidth, viewportHeight, baseHeight) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var zooming = false
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val active = event.changes.count { it.pressed || it.previousPressed }
                            if (active >= 2) zooming = true
                            val currentScale = scale
                            if (zooming || currentScale > 1.001f) {
                                val zoomChange = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                if (currentScale <= 1.001f) {
                                    // 从 1x 进入缩放：以当前滚动位置对应的视图中心为起点
                                    centerX = viewportWidth / 2f
                                    centerY = (scrollState.value + viewportHeight / 2f - topPadPx)
                                        .coerceIn(0f, baseHeight)
                                }
                                val pannedX = centerX - pan.x / currentScale
                                val pannedY = centerY - pan.y / currentScale
                                val nextScale = (currentScale * zoomChange).coerceIn(1f, MAX_PDF_ZOOM)
                                val ox = centroid.x - viewportWidth / 2f
                                val oy = centroid.y - viewportHeight / 2f
                                // 捏合中心下的内容点缩放前后保持不动
                                val contentX = pannedX + ox / currentScale
                                val contentY = pannedY + oy / currentScale
                                var nextX = contentX - ox / nextScale
                                var nextY = contentY - oy / nextScale
                                val halfX = viewportWidth / (2f * nextScale)
                                nextX = nextX.coerceIn(halfX, (viewportWidth - halfX).coerceAtLeast(halfX))
                                if (baseHeight * nextScale <= viewportHeight) {
                                    nextY = baseHeight / 2f
                                } else {
                                    val halfY = viewportHeight / (2f * nextScale)
                                    nextY = nextY.coerceIn(halfY, baseHeight - halfY)
                                }
                                if (nextScale <= 1.001f) {
                                    val desired = (nextY - viewportHeight / 2f + topPadPx)
                                        .coerceIn(0f, scrollState.maxValue.toFloat())
                                    scale = 1f
                                    centerX = viewportWidth / 2f
                                    centerY = baseHeight / 2f
                                    scrollState.dispatchRawDelta(desired - scrollState.value)
                                } else {
                                    scale = nextScale
                                    centerX = nextX
                                    centerY = nextY
                                }
                                event.changes.forEach { if (it.position != it.previousPosition) it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .pointerInput(image, viewportWidth, viewportHeight, baseHeight) {
                    detectTapGestures(
                        onDoubleTap = { tap ->
                            if (scale <= 1.001f) {
                                val target = DOUBLE_TAP_ZOOM
                                val halfX = viewportWidth / (2f * target)
                                val contentX = tap.x
                                val contentY = scrollState.value + tap.y - topPadPx
                                centerX = contentX.coerceIn(halfX, (viewportWidth - halfX).coerceAtLeast(halfX))
                                centerY = if (baseHeight * target <= viewportHeight) {
                                    baseHeight / 2f
                                } else {
                                    val halfY = viewportHeight / (2f * target)
                                    contentY.coerceIn(halfY, baseHeight - halfY)
                                }
                                scale = target
                            } else {
                                val desired = (centerY - viewportHeight / 2f + topPadPx)
                                    .coerceIn(0f, scrollState.maxValue.toFloat())
                                scale = 1f
                                centerX = viewportWidth / 2f
                                centerY = baseHeight / 2f
                                scrollState.dispatchRawDelta(desired - scrollState.value)
                            }
                        },
                    )
                },
        ) {
            if (scale <= 1.001f) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(8.dp))
                    Image(
                        bitmap = image.asImageBitmap(),
                        contentDescription = "第 $pageNumber 页",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(ratio)
                            .shadow(6.dp, shape)
                            .clip(shape),
                    )
                    Spacer(Modifier.height(8.dp))
                }
            } else {
                Image(
                    bitmap = image.asImageBitmap(),
                    contentDescription = "第 $pageNumber 页",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .width(pageWidth)
                        .aspectRatio(ratio)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0f, 0f)
                            translationX = viewportWidth / 2f - centerX * scale
                            translationY = viewportHeight / 2f - centerY * scale
                        }
                        .shadow(6.dp, shape)
                        .clip(shape),
                )
            }
        }
    }
}

@Composable
private fun PagePill(
    current: Int,
    total: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    val fontScale = LocalDensity.current.fontScale
    Box(
        modifier = modifier
            .heightIn(min = scaledHeightDp(48, fontScale).dp)
            .clip(DocumentsShapes.Pill)
            .pressClickable(
                role = Role.Button,
                pressedScale = 0.94f,
                onClickLabel = "跳转到页面",
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = DocumentsShapes.Pill,
            color = palette.surfaceHigh,
            border = BorderStroke(1.dp, palette.hairline),
            shadowElevation = 4.dp,
        ) {
            AnimatedContent(
                targetState = "$current / $total",
                transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(100)) },
                label = "pagePill",
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            ) { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.text,
                    maxLines = 1,
                )
            }
        }
    }
}
