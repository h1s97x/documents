package com.zenkit.documents.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class DocIconKind {
    Back,
    Search,
    Close,
    More,
    Refresh,
    Info,
    ChevronRight,
    Sort,
    List,
    Grid,
    Clock,
    Settings,
    Share,
    Open,
    Check,
    Warning,
    Shield,
    Pdf,
    Word,
    Text,
    Markdown,
    Other,
    Document,
}

/** 线性图标：统一在 24x24 坐标系里用 Canvas 绘制，不依赖额外图标库。 */
@Composable
fun DocIcon(
    kind: DocIconKind,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color,
    strokeWidth: Dp = 2.dp,
) {
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    Canvas(
        modifier = modifier
            .size(24.dp)
            .then(semanticsModifier),
    ) {
        val scale = size.minDimension / 24f
        val stroke = strokeWidth.toPx()
        fun pt(x: Float, y: Float) = Offset(x * scale, y * scale)
        fun path(block: Path.() -> Unit) = Path().apply {
            // 统一按 24x24 坐标系绘制
            block()
        }
        val lineStyle = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
            drawLine(tint, pt(x1, y1), pt(x2, y2), stroke, StrokeCap.Round)
        }
        fun pageOutline() {
            val page = path {
                moveTo(6f * scale, 3f * scale)
                lineTo(14f * scale, 3f * scale)
                lineTo(18.5f * scale, 7.5f * scale)
                lineTo(18.5f * scale, 21f * scale)
                lineTo(6f * scale, 21f * scale)
                close()
            }
            drawPath(page, tint, style = lineStyle)
            line(14f, 3.2f, 14f, 7.5f)
            line(14f, 7.5f, 18.3f, 7.5f)
        }
        fun roundRect(x: Float, y: Float, w: Float, h: Float, r: Float = 2.4f) {
            drawRoundRect(
                color = tint,
                topLeft = pt(x, y),
                size = Size(w * scale, h * scale),
                cornerRadius = CornerRadius(r * scale, r * scale),
                style = lineStyle,
            )
        }

        when (kind) {
            DocIconKind.Back -> {
                val p = path {
                    moveTo(14.5f * scale, 5f * scale)
                    lineTo(7.5f * scale, 12f * scale)
                    lineTo(14.5f * scale, 19f * scale)
                }
                drawPath(p, tint, style = lineStyle)
            }

            DocIconKind.Search -> {
                drawCircle(tint, 6f * scale, pt(10.5f, 10.5f), style = lineStyle)
                line(15.1f, 15.1f, 19.3f, 19.3f)
            }

            DocIconKind.Close -> {
                line(7f, 7f, 17f, 17f)
                line(17f, 7f, 7f, 17f)
            }

            DocIconKind.More -> {
                drawCircle(tint, 1.5f * scale, pt(5.5f, 12f))
                drawCircle(tint, 1.5f * scale, pt(12f, 12f))
                drawCircle(tint, 1.5f * scale, pt(18.5f, 12f))
            }

            DocIconKind.Refresh -> {
                drawArc(
                    color = tint,
                    startAngle = -50f,
                    sweepAngle = 300f,
                    useCenter = false,
                    topLeft = pt(5f, 5f),
                    size = Size(14f * scale, 14f * scale),
                    style = lineStyle,
                )
                line(16f, 4.6f, 16.6f, 8.3f)
                line(16.6f, 8.3f, 12.9f, 8.9f)
            }

            DocIconKind.Info -> {
                drawCircle(tint, 8.6f * scale, pt(12f, 12f), style = lineStyle)
                drawCircle(tint, 1.1f * scale, pt(12f, 8.3f))
                line(12f, 11.2f, 12f, 16.2f)
            }

            DocIconKind.ChevronRight -> {
                val p = path {
                    moveTo(9.5f * scale, 6f * scale)
                    lineTo(15.5f * scale, 12f * scale)
                    lineTo(9.5f * scale, 18f * scale)
                }
                drawPath(p, tint, style = lineStyle)
            }

            DocIconKind.Sort -> {
                line(4f, 7f, 20f, 7f)
                line(4f, 12f, 15f, 12f)
                line(4f, 17f, 10f, 17f)
            }

            DocIconKind.List -> {
                // 三行：左侧圆点 + 右侧横线
                for (y in listOf(7f, 12f, 17f)) {
                    drawCircle(tint, 1.2f * scale, pt(5f, y))
                    line(9f, y, 20f, y)
                }
            }

            DocIconKind.Grid -> {
                roundRect(4f, 4f, 6.5f, 6.5f, r = 1.8f)
                roundRect(13.5f, 4f, 6.5f, 6.5f, r = 1.8f)
                roundRect(4f, 13.5f, 6.5f, 6.5f, r = 1.8f)
                roundRect(13.5f, 13.5f, 6.5f, 6.5f, r = 1.8f)
            }

            DocIconKind.Clock -> {
                drawCircle(tint, 8.6f * scale, pt(12f, 12f), style = lineStyle)
                line(12f, 12f, 12f, 7.4f)
                line(12f, 12f, 15.4f, 13.8f)
            }

            DocIconKind.Settings -> {
                // 三条滑杆：横线 + 圆形滑块
                line(4f, 6.5f, 20f, 6.5f)
                line(4f, 12f, 20f, 12f)
                line(4f, 17.5f, 20f, 17.5f)
                drawCircle(tint, 2.1f * scale, pt(9f, 6.5f))
                drawCircle(tint, 2.1f * scale, pt(15f, 12f))
                drawCircle(tint, 2.1f * scale, pt(8f, 17.5f))
            }

            DocIconKind.Share -> {
                drawCircle(tint, 2.4f * scale, pt(17.5f, 5.5f), style = lineStyle)
                drawCircle(tint, 2.4f * scale, pt(6.5f, 12f), style = lineStyle)
                drawCircle(tint, 2.4f * scale, pt(17.5f, 18.5f), style = lineStyle)
                line(8.7f, 10.8f, 15.4f, 6.7f)
                line(8.7f, 13.2f, 15.4f, 17.3f)
            }

            DocIconKind.Open -> {
                val box = path {
                    moveTo(13f * scale, 5f * scale)
                    lineTo(6f * scale, 5f * scale)
                    lineTo(6f * scale, 19f * scale)
                    lineTo(19f * scale, 19f * scale)
                    lineTo(19f * scale, 12f * scale)
                }
                drawPath(box, tint, style = lineStyle)
                line(11.5f, 12.5f, 19f, 5f)
                val head = path {
                    moveTo(13.5f * scale, 5f * scale)
                    lineTo(19f * scale, 5f * scale)
                    lineTo(19f * scale, 10.5f * scale)
                }
                drawPath(head, tint, style = lineStyle)
            }

            DocIconKind.Check -> {
                val p = path {
                    moveTo(5f * scale, 12.5f * scale)
                    lineTo(10f * scale, 17.5f * scale)
                    lineTo(19f * scale, 7.5f * scale)
                }
                drawPath(p, tint, style = lineStyle)
            }

            DocIconKind.Warning -> {
                val tri = path {
                    moveTo(12f * scale, 4f * scale)
                    lineTo(21f * scale, 19.5f * scale)
                    lineTo(3f * scale, 19.5f * scale)
                    close()
                }
                drawPath(tri, tint, style = lineStyle)
                line(12f, 9.5f, 12f, 14.5f)
                drawCircle(tint, 1.1f * scale, pt(12f, 17f))
            }

            DocIconKind.Shield -> {
                val shield = path {
                    moveTo(12f * scale, 3f * scale)
                    lineTo(19.5f * scale, 6f * scale)
                    lineTo(19.5f * scale, 11.5f * scale)
                    cubicTo(19.5f * scale, 16f * scale, 16.5f * scale, 19.2f * scale, 12f * scale, 21f * scale)
                    cubicTo(7.5f * scale, 19.2f * scale, 4.5f * scale, 16f * scale, 4.5f * scale, 11.5f * scale)
                    lineTo(4.5f * scale, 6f * scale)
                    close()
                }
                drawPath(shield, tint, style = lineStyle)
                val check = path {
                    moveTo(8.5f * scale, 12f * scale)
                    lineTo(11f * scale, 14.5f * scale)
                    lineTo(15.5f * scale, 9.8f * scale)
                }
                drawPath(check, tint, style = lineStyle)
            }

            DocIconKind.Pdf -> {
                pageOutline()
                // 底部实心标签条，暗示 PDF 徽标
                drawRoundRect(
                    color = tint,
                    topLeft = pt(8.5f, 14.2f),
                    size = Size(7.5f * scale, 3.4f * scale),
                    cornerRadius = CornerRadius(1.2f * scale, 1.2f * scale),
                )
            }

            DocIconKind.Word -> {
                pageOutline()
                // 中间折线，形似字母 W
                val w = path {
                    moveTo(8.8f * scale, 11.6f * scale)
                    lineTo(10.3f * scale, 16.6f * scale)
                    lineTo(12f * scale, 12.8f * scale)
                    lineTo(13.7f * scale, 16.6f * scale)
                    lineTo(15.2f * scale, 11.6f * scale)
                }
                drawPath(w, tint, style = lineStyle)
            }

            DocIconKind.Text -> {
                pageOutline()
                line(9f, 12f, 15.5f, 12f)
                line(9f, 15.5f, 15.5f, 15.5f)
                line(9f, 18.5f, 12.5f, 18.5f)
            }

            DocIconKind.Markdown -> {
                pageOutline()
                // 向下箭头 + 底线：Markdown 的典型记号
                line(12.2f, 10.6f, 12.2f, 16.2f)
                val arrow = path {
                    moveTo(9.8f * scale, 13.9f * scale)
                    lineTo(12.2f * scale, 16.3f * scale)
                    lineTo(14.6f * scale, 13.9f * scale)
                }
                drawPath(arrow, tint, style = lineStyle)
                line(9f, 18.6f, 15.5f, 18.6f)
            }

            DocIconKind.Other -> {
                // 表格形态：带十字分隔的圆角方框
                roundRect(4.5f, 4.5f, 15f, 15f)
                line(4.5f, 9.5f, 19.5f, 9.5f)
                line(4.5f, 14.5f, 19.5f, 14.5f)
                line(12f, 4.5f, 12f, 19.5f)
            }

            DocIconKind.Document -> {
                pageOutline()
            }
        }
    }
}
