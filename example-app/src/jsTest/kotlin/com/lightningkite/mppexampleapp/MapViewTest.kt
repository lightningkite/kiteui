@file:OptIn(DelicateCoroutinesApi::class, ExperimentalKiteUi::class, Untested::class)

package com.lightningkite.mppexampleapp

import com.lightningkite.kiteui.ExperimentalKiteUi
import com.lightningkite.kiteui.Untested
import com.lightningkite.kiteui.map.Camera
import com.lightningkite.kiteui.map.I_SWEAR_ON_MY_JOB
import com.lightningkite.kiteui.map.MapView
import com.lightningkite.kiteui.map.Style
import com.lightningkite.kiteui.map.mapView
import com.lightningkite.kiteui.models.Theme
import com.lightningkite.kiteui.models.px
import com.lightningkite.kiteui.root
import com.lightningkite.kiteui.views.direct.frame
import com.lightningkite.kiteui.views.direct.sizeConstraints
import com.lightningkite.services.data.GeoCoordinate
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration

class MapViewTest {
    private suspend fun loadedMap(): MapView {
        lateinit var map: MapView
        root(Theme(id = "unitTest")) {
            sizeConstraints(width = 300.px, height = 300.px).frame {
                map = mapView(I_SWEAR_ON_MY_JOB.I_DO_NOT_NEED_ATTRIBUTION) {
                    style = Style.Json("""{"version":8,"sources":{},"layers":[]}""")
                    camera.zoom = 4.0
                    camera.bearing = 30.0
                    camera.pitch = 20.0
                }
            }
        }
        delay(500)
        return map
    }

    @Test
    fun aJsonStyleIsNotTakenForAUrl() = GlobalScope.promise {
        val map = loadedMap()
        assertIs<Style.Json>(map.style)

        val next = Style.Json("""{"version":8,"name":"next","sources":{},"layers":[]}""")
        map.style = next
        assertEquals(next, map.style)
    }

    @Test
    fun easingOnlyTheCenterKeepsTheRest() = GlobalScope.promise {
        val map = loadedMap()
        map.camera.ease(Camera.AnimateTo(center = GeoCoordinate(10.0, 20.0), duration = Duration.ZERO))
        delay(100)
        assertMovedOnlyTheCenter(map)
    }

    @Test
    fun flyingOnlyTheCenterKeepsTheRest() = GlobalScope.promise {
        val map = loadedMap()
        map.camera.fly(Camera.AnimateTo(center = GeoCoordinate(10.0, 20.0), duration = Duration.ZERO))
        delay(100)
        assertMovedOnlyTheCenter(map)
    }

    private fun assertMovedOnlyTheCenter(map: MapView) {
        assertEquals(10.0, map.camera.center.latitude, 1e-6)
        assertEquals(20.0, map.camera.center.longitude, 1e-6)
        assertEquals(4.0, map.camera.zoom, 1e-6)
        assertEquals(30.0, map.camera.bearing, 1e-6)
        assertEquals(20.0, map.camera.pitch, 1e-6)
    }
}
