package com.zenkit.documents.ui

import kotlin.math.ceil

/**
 * 固定高度控件（主按钮、搜索框、视图切换等）随系统字体缩放适度增高，避免大字号下文字被裁切；
 * 缩放上限 1.5 倍，保持整体比例不过度膨胀。
 */
fun scaledHeightDp(baseDp: Int, fontScale: Float): Int {
    if (baseDp <= 0) return 0
    val scale = fontScale.coerceIn(1f, 1.5f)
    return ceil(baseDp * scale).toInt()
}
