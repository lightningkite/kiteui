package com.lightningkite.kiteui.models

import com.lightningkite.kiteui.views.AndroidAppContext
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class RemTest {
    @Test
    fun remFollowsFontScale() {
        AndroidAppContext.applicationCtx = RuntimeEnvironment.getApplication()
        val density = AndroidAppContext.density
        assertEquals(14 * density, 1.rem.value)
        RuntimeEnvironment.setFontScale(2f)
        assertEquals(28 * density, 1.rem.value)
        assertEquals(density, 1.dp.value)
    }
}
