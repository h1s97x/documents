package com.zenkit.documents.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zenkit.documents.domain.DateGroup
import com.zenkit.documents.domain.DocSizeFormat
import com.zenkit.documents.domain.DocTimeFormat
import com.zenkit.documents.domain.DocumentDateGroups
import com.zenkit.documents.domain.DocumentEntry
import com.zenkit.documents.domain.DocumentKind
import com.zenkit.documents.domain.DocumentSourceClassifier
import com.zenkit.documents.domain.SearchHighlighter
import com.zenkit.documents.domain.TypeCategory
import com.zenkit.documents.ui.components.DocIcon
import com.zenkit.documents.ui.components.DocIconKind
import com.zenkit.documents.ui.components.HeaderIconButton
import com.zenkit.documents.ui.components.iconKind
import com.zenkit.documents.ui.components.pressClickable
import com.zenkit.documents.ui.theme.DocumentsShapes
import com.zenkit.documents.ui.theme.LocalDocumentsPalette
import com.zenkit.documents.ui.theme.kindTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---------- 通用子页顶栏 ----------

@Composable
fun SubScreenTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val palette = LocalDocumentsPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HeaderIconButton(
            icon = DocIconKind.Back,
            contentDescription = "返回",
            onClick = onBack,
            background = Color.Transparent,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = palette.text,
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        trailing()
    }
}

// ---------- 类型筛选 chips ----------

@Composable
fun TypeChipRow(
    categories: List<TypeCategory>,
    selected: TypeCategory,
    onSelect: (TypeCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(categories, key = { it.name }) { category ->
            val active = category == selected
            Box(
                modifier = Modifier
                    .clip(DocumentsShapes.Pill)
                    .background(if (active) palette.accent else palette.surfaceHigh)
                    .border(
                        width = 1.dp,
                        color = if (active) Color.Transparent else palette.hairline,
                        shape = DocumentsShapes.Pill,
                    )
                    .pressClickable(role = Role.Tab, pressedScale = 0.94f) { onSelect(category) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = category.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) palette.onAccent else palette.body,
                    maxLines = 1,
                )
            }
        }
    }
}

// ---------- 缩略图（PDF 首页预览，其余类型 / 加载中 / 失败回退类型图标） ----------

@Composable
fun DocumentThumbnail(
    entry: DocumentEntry,
    modifier: Modifier = Modifier,
    width: Dp = 46.dp,
    height: Dp = 58.dp,
    thumbPath: String? = null,
    onNeedThumbnail: (DocumentEntry) -> Unit = {},
) {
    val palette = LocalDocumentsPalette.current
    val tone = kindTone(entry.kind, palette)
    val tag = entry.extension.uppercase().take(4).ifEmpty {
        when (entry.kind) {
            DocumentKind.PDF -> "PDF"
            DocumentKind.WORD -> "DOC"
            DocumentKind.TEXT -> "TXT"
            DocumentKind.MARKDOWN -> "MD"
            DocumentKind.OTHER -> "FILE"
            DocumentKind.IMAGE -> "IMG"
        }
    }
    val shape = RoundedCornerShape(10.dp)
    val preview by produceState<ImageBitmap?>(initialValue = null, thumbPath) {
        value = if (thumbPath == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                BitmapFactory.decodeFile(thumbPath)?.asImageBitmap()
            }
        }
    }
    if (entry.kind == DocumentKind.PDF && thumbPath == null) {
        LaunchedEffect(entry.path, entry.size, entry.modifiedAt) {
            onNeedThumbnail(entry)
        }
    }
    Box(
        modifier = modifier
            .size(width, height)
            .clip(shape)
            .background(tone.background)
            .border(1.dp, tone.foreground.copy(alpha = 0.14f), shape),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = preview
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = "${entry.name} 首页预览",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                DocIcon(
                    kind = entry.kind.iconKind(),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = tone.foreground,
                    strokeWidth = 1.8.dp,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = tag,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.4.sp),
                    color = tone.foreground,
                    maxLines = 1,
                )
            }
        }
    }
}

