package com.zenkit.documents.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.zenkit.documents.domain.DocumentKind
import com.zenkit.documents.domain.FontSizeSpec
import com.zenkit.documents.domain.MdBlock
import com.zenkit.documents.domain.MdFootnote
import com.zenkit.documents.domain.MdInline
import com.zenkit.documents.domain.MdListItem
import com.zenkit.documents.domain.MdTableAlign
import com.zenkit.documents.domain.TextEncoding
import com.zenkit.documents.domain.UnsupportedReason
import com.zenkit.documents.ui.components.DocIconKind
import com.zenkit.documents.ui.components.DocumentBadge
import com.zenkit.documents.ui.components.DocumentsBackdrop
import com.zenkit.documents.ui.components.DocumentsLoading
import com.zenkit.documents.ui.components.EmptyState
import com.zenkit.documents.ui.components.HeaderIconButton
import com.zenkit.documents.ui.components.RoundTextButton
import com.zenkit.documents.ui.components.SecondaryPillButton
import com.zenkit.documents.ui.components.ThinDivider
import com.zenkit.documents.ui.components.label
import com.zenkit.documents.ui.components.pressClickable
import com.zenkit.documents.ui.theme.DocumentsPalette
import com.zenkit.documents.ui.theme.DocumentsShapes
import com.zenkit.documents.ui.theme.LocalDocumentsPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

/**
 * 文本类文档阅读器：纯文本 / Markdown / DOCX 纯文本，以及旧版格式与其他格式的不支持提示。
 * 字号跟随首页「阅读设置」，底部展示识别出的编码与字号调节按钮。
 */
