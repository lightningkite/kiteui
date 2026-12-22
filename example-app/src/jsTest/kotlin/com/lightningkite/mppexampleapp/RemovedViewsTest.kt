@file:OptIn(DelicateCoroutinesApi::class, ExperimentalKiteUi::class, Untested::class)

package com.lightningkite.mppexampleapp

import com.lightningkite.kiteui.ExperimentalKiteUi
import com.lightningkite.kiteui.Untested
import com.lightningkite.kiteui.lottie.models.LottieRaw
import com.lightningkite.kiteui.lottie.views.direct.lottie
import com.lightningkite.kiteui.map.Camera
import com.lightningkite.kiteui.map.I_SWEAR_ON_MY_JOB
import com.lightningkite.kiteui.map.MapView
import com.lightningkite.kiteui.map.Style
import com.lightningkite.kiteui.map.mapView
import com.lightningkite.kiteui.models.Theme
import com.lightningkite.kiteui.models.px
import com.lightningkite.kiteui.root
import com.lightningkite.kiteui.views.direct.Frame
import com.lightningkite.kiteui.views.direct.frame
import com.lightningkite.kiteui.views.direct.sizeConstraints
import com.lightningkite.kiteui.views.native
import com.lightningkite.services.data.GeoCoordinate
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration

// Both libraries keep running, and hold on to the page, until they are told that the view is gone.
class RemovedViewsTest {
    @Test
    fun aRemovedAnimationIsDestroyed() = GlobalScope.promise {
        lateinit var container: Frame
        root(Theme(id = "unitTest")) {
            container = frame {
                lottie(LottieRaw("""{"v":"5.5.7","fr":30,"ip":0,"op":60,"w":100,"h":100,"layers":[]}"""), "Animation")
            }
        }
        val element = container.children.single().native.element!!
        var destroyed = 0
        element.asDynamic()._lottieAnimation.addEventListener("destroy") { destroyed++ }

        container.clearChildren()

        assertEquals(1, destroyed)
    }

    @Test
    fun aRemovedMapIsRemovedFromMapLibre() = GlobalScope.promise {
        lateinit var container: Frame
        lateinit var map: MapView
        root(Theme(id = "unitTest")) {
            container = sizeConstraints(width = 300.px, height = 300.px).frame {
                map = mapView(I_SWEAR_ON_MY_JOB.I_DO_NOT_NEED_ATTRIBUTION) {
                    style = Style.Url("data:application/json,{\"version\":8,\"sources\":{},\"layers\":[]}")
                }
            }
        }
        delay(500)
        val element = map.native.element!!
        assertEquals(1, element.getElementsByTagName("canvas").length)

        container.clearChildren()

        assertEquals(0, element.getElementsByTagName("canvas").length)
    }

    @Test
    fun aRemovedMapKeepsWhereTheUserMovedIt() = GlobalScope.promise {
        lateinit var container: Frame
        lateinit var map: MapView
        root(Theme(id = "unitTest")) {
            container = sizeConstraints(width = 300.px, height = 300.px).frame {
                map = mapView(I_SWEAR_ON_MY_JOB.I_DO_NOT_NEED_ATTRIBUTION) {
                    style = Style.Url("data:application/json,{\"version\":8,\"sources\":{},\"layers\":[]}")
                }
            }
        }
        delay(500)
        map.camera.ease(Camera.AnimateTo(GeoCoordinate(10.0, 20.0), 5.0, 0.0, Camera.Padding(), 0.0, Duration.ZERO))
        delay(100)
        assertEquals(5.0, map.camera.zoom)

        container.clearChildren()

        assertEquals(5.0, map.camera.zoom)
    }
}
