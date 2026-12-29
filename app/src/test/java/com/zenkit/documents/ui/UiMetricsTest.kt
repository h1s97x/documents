package com.zenkit.documents.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class UiMetricsTest {

    @Test
    fun nonPositiveBaseReturnsZero() {
        assertEquals(0, scaledHeightDp(0, 1.3f))
        assertEquals(0, scaledHeightDp(-10, 1.3f))
    }

    @Test
    fun defaultFontScaleKeepsBaseHeight() {
        assertEquals(52, scaledHeightDp(52, 1f))
        assertEquals(46, scaledHeightDp(46, 1f))
    }

    @Test
    fun largerFontScaleCeilsScaledHeight() {
        // 46 * 1.25 = 57.5 -> 58
        assertEquals(58, scaledHeightDp(46, 1.25f))
        assertEquals(78, scaledHeightDp(52, 1.5f))
    }

    @Test
    fun scaleIsClampedBetweenOneAndOneAndHalf() {
        assertEquals(52, scaledHeightDp(52, 0.85f))
        assertEquals(78, scaledHeightDp(52, 2f))
    }
}