// ---------- 日期分组头 ----------

@Composable
fun DateGroupHeader(
    group: DateGroup,
    collapsed: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    val rotation by animateFloatAsState(
        targetValue = if (collapsed) -90f else 0f,
        label = "groupChevron",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressClickable(role = Role.Button, pressedScale = 0.98f, onClick = onToggle)
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = DocumentDateGroups.headerText(group),
            style = MaterialTheme.typography.titleSmall,
            color = palette.text,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        DocIcon(
            kind = DocIconKind.ChevronDown,
            contentDescription = if (collapsed) "展开分组" else "收起分组",
            modifier = Modifier
                .size(18.dp)
                .rotate(rotation),
            tint = palette.muted,
            strokeWidth = 2.dp,
        )
    }
}

// ---------- 最近列表行 ----------

@Composable
fun DocumentListRow(
    entry: DocumentEntry,
    root: String,
    now: Long,
    onClick: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    thumbPath: String? = null,
    onNeedThumbnail: (DocumentEntry) -> Unit = {},
    selected: Boolean? = null,
) {
    val palette = LocalDocumentsPalette.current
    val source = DocumentSourceClassifier.classify(entry.path, root)
    val subtitle = "${DocTimeFormat.format(entry.modifiedAt, now)} | 来自 ${source.label}"
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(DocumentsShapes.Row)
            .pressClickable(role = Role.Button, onClick = onClick)
            .padding(start = 20.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DocumentThumbnail(entry, thumbPath = thumbPath, onNeedThumbnail = onNeedThumbnail)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = palette.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected != null) {
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(DocumentsShapes.Pill)
                        .background(if (selected) palette.accent else palette.surfaceHigh)
                        .border(1.dp, if (selected) palette.accent else palette.hairline, DocumentsShapes.Pill),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        DocIcon(
                            kind = DocIconKind.Check,
                            contentDescription = "已选中",
                            modifier = Modifier.size(14.dp),
                            tint = palette.onAccent,
                            strokeWidth = 2.4.dp,
                        )
                    }
                }
            }
        } else {
            HeaderIconButton(
                icon = DocIconKind.More,
                contentDescription = "文件信息与操作",
                onClick = onMore,
                background = Color.Transparent,
                tint = palette.muted,
            )
        }
    }
}

// ---------- 搜索结果行（命中高亮） ----------

@Composable
fun SearchResultRow(
    entry: DocumentEntry,
    query: String,
    now: Long,
    onClick: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    thumbPath: String? = null,
    onNeedThumbnail: (DocumentEntry) -> Unit = {},
) {
    val palette = LocalDocumentsPalette.current
    val highlighted: AnnotatedString = buildAnnotatedString {
        SearchHighlighter.segments(entry.name, query).forEach { segment ->
            if (segment.highlighted) {
                withStyle(
                    SpanStyle(
                        color = palette.accentText,
                        fontWeight = FontWeight.Bold,
                        background = palette.accentSoft,
                    ),
                ) {
                    append(segment.text)
                }
            } else {
                append(segment.text)
            }
        }
    }
    val subtitle = "${DocSizeFormat.format(entry.size)} | ${DocTimeFormat.format(entry.modifiedAt, now)}"
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(DocumentsShapes.Row)
            .pressClickable(role = Role.Button, onClick = onClick)
            .padding(start = 20.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DocumentThumbnail(entry, thumbPath = thumbPath, onNeedThumbnail = onNeedThumbnail)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = highlighted,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = palette.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        HeaderIconButton(
            icon = DocIconKind.More,
            contentDescription = "文件信息与操作",
            onClick = onMore,
            background = Color.Transparent,
            tint = palette.muted,
        )
    }
}

// ---------- 底部胶囊 Tab ----------

