package com.zenkit.documents.ui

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zenkit.documents.data.PdfSession
import com.zenkit.documents.domain.DocumentPath
import com.zenkit.documents.domain.PdfSearchHit
import com.zenkit.documents.ui.components.DocIconKind
import com.zenkit.documents.ui.components.DocumentsBackdrop
import com.zenkit.documents.ui.components.EmptyState
import com.zenkit.documents.ui.components.HeaderIconButton
import com.zenkit.documents.ui.components.SearchField
import com.zenkit.documents.ui.components.pressClickable
import com.zenkit.documents.ui.theme.DocumentsShapes
import com.zenkit.documents.ui.theme.LocalDocumentsPalette
import java.io.File
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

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
                onInfo = { viewModel.showInfoForPath(path) },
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
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 12.dp),
                        )
                    }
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
    onInfo: () -> Unit,
    onToggleSearch: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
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
        Spacer(Modifier.width(8.dp))
        HeaderIconButton(
            icon = DocIconKind.Info,
            contentDescription = "文件信息",
            onClick = onInfo,
        )
        Spacer(Modifier.width(8.dp))
        HeaderIconButton(
            icon = DocIconKind.Search,
            contentDescription = if (searchOpen) "关闭搜索" else "搜索 PDF 内容",
            onClick = onToggleSearch,
            tint = if (searchOpen) palette.onAccent else palette.text,
            background = if (searchOpen) palette.accent else palette.surfaceHigh,
        )
    }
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

            performed && hits.isNotEmpty() -> LazyRow(
                modifier = Modifier.padding(top = 10.dp),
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
            image != null -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val shape = RoundedCornerShape(10.dp)
                Image(
                    bitmap = image.asImageBitmap(),
                    contentDescription = "第 ${index + 1} 页",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(image.width.toFloat() / image.height.coerceAtLeast(1).toFloat())
                        .shadow(6.dp, shape)
                        .clip(shape),
                )
            }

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

@Composable
private fun PagePill(
    current: Int,
    total: Int,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    Surface(
        modifier = modifier,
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
