package com.lightningkite.kiteui.views

import com.lightningkite.kiteui.models.CornerRadii
import com.lightningkite.kiteui.models.CornerShape
import com.lightningkite.kiteui.models.dp
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGRectMake
import platform.QuartzCore.kCACornerCurveContinuous
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalForeignApi::class)
class CornerRadiusTest {
    @Test
    fun continuousCornersUseTheThemeRadius() {
        val layer = CAGradientLayerResizing()
        layer.setBounds(CGRectMake(0.0, 0.0, 100.0, 100.0))
        layer.desiredCornerRadius = CornerRadii.Fixed(8.dp)
        layer.desiredCornerShape = CornerShape.Continuous
        assertEquals(kCACornerCurveContinuous, layer.cornerCurve)
        assertEquals(8.0, layer.cornerRadius)
    }
}