@Composable
fun PillTabBar(
    current: HomeTab,
    onSelect: (HomeTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    val tabs = HomeTab.entries
    BoxWithConstraints(
        modifier = modifier
            .width(300.dp)
            .height(54.dp)
            .clip(DocumentsShapes.Pill)
            .background(palette.surfaceHigh)
            .border(1.dp, palette.hairline, DocumentsShapes.Pill)
            .padding(5.dp),
    ) {
        val itemWidth = maxWidth / tabs.size
        val index = tabs.indexOf(current).coerceAtLeast(0)
        val offset by animateDpAsState(targetValue = itemWidth * index, label = "tabOffset")
        Box(
            modifier = Modifier
                .offset(x = offset)
                .width(itemWidth)
                .fillMaxHeight()
                .clip(DocumentsShapes.Pill)
                .background(Brush.horizontalGradient(listOf(palette.accentSoft, palette.accentSoftEnd)))
                .border(1.dp, palette.accent.copy(alpha = 0.25f), DocumentsShapes.Pill),
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            tabs.forEach { tab ->
                val selected = tab == current
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .pressClickable(role = Role.Tab, pressedScale = 0.96f) { onSelect(tab) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) palette.accentText else palette.muted,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

// ---------- 浮动「+」按钮 ----------

@Composable
fun NewFab(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalDocumentsPalette.current
    Box(
        modifier = modifier
            .size(56.dp)
            .shadow(
                elevation = 12.dp,
                shape = CircleShape,
                ambientColor = palette.accent.copy(alpha = 0.45f),
                spotColor = palette.accent.copy(alpha = 0.45f),
            )
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(palette.accent, palette.accentDeep)))
            .pressClickable(role = Role.Button, pressedScale = 0.92f, onClick = onClick)
            .semantics { contentDescription = "新建" },
        contentAlignment = Alignment.Center,
    ) {
        DocIcon(
            kind = DocIconKind.Plus,
            contentDescription = null,
            modifier = Modifier.size(26.dp),
            tint = palette.onAccent,
            strokeWidth = 2.4.dp,
        )
    }
}

// ---------- 新建 / 导入 底部弹层 ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewDocumentSheet(
    onDismiss: () -> Unit,
    onNewText: () -> Unit,
    onImport: () -> Unit,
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
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
        ) {
            Text(
                text = "新建",
                style = MaterialTheme.typography.titleLarge,
                color = palette.text,
            )
            Spacer(Modifier.height(14.dp))
            SheetActionRow(
                icon = DocIconKind.Edit,
                title = "新建文本文档",
                description = "直接输入文字，保存为 .txt 到「我的文档」",
                onClick = onNewText,
            )
            Spacer(Modifier.height(10.dp))
            SheetActionRow(
                icon = DocIconKind.Download,
                title = "导入文档",
                description = "从系统文件选择器复制到「我的文档」",
                onClick = onImport,
            )
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: DocIconKind,
    title: String,
    description: String,
    onClick: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = DocumentsShapes.Row,
        color = palette.surfaceAlt,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressClickable(role = Role.Button, pressedScale = 0.98f, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(palette.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                DocIcon(
                    kind = icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = palette.onAccentSoft,
                    strokeWidth = 2.dp,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.text,
                    maxLines = 1,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            DocIcon(
                kind = DocIconKind.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = palette.muted,
                strokeWidth = 2.dp,
            )
        }
    }
}

// ---------- 管理页：我创建的文档卡片 ----------

@Composable
fun CreatedDocsCard(
    docs: List<DocumentEntry>,
    onOpen: (DocumentEntry) -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
    thumbs: Map<String, String> = emptyMap(),
    onNeedThumbnail: (DocumentEntry) -> Unit = {},
) {
    val palette = LocalDocumentsPalette.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = DocumentsShapes.Card,
        color = palette.surface,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "我创建的文档",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.text,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(DocumentsShapes.Pill)
                        .background(palette.accentSoft)
                        .pressClickable(role = Role.Button, pressedScale = 0.94f, onClick = onCreate)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "新建",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.onAccentSoft,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            if (docs.isEmpty()) {
                Text(
                    text = "还没有创建的文档，点右下角 + 新建文本或导入文档。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.muted,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    docs.take(3).forEach { doc ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(DocumentsShapes.Inner)
                                .pressClickable(role = Role.Button, pressedScale = 0.96f) { onOpen(doc) }
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            DocumentThumbnail(
                                entry = doc,
                                width = 64.dp,
                                height = 84.dp,
                                thumbPath = thumbs[doc.path],
                                onNeedThumbnail = onNeedThumbnail,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = doc.name,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.body,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    repeat(3 - docs.take(3).size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

// ---------- 管理页：来源行 ----------

@Composable
fun SourceRow(
    sourceKey: String,
    label: String,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onClear: (() -> Unit)? = null,
) {
    val palette = LocalDocumentsPalette.current
    val danger = sourceKey == "recycle"
    val icon = when {
        danger -> DocIconKind.Trash
        sourceKey == DocumentSourceClassifier.KEY_DOWNLOAD -> DocIconKind.Download
        sourceKey == DocumentSourceClassifier.KEY_WECHAT || sourceKey == DocumentSourceClassifier.KEY_QQ -> DocIconKind.Chat
        sourceKey == DocumentSourceClassifier.KEY_BLUETOOTH -> DocIconKind.Bluetooth
        sourceKey == DocumentSourceClassifier.KEY_DOCUMENTS -> DocIconKind.Folder
        sourceKey == DocumentSourceClassifier.KEY_APP -> DocIconKind.Document
        else -> DocIconKind.Folder
    }
    val toneBg = if (danger) palette.dangerSoft else palette.accentSoft
    val toneFg = if (danger) palette.onDangerSoft else palette.onAccentSoft
    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressClickable(role = Role.Button, pressedScale = 0.98f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(toneBg),
            contentAlignment = Alignment.Center,
        ) {
            DocIcon(
                kind = icon,
                contentDescription = null,
                modifier = Modifier.size(19.dp),
                tint = toneFg,
                strokeWidth = 2.dp,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
            color = if (danger) palette.danger else palette.text,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (count > 0) "$count 项" else "空",
            style = MaterialTheme.typography.bodySmall,
            color = palette.muted,
            maxLines = 1,
        )
        if (onClear != null && count > 0) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(DocumentsShapes.Pill)
                    .pressClickable(role = Role.Button, pressedScale = 0.92f, onClick = onClear)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            ) {
                Text(
                    text = "清空",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.danger,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.width(2.dp))
        DocIcon(
            kind = DocIconKind.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = palette.muted,
            strokeWidth = 2.dp,
        )
    }
}

// ---------- 工具卡片 ----------

@Composable
fun ToolCard(
    icon: DocIconKind,
    title: String,
    description: String,
    actionLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = DocumentsShapes.Card,
        color = palette.surface,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    DocIcon(
                        kind = icon,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = palette.onAccentSoft,
                        strokeWidth = 2.dp,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "离线 · 本机生成",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accentText,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.body,
            )
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(DocumentsShapes.Pill)
                    .background(palette.accent)
                    .pressClickable(role = Role.Button, pressedScale = 0.97f, onClick = onClick)
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.onAccent,
                    maxLines = 1,
                )
            }
        }
    }
}

// ---------- 离线提示 ----------

@Composable
fun LocalOnlyNote(modifier: Modifier = Modifier) {
    val palette = LocalDocumentsPalette.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DocIcon(
            kind = DocIconKind.Shield,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = palette.muted,
            strokeWidth = 1.8.dp,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "仅在本机离线处理 · 不联网 · 不上传",
            style = MaterialTheme.typography.bodySmall,
            color = palette.muted,
            maxLines = 1,
        )
    }
}
