package com.zenkit.documents.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zenkit.documents.domain.CategoryFilter
import com.zenkit.documents.domain.DocSizeFormat
import com.zenkit.documents.domain.DocTimeFormat
import com.zenkit.documents.domain.DocumentEntry
import com.zenkit.documents.domain.DocumentKind
import com.zenkit.documents.domain.DocumentPath
import com.zenkit.documents.domain.SortOrder
import com.zenkit.documents.domain.ThemeMode
import com.zenkit.documents.domain.ViewMode
import com.zenkit.documents.ui.RecentDocument
import com.zenkit.documents.ui.scaledHeightDp
import com.zenkit.documents.ui.theme.DocumentsShapes
import com.zenkit.documents.ui.theme.LocalDocumentsPalette
import com.zenkit.documents.ui.theme.kindTone

// ---------- 文案映射 ----------

fun DocumentKind.label(): String = when (this) {
    DocumentKind.PDF -> "PDF 文档"
    DocumentKind.WORD -> "Word 文档"
    DocumentKind.TEXT -> "纯文本"
    DocumentKind.MARKDOWN -> "Markdown"
    DocumentKind.OTHER -> "其他文档"
    DocumentKind.IMAGE -> "图片"
}

fun DocumentKind.iconKind(): DocIconKind = when (this) {
    DocumentKind.PDF -> DocIconKind.Pdf
    DocumentKind.WORD -> DocIconKind.Word
    DocumentKind.TEXT -> DocIconKind.Text
    DocumentKind.MARKDOWN -> DocIconKind.Markdown
    DocumentKind.OTHER -> DocIconKind.Other
    DocumentKind.IMAGE -> DocIconKind.Image
}

fun CategoryFilter.label(): String = when (this) {
    CategoryFilter.ALL -> "全部"
    CategoryFilter.PDF -> "PDF"
    CategoryFilter.WORD -> "Word"
    CategoryFilter.TEXT -> "文本"
    CategoryFilter.MARKDOWN -> "Markdown"
    CategoryFilter.OTHER -> "其他"
    CategoryFilter.IMAGE -> "图片"
}

fun SortOrder.label(): String = when (this) {
    SortOrder.MODIFIED_DESC -> "最近修改"
    SortOrder.NAME_ASC -> "按名称"
    SortOrder.SIZE_DESC -> "按大小"
    SortOrder.TYPE_ASC -> "按类型"
}

fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> "跟随系统"
    ThemeMode.LIGHT -> "浅色"
    ThemeMode.DARK -> "深色"
}

/** 文档大小与修改时间的简短说明，例如「1.2 MB · 今天 14:30」。 */
fun DocumentEntry.metaText(now: Long): String =
    "${DocSizeFormat.format(size)} · ${DocTimeFormat.format(modifiedAt, now)}"

/** 文档所在位置，例如「内部存储 / Download」。 */
fun DocumentEntry.locationText(root: String): String = DocumentPath.locationLabel(root, path)

// ---------- 小部件 ----------

@Composable
fun HeaderIconButton(
    icon: DocIconKind,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = LocalDocumentsPalette.current.text,
    background: Color = LocalDocumentsPalette.current.surfaceHigh,
) {
    val palette = LocalDocumentsPalette.current
    val bordered = background != Color.Transparent
    // 48dp 触控热区，内部保留 40dp 的圆形视觉尺寸
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .pressClickable(role = Role.Button, pressedScale = 0.88f, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(background)
                .then(if (bordered) Modifier.border(1.dp, palette.hairline, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            DocIcon(
                kind = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = tint,
                strokeWidth = 2.dp,
            )
        }
    }
}

/** 圆形文字按钮：字号调节等 +/− 步骤按钮，禁用态降低对比度。 */
@Composable
fun RoundTextButton(
    label: String,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    // 48dp 触控热区，内部保留 40dp 的圆形视觉尺寸
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .pressClickable(enabled = enabled, role = Role.Button, pressedScale = 0.88f, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(palette.surfaceHigh)
                .border(1.dp, palette.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) palette.text else palette.muted.copy(alpha = 0.45f),
                maxLines = 1,
            )
        }
    }
}

