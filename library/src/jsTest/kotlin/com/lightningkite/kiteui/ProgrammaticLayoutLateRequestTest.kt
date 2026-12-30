@file:OptIn(DelicateCoroutinesApi::class)

package com.lightningkite.kiteui

import com.lightningkite.kiteui.models.Size
import com.lightningkite.kiteui.models.Theme
import com.lightningkite.kiteui.views.direct.ProgrammaticLayout
import com.lightningkite.kiteui.views.direct.ProgrammaticLayoutDelegate
import com.lightningkite.kiteui.views.direct.ProgrammingLayoutInProgress
import com.lightningkite.kiteui.views.direct.programmatic
import kotlinx.browser.window
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.promise
import kotlin.test.Test
import kotlin.test.assertEquals

class ProgrammaticLayoutLateRequestTest {
    @Test
    fun aRequestRightAfterAPassGetsAnotherPass() = GlobalScope.promise {
        var askAfterNextPass = false
        var asked = false
        var passesAfterAsking = 0
        lateinit var view: ProgrammaticLayout
        root(Theme(id = "unitTest")) {
            view = programmatic {
                delegate = object : ProgrammaticLayoutDelegate by ProgrammaticLayoutDelegate.AllFull {
                    override fun layout(layout: ProgrammaticLayout, inProgress: ProgrammingLayoutInProgress, within: Size) {
                        if (asked) passesAfterAsking++
                        if (!askAfterNextPass) return
                        askAfterNextPass = false
                        window.setTimeout({
                            asked = true
                            layout.invalidateLayout()
                        }, 0)
                    }
                }
            }
        }
        // Sizing the page for the first time causes passes of its own.
        delay(500)
        askAfterNextPass = true
        view.invalidateLayout()
        delay(500)
        assertEquals(1, passesAfterAsking)
    }
}