@Composable
fun ReaderScreen(
    state: DocumentsUiState,
    viewModel: DocumentsViewModel,
) {
    val palette = LocalDocumentsPalette.current
    val reader = state.reader
    val content = reader?.content
    val readable = content is ReaderContent.Text || content is ReaderContent.Markdown
    val path = reader?.path
    // 是否打开「选择文本编码」弹层
    var encodingPickerOpen by remember(path) { mutableStateOf(false) }
    // 每个文档一份滚动状态：首次进入用上次保存的偏移作为初始值
    val scrollState = rememberSaveable(path, saver = ScrollState.Saver) {
        ScrollState(initial = (state.resumePosition?.scroll ?: 0).coerceAtLeast(0))
    }
    // 滚动停稳 350ms 后记录位置；页面销毁时立即补记一次
    LaunchedEffect(path) {
        if (path == null) return@LaunchedEffect
        snapshotFlow { scrollState.value }
            .distinctUntilChanged()
            .collectLatest { value ->
                delay(350)
                viewModel.onTextScroll(path, value)
            }
    }
    DisposableEffect(path) {
        onDispose {
            if (path != null) viewModel.onTextScroll(path, scrollState.value)
        }
    }

    DocumentsBackdrop {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentColor = palette.text,
            topBar = {
                ReaderTopBar(
                    reader = reader,
                    onBack = viewModel::back,
                    onInfo = { reader?.let { viewModel.showInfoForPath(it.path) } },
                )
            },
            bottomBar = {
                if (readable) {
                    val encodingName = when (content) {
                        is ReaderContent.Text -> content.encodingName
                        is ReaderContent.Markdown -> content.encodingName
                    }
                    val truncated = when (content) {
                        is ReaderContent.Text -> content.truncated
                        is ReaderContent.Markdown -> content.truncated
                    }
                    ReaderBottomBar(
                        encodingName = encodingName,
                        truncated = truncated,
                        fontSizeSp = state.fontSizeSp,
                        onEncodingClick = { encodingPickerOpen = true },
                        onDecrease = viewModel::decreaseFontSize,
                        onIncrease = viewModel::increaseFontSize,
                    )
                }
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                when {
                    reader == null -> Unit
                    reader.loading || content == null -> DocumentsLoading(
                        text = "正在读取文档…",
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 16.dp),
                    )

                    content is ReaderContent.Unsupported -> UnsupportedView(
                        kind = reader.kind,
                        reason = content.reason,
                        modifier = Modifier.align(Alignment.Center),
                    )

                    content is ReaderContent.Text -> TextDocumentView(
                        content = content,
                        fontSizeSp = state.fontSizeSp,
                        lineHeightMultiplier = state.lineSpacing.multiplier,
                        scrollState = scrollState,
                    )

                    content is ReaderContent.Markdown -> MarkdownDocumentView(
                        blocks = content.blocks,
                        fontSizeSp = state.fontSizeSp,
                        lineHeightMultiplier = state.lineSpacing.multiplier,
                        scrollState = scrollState,
                    )

                    content is ReaderContent.Image -> ImageDocumentView(
                        path = content.path,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                // 护眼模式：在正文之上叠加一层很淡的暖色滤光，不拦截触摸与滚动
                if (state.eyeCare && readable) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(Color(0x18F5B85A)),
                    )
                }
                if (readable) {
                    ReadingProgressBar(
                        scrollState = scrollState,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
    if (encodingPickerOpen && readable) {
        val encodingName = when (content) {
            is ReaderContent.Text -> content.encodingName
            is ReaderContent.Markdown -> content.encodingName
        }
        EncodingPickerDialog(
            currentEncodingName = encodingName,
            selected = reader.encodingOverride,
            onSelect = { encoding ->
                encodingPickerOpen = false
                viewModel.setEncodingOverride(encoding)
            },
            onDismiss = { encodingPickerOpen = false },
        )
    }
}

@Composable
private fun ReaderTopBar(
    reader: ReaderState?,
    onBack: () -> Unit,
    onInfo: () -> Unit,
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
        if (reader != null) {
            Spacer(Modifier.width(10.dp))
            DocumentBadge(kind = reader.kind, size = 34.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = reader.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = reader.kind.label(),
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
        }
    }
}

@Composable
private fun ReaderBottomBar(
    encodingName: String?,
    truncated: Boolean,
    fontSizeSp: Int,
    onEncodingClick: () -> Unit,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    val fontScale = LocalDensity.current.fontScale
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (encodingName != null) {
                Box(
                    modifier = Modifier
                        .heightIn(min = scaledHeightDp(48, fontScale).dp)
                        .clip(DocumentsShapes.Pill)
                        .pressClickable(
                            role = Role.Button,
                            pressedScale = 0.94f,
                            onClickLabel = "切换文本编码",
                            onClick = onEncodingClick,
                        ),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Surface(
                        shape = DocumentsShapes.Pill,
                        color = palette.surfaceAlt,
                        border = BorderStroke(1.dp, palette.hairline),
                    ) {
                        Text(
                            text = "编码 $encodingName",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.body,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
            if (truncated) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "内容较长，仅显示前部分",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundTextButton(
                label = "A−",
                contentDescription = "减小字号",
                enabled = fontSizeSp > FontSizeSpec.MIN,
                onClick = onDecrease,
            )
            Text(
                text = "${fontSizeSp}sp",
                style = MaterialTheme.typography.labelMedium,
                color = palette.muted,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            RoundTextButton(
                label = "A+",
                contentDescription = "增大字号",
                enabled = fontSizeSp < FontSizeSpec.MAX,
                onClick = onIncrease,
            )
        }
    }
}

/** 手动切换文本编码弹层：「自动识别」加五种内置编码，单选后立即重新解码。 */
@Composable
private fun EncodingPickerDialog(
    currentEncodingName: String?,
    selected: TextEncoding?,
    onSelect: (TextEncoding?) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = DocumentsShapes.Panel,
            color = palette.surface,
            border = BorderStroke(1.dp, palette.hairline),
            shadowElevation = 18.dp,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
            ) {
                Text(
                    text = "选择文本编码",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.text,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (currentEncodingName != null) {
                        "当前按 $currentEncodingName 显示；识别有误时可手动指定编码重新解码。"
                    } else {
                        "识别有误时可手动指定编码重新解码。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                )
                Spacer(Modifier.height(12.dp))
                EncodingOptionRow(
                    title = "自动识别",
                    subtitle = "按 BOM、UTF-8、GB18030 等规则自动判断",
                    selected = selected == null,
                    onClick = { onSelect(null) },
                )
                TextEncoding.entries.forEach { encoding ->
                    EncodingOptionRow(
                        title = encoding.displayName,
                        subtitle = null,
                        selected = selected == encoding,
                        onClick = { onSelect(encoding) },
                    )
                }
                Spacer(Modifier.height(12.dp))
                SecondaryPillButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun EncodingOptionRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    val fontScale = LocalDensity.current.fontScale
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .heightIn(min = scaledHeightDp(48, fontScale).dp)
            .clip(DocumentsShapes.Inner)
            .background(if (selected) palette.surfaceAlt else Color.Transparent)
            .pressClickable(role = Role.RadioButton, pressedScale = 0.98f, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) palette.accentText else palette.text,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.muted,
                )
            }
        }
        if (selected) {
            Text(
                text = "✓",
                style = MaterialTheme.typography.titleMedium,
                color = palette.accentText,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

private sealed interface ImageLoad {
    data object Loading : ImageLoad

    data class Ready(val bitmap: ImageBitmap) : ImageLoad

    data object Failed : ImageLoad
}

private const val MAX_READER_IMAGE_SIDE = 2400

/** 图片阅读：按路径解码（按需降采样，避免大图 OOM），等比适配宽度并可上下滚动。 */
@Composable
private fun ImageDocumentView(
    path: String,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val image by produceState<ImageLoad>(initialValue = ImageLoad.Loading, key1 = path) {
        value = withContext(Dispatchers.IO) {
            val decoded = runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                var sample = 1
                while (bounds.outWidth / sample > MAX_READER_IMAGE_SIDE ||
                    bounds.outHeight / sample > MAX_READER_IMAGE_SIDE
                ) {
                    sample *= 2
                }
                BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
                    ?.asImageBitmap()
            }.getOrNull()
            if (decoded == null) ImageLoad.Failed else ImageLoad.Ready(decoded)
        }
    }
    when (val load = image) {
        ImageLoad.Loading -> Box(modifier = modifier, contentAlignment = Alignment.Center) {
            DocumentsLoading(
                text = "正在读取图片…",
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        ImageLoad.Failed -> Box(modifier = modifier, contentAlignment = Alignment.Center) {
            EmptyState(
                title = "无法读取这张图片",
                description = "文件可能已损坏或被移走，可返回首页刷新后重试。",
                icon = DocIconKind.Warning,
            )
        }

        is ImageLoad.Ready -> Column(
            modifier = modifier
                .verticalScroll(scrollState)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                bitmap = load.bitmap,
                contentDescription = "图片预览",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun UnsupportedView(
    kind: DocumentKind,
    reason: UnsupportedReason,
    modifier: Modifier = Modifier,
) {
    val (title, description) = when {
        kind == DocumentKind.OTHER && reason == UnsupportedReason.UNSUPPORTED_FORMAT ->
            "暂不支持预览此格式" to
                "此类格式暂不支持应用内查看，可返回首页查看文件信息，或使用其他应用打开。"
        reason == UnsupportedReason.LEGACY_DOC ->
            "旧版 Office 文档暂不支持预览" to
                "可将文件另存为 .docx / .rtf / .xlsx / .pptx 后再查看，或使用其他应用打开。"
        reason == UnsupportedReason.TOO_LARGE ->
            "文件过大，暂不支持预览" to
                "为保持流畅，应用内只读取有限大小的文档。可使用其他应用打开该文件。"
        else ->
            "无法读取该文档" to
                "文件可能已损坏、被移动，或内容无法识别。可返回首页刷新后重试。"
    }
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        EmptyState(
            title = title,
            description = description,
            icon = DocIconKind.Warning,
        )
    }
}

/** 阅读进度细条：贴在正文顶部，按滚动比例填充；文档不足一屏时不显示。 */
@Composable
private fun ReadingProgressBar(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    val maxValue = scrollState.maxValue
    if (maxValue <= 0 || maxValue == Int.MAX_VALUE) return
    Box(
        modifier = modifier
            .height(3.dp)
            .clip(DocumentsShapes.Pill)
            .background(palette.track)
            .drawBehind {
                val max = scrollState.maxValue
                if (max > 0) {
                    val fraction = (scrollState.value.toFloat() / max).coerceIn(0f, 1f)
                    if (fraction > 0f) {
                        drawRoundRect(
                            color = palette.accent,
                            size = Size(size.width * fraction, size.height),
                            cornerRadius = CornerRadius(size.height / 2f),
                        )
                    }
                }
            },
    )
}

@Composable
private fun TextDocumentView(
    content: ReaderContent.Text,
    fontSizeSp: Int,
    lineHeightMultiplier: Float,
    scrollState: ScrollState,
) {
    val palette = LocalDocumentsPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp),
    ) {
        SelectionContainer {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = DocumentsShapes.Panel,
                color = palette.surface,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                if (content.text.isEmpty()) {
                    Text(
                        text = "（空文档）",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.muted,
                        modifier = Modifier.padding(18.dp),
                    )
                } else {
                    Text(
                        text = content.text,
                        style = TextStyle(
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * lineHeightMultiplier).sp,
                            color = palette.body,
                        ),
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun MarkdownDocumentView(
    blocks: List<MdBlock>,
    fontSizeSp: Int,
    lineHeightMultiplier: Float,
    scrollState: ScrollState,
) {
    val palette = LocalDocumentsPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp),
    ) {
        SelectionContainer {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = DocumentsShapes.Panel,
                color = palette.surface,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (blocks.isEmpty()) {
                        Text(
                            text = "（空文档）",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.muted,
                        )
                    } else {
                        blocks.forEach { block ->
                            MarkdownBlockView(
                                block = block,
                                fontSizeSp = fontSizeSp,
                                lineHeightMultiplier = lineHeightMultiplier,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun MarkdownBlockView(
    block: MdBlock,
    fontSizeSp: Int,
    lineHeightMultiplier: Float,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    val bodySize = fontSizeSp.sp
    val bodyStyle = TextStyle(
        fontSize = bodySize,
        lineHeight = (fontSizeSp * lineHeightMultiplier).sp,
        color = palette.body,
    )
    when (block) {
        is MdBlock.Heading -> {
            val size = headingSize(block.level, fontSizeSp)
            val text = remember(block.inlines, size) { buildInline(block.inlines, palette, size.sp) }
            Text(
                text = text,
                style = TextStyle(
                    fontSize = size.sp,
                    lineHeight = (size * 1.35f).sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.text,
                ),
                modifier = modifier,
            )
        }

        is MdBlock.Paragraph -> {
            val text = remember(block.inlines, fontSizeSp) { buildInline(block.inlines, palette, bodySize) }
            Text(text = text, style = bodyStyle, modifier = modifier)
        }

        is MdBlock.BulletList -> MarkdownList(
            items = block.items,
            ordered = false,
            start = 1,
            fontSizeSp = fontSizeSp,
            lineHeightMultiplier = lineHeightMultiplier,
            modifier = modifier,
        )

        is MdBlock.OrderedList -> MarkdownList(
            items = block.items,
            ordered = true,
            start = block.start,
            fontSizeSp = fontSizeSp,
            lineHeightMultiplier = lineHeightMultiplier,
            modifier = modifier,
        )

        is MdBlock.Table -> MarkdownTable(
            block = block,
            fontSizeSp = fontSizeSp,
            lineHeightMultiplier = lineHeightMultiplier,
            modifier = modifier,
        )

        is MdBlock.Footnotes -> MarkdownFootnotes(
            items = block.items,
            fontSizeSp = fontSizeSp,
            lineHeightMultiplier = lineHeightMultiplier,
            modifier = modifier,
        )

        is MdBlock.CodeBlock -> {
            val codeSize = (fontSizeSp - 2).coerceAtLeast(10)
            Surface(
                modifier = modifier.fillMaxWidth(),
                shape = DocumentsShapes.Inner,
                color = palette.surfaceAlt,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Text(
                    text = block.code,
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = codeSize.sp,
                        lineHeight = (codeSize * 1.55f).sp,
                        color = palette.body,
                    ),
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp),
                )
            }
        }

        is MdBlock.Quote -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .clip(DocumentsShapes.Pill)
                        .background(palette.accent.copy(alpha = 0.65f)),
                )
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    block.blocks.forEach { child ->
                        MarkdownBlockView(
                            block = child,
                            fontSizeSp = fontSizeSp,
                            lineHeightMultiplier = lineHeightMultiplier,
                        )
                    }
                }
            }
        }

        MdBlock.Divider -> ThinDivider(modifier = modifier.padding(vertical = 4.dp))
    }
}

/** 无序 / 有序 / 任务列表：任务项用勾选框代替项目符号，嵌套子列表缩进并递归渲染。 */
@Composable
private fun MarkdownList(
    items: List<MdListItem>,
    ordered: Boolean,
    start: Int,
    fontSizeSp: Int,
    lineHeightMultiplier: Float,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    val bodySize = fontSizeSp.sp
    val bodyStyle = TextStyle(
        fontSize = bodySize,
        lineHeight = (fontSizeSp * lineHeightMultiplier).sp,
        color = palette.body,
    )
    val markerWidth = if (ordered) 28.dp else 20.dp
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEachIndexed { index, item ->
            Column {
                Row(verticalAlignment = Alignment.Top) {
                    val task = item.checked != null
                    val marker = when {
                        item.checked == true -> "☑"
                        item.checked == false -> "☐"
                        ordered -> "${start + index}."
                        else -> "•"
                    }
                    Text(
                        text = marker,
                        style = bodyStyle,
                        color = when {
                            task -> palette.accentText
                            ordered -> palette.muted
                            else -> palette.accentText
                        },
                        fontWeight = if (ordered || task) FontWeight.Normal else FontWeight.Bold,
                        modifier = Modifier.width(markerWidth),
                    )
                    val text = remember(item.inlines, fontSizeSp) { buildInline(item.inlines, palette, bodySize) }
                    Text(
                        text = text,
                        style = bodyStyle,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (item.children.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .padding(start = markerWidth, top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        item.children.forEach { child ->
                            MarkdownBlockView(
                                block = child,
                                fontSizeSp = fontSizeSp,
                                lineHeightMultiplier = lineHeightMultiplier,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 表格：表头加粗并铺抬升底色，各列等宽换行，单元格内支持行内格式。 */
@Composable
private fun MarkdownTable(
    block: MdBlock.Table,
    fontSizeSp: Int,
    lineHeightMultiplier: Float,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    val columns = maxOf(block.header.size, block.rows.maxOfOrNull { it.size } ?: 0)
    if (columns == 0) return
    val cellSp = (fontSizeSp - 1).coerceAtLeast(10)
    val cellSize = cellSp.sp
    val cellStyle = TextStyle(
        fontSize = cellSize,
        lineHeight = (cellSp * lineHeightMultiplier).sp,
        color = palette.body,
    )
    val aligns = block.alignments
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = DocumentsShapes.Inner,
        color = palette.surface,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Column {
            MarkdownTableRow(
                cells = block.header,
                columns = columns,
                aligns = aligns,
                isHeader = true,
                style = cellStyle,
                fontSizeSp = cellSp,
            )
            block.rows.forEach { row ->
                ThinDivider()
                MarkdownTableRow(
                    cells = row,
                    columns = columns,
                    aligns = aligns,
                    isHeader = false,
                    style = cellStyle,
                    fontSizeSp = cellSp,
                )
            }
        }
    }
}

@Composable
private fun MarkdownTableRow(
    cells: List<List<MdInline>>,
    columns: Int,
    aligns: List<MdTableAlign>,
    isHeader: Boolean,
    style: TextStyle,
    fontSizeSp: Int,
) {
    val palette = LocalDocumentsPalette.current
    val rowModifier = if (isHeader) {
        Modifier
            .fillMaxWidth()
            .background(palette.surfaceAlt)
    } else {
        Modifier.fillMaxWidth()
    }
    Row(modifier = rowModifier) {
        for (column in 0 until columns) {
            val alignment = when (aligns.getOrNull(column)) {
                MdTableAlign.CENTER -> Alignment.Center
                MdTableAlign.RIGHT -> Alignment.CenterEnd
                else -> Alignment.CenterStart
            }
            val inlines = cells.getOrNull(column).orEmpty()
            val text = remember(inlines, fontSizeSp) { buildInline(inlines, palette, style.fontSize) }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                contentAlignment = alignment,
            ) {
                Text(
                    text = text,
                    style = if (isHeader) style.copy(fontWeight = FontWeight.Bold, color = palette.text) else style,
                    textAlign = when (aligns.getOrNull(column)) {
                        MdTableAlign.CENTER -> TextAlign.Center
                        MdTableAlign.RIGHT -> TextAlign.End
                        else -> TextAlign.Start
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** 文末注释列表：细分隔线 + 「注释」标题 + 编号条目。 */
@Composable
private fun MarkdownFootnotes(
    items: List<MdFootnote>,
    fontSizeSp: Int,
    lineHeightMultiplier: Float,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    val noteSp = (fontSizeSp - 1).coerceAtLeast(10)
    val noteSize = noteSp.sp
    val noteStyle = TextStyle(
        fontSize = noteSize,
        lineHeight = (noteSp * lineHeightMultiplier).sp,
        color = palette.body,
    )
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ThinDivider()
        Text(
            text = "注释",
            style = MaterialTheme.typography.labelSmall,
            color = palette.muted,
            fontWeight = FontWeight.Bold,
        )
        items.forEach { note ->
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = "[${note.index}]",
                    style = noteStyle,
                    color = palette.accentText,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(30.dp),
                )
                val text = remember(note.inlines, noteSp) { buildInline(note.inlines, palette, noteSize) }
                Text(
                    text = text,
                    style = noteStyle,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun headingSize(level: Int, baseSp: Int): Int = when (level) {
    1 -> baseSp + 10
    2 -> baseSp + 6
    3 -> baseSp + 3
    else -> baseSp + 1
}

private fun buildInline(inlines: List<MdInline>, palette: DocumentsPalette, baseSize: TextUnit): AnnotatedString =
    buildAnnotatedString { appendInline(inlines, palette, baseSize) }

private fun AnnotatedString.Builder.appendInline(
    inlines: List<MdInline>,
    palette: DocumentsPalette,
    baseSize: TextUnit,
) {
    inlines.forEach { inline ->
        when (inline) {
            is MdInline.Text -> append(inline.text)
            is MdInline.Bold -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold, color = palette.text))
                appendInline(inline.children, palette, baseSize)
                pop()
            }

            is MdInline.Italic -> {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                appendInline(inline.children, palette, baseSize)
                pop()
            }

            is MdInline.Code -> {
                pushStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = (baseSize.value * 0.92f).sp,
                        background = palette.surfaceAlt,
                        color = palette.text,
                    ),
                )
                append(inline.text)
                pop()
            }

            is MdInline.Link -> {
                withLink(
                    LinkAnnotation.Url(
                        url = inline.url,
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = palette.accentText,
                                textDecoration = TextDecoration.Underline,
                            ),
                        ),
                    ),
                ) {
                    appendInline(inline.children, palette, baseSize)
                }
            }

            is MdInline.Strike -> {
                pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                appendInline(inline.children, palette, baseSize)
                pop()
            }

            is MdInline.FootnoteRef -> {
                pushStyle(
                    SpanStyle(
                        fontSize = (baseSize.value * 0.75f).sp,
                        color = palette.accentText,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                append("[${inline.index}]")
                pop()
            }

            MdInline.LineBreak -> append('\n')
        }
    }
}
