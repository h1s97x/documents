package com.zenkit.documents.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
    Plus,
    Folder,
    Trash,
    Image,
    Convert,
    Edit,
    ChevronDown,
    Restore,
    Download,
    Chat,
    Bluetooth,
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

            DocIconKind.Plus -> {
                line(12f, 5f, 12f, 19f)
                line(5f, 12f, 19f, 12f)
            }

            DocIconKind.Folder -> {
                val folder = path {
                    moveTo(3.5f * scale, 7f * scale)
                    lineTo(9f * scale, 7f * scale)
                    lineTo(11f * scale, 9.5f * scale)
                    lineTo(20.5f * scale, 9.5f * scale)
                    lineTo(20.5f * scale, 18.5f * scale)
                    lineTo(3.5f * scale, 18.5f * scale)
                    close()
                }
                drawPath(folder, tint, style = lineStyle)
            }

            DocIconKind.Trash -> {
                line(4.5f, 7f, 19.5f, 7f)
                val can = path {
                    moveTo(6.5f * scale, 7f * scale)
                    lineTo(7.4f * scale, 20f * scale)
                    lineTo(16.6f * scale, 20f * scale)
                    lineTo(17.5f * scale, 7f * scale)
                }
                drawPath(can, tint, style = lineStyle)
                line(9.5f, 7f, 10f, 4.2f)
                line(14.5f, 7f, 14f, 4.2f)
                line(10f, 4.2f, 14f, 4.2f)
                line(10.2f, 11f, 10.2f, 16.5f)
                line(13.8f, 11f, 13.8f, 16.5f)
            }

            DocIconKind.Image -> {
                roundRect(3.5f, 4.5f, 17f, 15f, r = 3f)
                drawCircle(tint, 1.6f * scale, pt(8.6f, 9.4f), style = lineStyle)
                val hill = path {
                    moveTo(5.5f * scale, 17f * scale)
                    lineTo(10.5f * scale, 12f * scale)
                    lineTo(14f * scale, 15.2f * scale)
                    lineTo(16.6f * scale, 12.8f * scale)
                    lineTo(19f * scale, 15.2f * scale)
                }
                drawPath(hill, tint, style = lineStyle)
            }

            DocIconKind.Convert -> {
                pageOutline()
                line(9f, 12f, 15f, 12f)
                val head = path {
                    moveTo(13f * scale, 10f * scale)
                    lineTo(15f * scale, 12f * scale)
                    lineTo(13f * scale, 14f * scale)
                }
                drawPath(head, tint, style = lineStyle)
                line(15f, 16.8f, 9f, 16.8f)
                val tail = path {
                    moveTo(11f * scale, 14.8f * scale)
                    lineTo(9f * scale, 16.8f * scale)
                    lineTo(11f * scale, 18.8f * scale)
                }
                drawPath(tail, tint, style = lineStyle)
            }

            DocIconKind.Edit -> {
                val pencil = path {
                    moveTo(5f * scale, 19f * scale)
                    lineTo(6f * scale, 14.6f * scale)
                    lineTo(15.8f * scale, 4.8f * scale)
                    lineTo(19.2f * scale, 8.2f * scale)
                    lineTo(9.4f * scale, 18f * scale)
                    close()
                }
                drawPath(pencil, tint, style = lineStyle)
                line(13.6f, 7f, 17f, 10.4f)
            }

            DocIconKind.ChevronDown -> {
                val p = path {
                    moveTo(6f * scale, 9.5f * scale)
                    lineTo(12f * scale, 15.5f * scale)
                    lineTo(18f * scale, 9.5f * scale)
                }
                drawPath(p, tint, style = lineStyle)
            }

            DocIconKind.Restore -> {
                drawArc(
                    color = tint,
                    startAngle = -40f,
                    sweepAngle = 280f,
                    useCenter = false,
                    topLeft = pt(5f, 5f),
                    size = Size(14f * scale, 14f * scale),
                    style = lineStyle,
                )
                val head = path {
                    moveTo(8.2f * scale, 4.4f * scale)
                    lineTo(12.2f * scale, 5.8f * scale)
                    lineTo(9.2f * scale, 8.8f * scale)
                }
                drawPath(head, tint, style = lineStyle)
            }

            DocIconKind.Download -> {
                line(12f, 4f, 12f, 14.5f)
                val arrow = path {
                    moveTo(8f * scale, 10.8f * scale)
                    lineTo(12f * scale, 14.8f * scale)
                    lineTo(16f * scale, 10.8f * scale)
                }
                drawPath(arrow, tint, style = lineStyle)
                val tray = path {
                    moveTo(4.5f * scale, 15.5f * scale)
                    lineTo(4.5f * scale, 19.5f * scale)
                    lineTo(19.5f * scale, 19.5f * scale)
                    lineTo(19.5f * scale, 15.5f * scale)
                }
                drawPath(tray, tint, style = lineStyle)
            }

            DocIconKind.Chat -> {
                val bubble = path {
                    moveTo(5f * scale, 5.5f * scale)
                    lineTo(19f * scale, 5.5f * scale)
                    lineTo(19f * scale, 16f * scale)
                    lineTo(11f * scale, 16f * scale)
                    lineTo(7f * scale, 19.5f * scale)
                    lineTo(7f * scale, 16f * scale)
                    lineTo(5f * scale, 16f * scale)
                    close()
                }
                drawPath(bubble, tint, style = lineStyle)
                drawCircle(tint, 1f * scale, pt(9f, 10.8f))
                drawCircle(tint, 1f * scale, pt(12f, 10.8f))
                drawCircle(tint, 1f * scale, pt(15f, 10.8f))
            }

            DocIconKind.Bluetooth -> {
                val rune = path {
                    moveTo(7.5f * scale, 7f * scale)
                    lineTo(16.5f * scale, 16.5f * scale)
                    lineTo(12f * scale, 20.5f * scale)
                    lineTo(12f * scale, 3.5f * scale)
                    lineTo(16.5f * scale, 7.5f * scale)
                    lineTo(7.5f * scale, 17f * scale)
                }
                drawPath(rune, tint, style = lineStyle)
            }
        }
    }
}

