package com.zenkit.documents.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zenkit.documents.domain.FontSizeSpec
import com.zenkit.documents.domain.LineSpacing
import com.zenkit.documents.domain.ThemeMode
import com.zenkit.documents.ui.components.AccentPillButton
import com.zenkit.documents.ui.components.ChoicePill
import com.zenkit.documents.ui.components.RoundTextButton
import com.zenkit.documents.ui.components.label
import com.zenkit.documents.ui.theme.DocumentsShapes
import com.zenkit.documents.ui.theme.LocalDocumentsPalette

/** 阅读设置底部弹层：字号（实时预览）与主题外观（跟随系统 / 浅色 / 深色）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsSheet(
    fontSizeSp: Int,
    lineSpacing: LineSpacing,
    eyeCare: Boolean,
    themeMode: ThemeMode,
    onDecreaseFontSize: () -> Unit,
    onIncreaseFontSize: () -> Unit,
    onLineSpacing: (LineSpacing) -> Unit,
    onEyeCare: (Boolean) -> Unit,
    onThemeMode: (ThemeMode) -> Unit,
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
                .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 20.dp),
        ) {
            Text(
                text = "阅读设置",
                style = MaterialTheme.typography.titleLarge,
                color = palette.text,
            )
            Spacer(Modifier.height(16.dp))

            SectionTitle(text = "字号")
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = DocumentsShapes.Panel,
                color = palette.surfaceAlt,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundTextButton(
                        label = "A−",
                        contentDescription = "减小字号",
                        enabled = fontSizeSp > FontSizeSpec.MIN,
                        onClick = onDecreaseFontSize,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "示例文字 · ${fontSizeSp}sp",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.muted,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "文档正文预览",
                            fontSize = fontSizeSp.sp,
                            color = palette.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    RoundTextButton(
                        label = "A+",
                        contentDescription = "增大字号",
                        enabled = fontSizeSp < FontSizeSpec.MAX,
                        onClick = onIncreaseFontSize,
                    )
                }
            }
            Spacer(Modifier.height(18.dp))

            SectionTitle(text = "行距")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LineSpacing.entries.forEach { spacing ->
                    ChoicePill(
                        label = spacing.label(),
                        selected = spacing == lineSpacing,
                        onClick = { onLineSpacing(spacing) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))

            SectionTitle(text = "护眼模式")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChoicePill(
                    label = "关闭",
                    selected = !eyeCare,
                    onClick = { onEyeCare(false) },
                    modifier = Modifier.weight(1f),
                )
                ChoicePill(
                    label = "开启",
                    selected = eyeCare,
                    onClick = { onEyeCare(true) },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "护眼模式在 PDF 与文本阅读页叠加淡淡的暖色滤光，减轻夜间刺眼感。",
                style = MaterialTheme.typography.labelSmall,
                color = palette.muted,
            )
            Spacer(Modifier.height(18.dp))

            SectionTitle(text = "主题外观")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ThemeMode.entries.forEach { mode ->
                    ChoicePill(
                        label = mode.label(),
                        selected = mode == themeMode,
                        onClick = { onThemeMode(mode) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "外观修改立即生效，并会记住你的选择；字号与行距同时用于文本、Markdown 与 Word 阅读。",
                style = MaterialTheme.typography.labelSmall,
                color = palette.muted,
            )
            Spacer(Modifier.height(20.dp))

            AccentPillButton(
                text = "完成",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun LineSpacing.label(): String = when (this) {
    LineSpacing.COMPACT -> "紧凑"
    LineSpacing.NORMAL -> "标准"
    LineSpacing.RELAXED -> "宽松"
}

@Composable
private fun SectionTitle(text: String) {
    val palette = LocalDocumentsPalette.current
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = palette.text,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    )
}
