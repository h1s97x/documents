package com.zenkit.documents.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zenkit.documents.ui.components.AccentPillButton
import com.zenkit.documents.ui.components.DocIcon
import com.zenkit.documents.ui.components.DocIconKind
import com.zenkit.documents.ui.components.DocumentsBackdrop
import com.zenkit.documents.ui.components.SecondaryPillButton
import com.zenkit.documents.ui.components.pressClickable
import com.zenkit.documents.ui.components.staggeredEntrance
import com.zenkit.documents.ui.theme.DocumentsShapes
import com.zenkit.documents.ui.theme.LocalDocumentsPalette

@Composable
fun PermissionScreen(
    usesLegacyPermission: Boolean,
    onRequestAccess: () -> Unit,
    onOpenSettings: () -> Unit,
    onRecheck: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    DocumentsBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(18.dp))
            HeroBadge(modifier = Modifier.staggeredEntrance(0, stepMillis = 0))
            Spacer(Modifier.height(22.dp))
            Text(
                text = "需要文件访问权限",
                style = MaterialTheme.typography.headlineSmall,
                color = palette.text,
                textAlign = TextAlign.Center,
                modifier = Modifier.staggeredEntrance(1),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "「文档」需要读取本机存储中的文档，才能扫描并打开 PDF、Word、文本和 Markdown 文件。",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.staggeredEntrance(2),
            )
            Spacer(Modifier.height(24.dp))

            InfoCard(
                title = "用来做什么",
                icon = DocIconKind.Info,
                modifier = Modifier.staggeredEntrance(3),
            ) {
                Text(
                    text = if (usesLegacyPermission) {
                        "Android 8–10 需要授予「存储」权限，用于读取内部存储中的文档文件。"
                    } else {
                        "Android 11 及以上需要开启「所有文件访问权限」，用于扫描内部存储中的文档文件。"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.body,
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(DocumentsShapes.Inner)
                        .background(palette.surfaceAlt)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DocIcon(
                        kind = DocIconKind.Shield,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = palette.onAccentSoft,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = "所有文档只在本机读取，应用不申请网络权限，不会上传任何内容。",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.body,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            InfoCard(
                title = "如何授权",
                icon = DocIconKind.Check,
                modifier = Modifier.staggeredEntrance(4),
            ) {
                val steps = if (usesLegacyPermission) {
                    listOf(
                        "点击下方「允许访问文档」。",
                        "在弹出的系统窗口中选择「允许」。",
                        "返回应用即可自动扫描本机文档。",
                    )
                } else {
                    listOf(
                        "点击下方「允许访问文档」，系统会打开本应用的授权页。",
                        "找到并打开「允许访问所有文件」开关。",
                        "返回应用即可自动扫描本机文档。",
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    steps.forEachIndexed { index, text ->
                        StepRow(number = index + 1, text = text)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "如果没有自动跳转，可点击「去系统设置授权」手动开启。",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                )
            }
            Spacer(Modifier.height(26.dp))

            AccentPillButton(
                text = "允许访问文档",
                onClick = onRequestAccess,
                modifier = Modifier
                    .fillMaxWidth()
                    .staggeredEntrance(5),
            )
            Spacer(Modifier.height(10.dp))
            SecondaryPillButton(
                text = "去系统设置授权",
                onClick = onOpenSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .staggeredEntrance(6),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "重新检查",
                style = MaterialTheme.typography.labelLarge,
                color = palette.accentText,
                modifier = Modifier
                    .staggeredEntrance(7)
                    .clip(DocumentsShapes.Pill)
                    .pressClickable(role = Role.Button, pressedScale = 0.94f, onClick = onRecheck)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun HeroBadge(modifier: Modifier = Modifier) {
    val palette = LocalDocumentsPalette.current
    Box(
        modifier = modifier.size(152.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(152.dp)
                .clip(CircleShape)
                .background(palette.accentSoft.copy(alpha = 0.32f)),
        )
        Box(
            modifier = Modifier
                .size(120.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(palette.accentSoft, palette.accentSoftEnd))),
        )
        Box(
            modifier = Modifier
                .size(86.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(palette.accent, palette.accentDeep))),
            contentAlignment = Alignment.Center,
        ) {
            DocIcon(
                kind = DocIconKind.Shield,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = palette.onAccent,
                strokeWidth = 1.8.dp,
            )
        }
    }
}

@Composable
private fun InfoCard(
    title: String,
    icon: DocIconKind,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = DocumentsShapes.Panel,
        color = palette.surface,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(palette.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    DocIcon(
                        kind = icon,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = palette.onAccentSoft,
                        strokeWidth = 2.dp,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.text,
                )
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun StepRow(number: Int, text: String) {
    val palette = LocalDocumentsPalette.current
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(palette.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = palette.onAccentSoft,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.body,
            modifier = Modifier
                .weight(1f)
                .padding(top = 1.dp),
        )
    }
}