/** 应用图标（蓝色叠层文档）：与启动图标同一套造型，用于关于页与空态。 */
@Composable
fun DocumentsLogo(
    modifier: Modifier = Modifier,
    size: Dp = 72.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 108f
        fun pt(x: Float, y: Float) = Offset(x * s, y * s)
        fun size(w: Float, h: Float) = Size(w * s, h * s)
        // 蓝色渐变圆角底
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF4C8DFF), Color(0xFF1D4FC4)),
                start = Offset.Zero,
                end = Offset(this.size.width, this.size.height),
            ),
            topLeft = Offset.Zero,
            size = this.size,
            cornerRadius = CornerRadius(26f * s, 26f * s),
        )
        // 后层页面（向左倾斜的浅色页）
        val back = Path().apply {
            moveTo(24f * s, 31f * s)
            lineTo(50f * s, 23f * s)
            lineTo(72f * s, 40f * s)
            lineTo(70f * s, 79f * s)
            lineTo(44f * s, 87f * s)
            lineTo(22f * s, 71f * s)
            close()
        }
        drawPath(back, Color.White.copy(alpha = 0.58f))
        // 前层页面（白色）
        val front = Path().apply {
            moveTo(38f * s, 31f * s)
            lineTo(66f * s, 31f * s)
            lineTo(84f * s, 49f * s)
            lineTo(84f * s, 81f * s)
            lineTo(38f * s, 81f * s)
            close()
        }
        drawPath(front, Color.White)
        // 折角
        val fold = Path().apply {
            moveTo(66f * s, 31f * s)
            lineTo(84f * s, 49f * s)
            lineTo(66f * s, 49f * s)
            close()
        }
        drawPath(fold, Color(0xFFC9DCFF))
        // 文字线
        val lineColor = Color(0xFF2B6BE6)
        drawRoundRect(lineColor, pt(46f, 56f), size(28f, 4.5f), CornerRadius(2.2f * s, 2.2f * s))
        drawRoundRect(lineColor, pt(46f, 65f), size(28f, 4.5f), CornerRadius(2.2f * s, 2.2f * s))
        drawRoundRect(lineColor, pt(46f, 74f), size(17f, 4.5f), CornerRadius(2.2f * s, 2.2f * s))
    }
}