@Composable
fun DocumentBadge(
    kind: DocumentKind,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
) {
    val palette = LocalDocumentsPalette.current
    val tone = kindTone(kind, palette)
    Box(
        modifier = modifier
            .size(size)
            .clip(DocumentsShapes.Badge)
            .background(
                Brush.linearGradient(
                    listOf(tone.background, lerp(tone.background, tone.foreground, 0.14f)),
                ),
            )
            .border(1.dp, tone.foreground.copy(alpha = 0.10f), DocumentsShapes.Badge),
        contentAlignment = Alignment.Center,
    ) {
        DocIcon(
            kind = kind.iconKind(),
            contentDescription = null,
            modifier = Modifier.size(size * 0.54f),
            tint = tone.foreground,
            strokeWidth = 1.9.dp,
        )
    }
}

/**
 * 加载态：顶部小字说明 + 骨架屏占位（列表 / 网格两种形态），扫光提示正在加载，
 * 避免整页只有转圈带来的空白感。
 */
@Composable
fun DocumentsLoading(
    text: String,
    modifier: Modifier = Modifier,
    viewMode: ViewMode = ViewMode.LIST,
    skeletonCount: Int = 4,
) {
    val palette = LocalDocumentsPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 4.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                color = palette.accent,
                strokeWidth = 2.dp,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                textAlign = TextAlign.Center,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (viewMode == ViewMode.LIST) {
                repeat(skeletonCount) { index ->
                    SkeletonRow(modifier = Modifier.staggeredEntrance(index, stepMillis = 40))
                }
            } else {
                repeat((skeletonCount + 1) / 2) { rowIndex ->
                    Row(
                        modifier = Modifier.staggeredEntrance(rowIndex, stepMillis = 40),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        repeat(2) {
                            SkeletonCard(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SkeletonRow(modifier: Modifier = Modifier) {
    val palette = LocalDocumentsPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(DocumentsShapes.Row)
            .background(palette.surface)
            .border(1.dp, palette.hairline, DocumentsShapes.Row)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkeletonBlock(modifier = Modifier.size(46.dp), shape = DocumentsShapes.Badge)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            SkeletonBlock(modifier = Modifier.fillMaxWidth(0.62f).height(13.dp))
            Spacer(Modifier.height(8.dp))
            SkeletonBlock(modifier = Modifier.fillMaxWidth(0.4f).height(10.dp))
        }
        Spacer(Modifier.width(10.dp))
        SkeletonBlock(modifier = Modifier.size(34.dp), shape = CircleShape)
    }
}

@Composable
private fun SkeletonCard(modifier: Modifier = Modifier) {
    val palette = LocalDocumentsPalette.current
    Column(
        modifier = modifier
            .clip(DocumentsShapes.Row)
            .background(palette.surface)
            .border(1.dp, palette.hairline, DocumentsShapes.Row)
            .padding(horizontal = 13.dp, vertical = 13.dp),
    ) {
        SkeletonBlock(modifier = Modifier.size(42.dp), shape = DocumentsShapes.Badge)
        Spacer(Modifier.height(10.dp))
        SkeletonBlock(modifier = Modifier.fillMaxWidth(0.8f).height(13.dp))
        Spacer(Modifier.height(8.dp))
        SkeletonBlock(modifier = Modifier.fillMaxWidth(0.5f).height(10.dp))
    }
}

@Composable
fun EmptyState(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    icon: DocIconKind = DocIconKind.Document,
) {
    val palette = LocalDocumentsPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .staggeredEntrance(0)
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(116.dp)
                .background(palette.accentSoft.copy(alpha = 0.42f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(82.dp)
                    .background(
                        Brush.linearGradient(listOf(palette.accentSoft, palette.accentSoftEnd)),
                        CircleShape,
                    )
                    .border(1.dp, palette.onAccentSoft.copy(alpha = 0.10f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                DocIcon(
                    kind = icon,
                    contentDescription = null,
                    modifier = Modifier.size(34.dp),
                    tint = palette.onAccentSoft,
                    strokeWidth = 1.8.dp,
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = palette.text,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.muted,
            textAlign = TextAlign.Center,
        )
    }
}

// ---------- 文档行 / 卡片 / 最近卡片 ----------

@Composable
fun DocumentRow(
    entry: DocumentEntry,
    root: String,
    now: Long,
    onClick: () -> Unit,
    onInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(DocumentsShapes.Row)
            .background(palette.surface)
            .border(1.dp, palette.hairline, DocumentsShapes.Row)
            .pressClickable(role = Role.Button, pressedScale = 0.985f, haptic = false, onClick = onClick)
            .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DocumentBadge(kind = entry.kind, size = 46.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.titleSmall,
                color = palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = entry.metaText(now),
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = entry.locationText(root),
                style = MaterialTheme.typography.labelSmall,
                color = palette.muted.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        HeaderIconButton(
            icon = DocIconKind.More,
            contentDescription = "文件信息：${entry.name}",
            onClick = onInfo,
            tint = palette.muted,
            background = palette.surfaceAlt,
        )
    }
}

@Composable
fun DocumentCard(
    entry: DocumentEntry,
    now: Long,
    onClick: () -> Unit,
    onInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(DocumentsShapes.Row)
            .background(palette.surface)
            .border(1.dp, palette.hairline, DocumentsShapes.Row)
            .pressClickable(role = Role.Button, pressedScale = 0.96f, haptic = true, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 13.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DocumentBadge(kind = entry.kind, size = 42.dp)
            Spacer(Modifier.weight(1f))
            HeaderIconButton(
                icon = DocIconKind.More,
                contentDescription = "文件信息：${entry.name}",
                onClick = onInfo,
                tint = palette.muted,
                background = Color.Transparent,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = entry.name,
            style = MaterialTheme.typography.titleSmall,
            color = palette.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.heightIn(min = 40.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = entry.metaText(now),
            style = MaterialTheme.typography.bodySmall,
            color = palette.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun RecentCard(
    item: RecentDocument,
    now: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    Column(
        modifier = modifier
            .width(172.dp)
            .clip(DocumentsShapes.Row)
            .background(palette.surface)
            .border(1.dp, palette.hairline, DocumentsShapes.Row)
            .pressClickable(role = Role.Button, pressedScale = 0.96f, haptic = true, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DocumentBadge(kind = item.entry.kind, size = 34.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                text = DocTimeFormat.format(item.openedAt, now),
                style = MaterialTheme.typography.labelSmall,
                color = palette.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(9.dp))
        Text(
            text = item.entry.name,
            style = MaterialTheme.typography.titleSmall,
            color = palette.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.heightIn(min = 40.dp),
        )
    }
}

// ---------- 筛选胶囊 / 排序 / 视图切换 ----------

@Composable
fun FilterPill(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    val background by animateColorAsState(
        targetValue = if (selected) palette.accent else palette.surfaceHigh,
        animationSpec = tween(durationMillis = 180),
        label = "filterPillBg",
    )
    val foreground by animateColorAsState(
        targetValue = if (selected) palette.onAccent else palette.body,
        animationSpec = tween(durationMillis = 180),
        label = "filterPillFg",
    )
    val countColor by animateColorAsState(
        targetValue = if (selected) palette.onAccent.copy(alpha = 0.72f) else palette.muted,
        animationSpec = tween(durationMillis = 180),
        label = "filterPillCount",
    )
    Row(
        modifier = modifier
            .heightIn(min = 36.dp)
            .clip(DocumentsShapes.Pill)
            .background(background)
            .then(if (selected) Modifier else Modifier.border(1.dp, palette.hairline, DocumentsShapes.Pill))
            .pressClickable(role = Role.Tab, pressedScale = 0.94f, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = foreground,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = countColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** 纯文字选择胶囊（不带计数），用于设置里的单选组，如主题模式。 */
@Composable
fun ChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    val background by animateColorAsState(
        targetValue = if (selected) palette.accent else palette.surfaceHigh,
        animationSpec = tween(durationMillis = 180),
        label = "choicePillBg",
    )
    val foreground by animateColorAsState(
        targetValue = if (selected) palette.onAccent else palette.body,
        animationSpec = tween(durationMillis = 180),
        label = "choicePillFg",
    )
    Box(
        modifier = modifier
            .heightIn(min = 38.dp)
            .clip(DocumentsShapes.Pill)
            .background(background)
            .then(if (selected) Modifier else Modifier.border(1.dp, palette.hairline, DocumentsShapes.Pill))
            .pressClickable(role = Role.RadioButton, pressedScale = 0.94f, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = foreground,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun SortChip(
    order: SortOrder,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    Row(
        modifier = modifier
            .clip(DocumentsShapes.Pill)
            .background(palette.surfaceHigh)
            .border(1.dp, palette.hairline, DocumentsShapes.Pill)
            .pressClickable(role = Role.Button, pressedScale = 0.92f, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DocIcon(
            kind = DocIconKind.Sort,
            contentDescription = null,
            modifier = Modifier.size(13.dp),
            tint = palette.onAccentSoft,
            strokeWidth = 2.dp,
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = order.label(),
            style = MaterialTheme.typography.labelMedium,
            color = palette.text,
            maxLines = 1,
        )
    }
}

/** 排序方向开关：显示当前实际方向（↓ 降序 / ↑ 升序），点击在当前排序方式上整体翻转。 */
@Composable
fun SortDirectionChip(
    descending: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    val fontScale = LocalDensity.current.fontScale
    Box(
        modifier = modifier
            .heightIn(min = scaledHeightDp(40, fontScale).dp)
            .clip(DocumentsShapes.Pill)
            .background(palette.surfaceHigh)
            .border(1.dp, palette.hairline, DocumentsShapes.Pill)
            .pressClickable(
                role = Role.Button,
                pressedScale = 0.92f,
                onClickLabel = if (descending) "切换为升序" else "切换为降序",
                onClick = onClick,
            )
            .semantics { contentDescription = if (descending) "当前降序，点击切换为升序" else "当前升序，点击切换为降序" }
            .padding(horizontal = 9.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (descending) "↓" else "↑",
            style = MaterialTheme.typography.labelLarge,
            color = palette.onAccentSoft,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
fun ViewModeToggle(
    mode: ViewMode,
    onSelect: (ViewMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    val fontScale = LocalDensity.current.fontScale
    val barHeight = scaledHeightDp(34, fontScale).dp
    val options = listOf(
        Triple(ViewMode.LIST, DocIconKind.List, "列表视图"),
        Triple(ViewMode.GRID, DocIconKind.Grid, "网格视图"),
    )
    val selectedIndex = if (mode == ViewMode.LIST) 0 else 1
    BoxWithConstraints(
        modifier = modifier
            .height(barHeight)
            .clip(DocumentsShapes.Pill)
            .background(palette.surfaceAlt)
            .border(1.dp, palette.hairline, DocumentsShapes.Pill)
            .padding(3.dp),
    ) {
        val itemWidth = maxWidth / options.size
        val indicatorOffset by animateDpAsState(
            targetValue = itemWidth * selectedIndex,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f),
            label = "viewModeIndicator",
        )
        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(itemWidth)
                .fillMaxHeight()
                .clip(DocumentsShapes.Pill)
                .background(palette.surfaceHigh),
        )
        Row(modifier = Modifier.fillMaxSize()) {
            options.forEachIndexed { index, (option, icon, description) ->
                val selected = index == selectedIndex
                val tint by animateColorAsState(
                    targetValue = if (selected) palette.onAccentSoft else palette.muted,
                    animationSpec = tween(durationMillis = 160),
                    label = "viewToggleTint",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .pressClickable(
                            role = Role.RadioButton,
                            pressedScale = 0.9f,
                            haptic = true,
                            onClick = { if (!selected) onSelect(option) },
                        )
                        .semantics {
                            contentDescription = description
                            this.selected = selected
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    DocIcon(
                        kind = icon,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = tint,
                        strokeWidth = 2.dp,
                    )
                }
            }
        }
    }
}

// ---------- 搜索框 ----------

@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    requestFocus: Boolean = false,
    onSearch: (() -> Unit)? = null,
) {
    val palette = LocalDocumentsPalette.current
    val focusRequester = remember { FocusRequester() }
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val container by animateColorAsState(
        targetValue = if (focused) palette.surfaceHigh else palette.surfaceAlt,
        animationSpec = tween(durationMillis = 180),
        label = "searchContainer",
    )
    val outline by animateColorAsState(
        targetValue = if (focused) palette.accent.copy(alpha = 0.6f) else palette.hairline,
        animationSpec = tween(durationMillis = 180),
        label = "searchOutline",
    )
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            runCatching { focusRequester.requestFocus() }
        }
    }
    val fontScale = LocalDensity.current.fontScale
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = scaledHeightDp(46, fontScale).dp)
            .clip(DocumentsShapes.Pill)
            .background(container)
            .border(1.5.dp, outline, DocumentsShapes.Pill)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DocIcon(
            kind = DocIconKind.Search,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = if (focused) palette.accent else palette.muted,
            strokeWidth = 2.dp,
        )
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.text),
                cursorBrush = SolidColor(palette.accent),
                interactionSource = interactionSource,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
            )
        }
        if (value.isNotEmpty()) {
            HeaderIconButton(
                icon = DocIconKind.Close,
                contentDescription = "清除搜索",
                onClick = onClear,
                background = Color.Transparent,
                tint = palette.muted,
            )
        } else {
            Spacer(Modifier.width(10.dp))
        }
    }
}

// ---------- 按钮与轻提示 ----------

@Composable
fun AccentPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalDocumentsPalette.current
    val fontScale = LocalDensity.current.fontScale
    val shape = DocumentsShapes.Pill
    val brush = if (enabled) {
        Brush.horizontalGradient(listOf(palette.accent, palette.accentDeep))
    } else {
        Brush.horizontalGradient(listOf(palette.muted.copy(alpha = 0.45f), palette.muted.copy(alpha = 0.45f)))
    }
    Box(
        modifier = modifier
            .heightIn(min = scaledHeightDp(52, fontScale).dp)
            .shadow(
                elevation = if (enabled) 10.dp else 0.dp,
                shape = shape,
                ambientColor = palette.accent.copy(alpha = 0.35f),
                spotColor = palette.accent.copy(alpha = 0.45f),
            )
            .clip(shape)
            .background(brush)
            .pressClickable(enabled = enabled, role = Role.Button, pressedScale = 0.96f, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) palette.onAccent else palette.muted,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun SecondaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalDocumentsPalette.current
    val fontScale = LocalDensity.current.fontScale
    Box(
        modifier = modifier
            .heightIn(min = scaledHeightDp(48, fontScale).dp)
            .clip(DocumentsShapes.Pill)
            .background(palette.surfaceHigh)
            .border(1.dp, palette.hairline, DocumentsShapes.Pill)
            .pressClickable(enabled = enabled, role = Role.Button, pressedScale = 0.96f, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) palette.text else palette.muted,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}

/** 底部轻提示：深色胶囊样式，与抬升表面保持一致的圆角语言。 */
@Composable
fun DocumentsSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDocumentsPalette.current
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        Snackbar(
            snackbarData = data,
            shape = RoundedCornerShape(18.dp),
            containerColor = palette.snackbar,
            contentColor = palette.onSnackbar,
            actionColor = palette.snackbarAction,
        )
    }
}

/** 列表行之间的细分隔线（多用于信息面板与设置项）。 */
@Composable
fun ThinDivider(modifier: Modifier = Modifier) {
    val palette = LocalDocumentsPalette.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(palette.hairline),
    )
}
