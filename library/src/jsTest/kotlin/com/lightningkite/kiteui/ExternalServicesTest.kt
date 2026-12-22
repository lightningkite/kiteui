package com.lightningkite.kiteui

import com.lightningkite.kiteui.views.ElementContext
import kotlinx.browser.window
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ExternalServicesTest {
    private val services = JsExternalServices(ElementContext("/"))
    private val opened = ArrayList<List<String?>>()
    private val realOpen: dynamic = window.asDynamic().open

    init {
        window.asDynamic().open = { url: String, target: String?, features: String? ->
            opened += listOf(url, target, features)
            null
        }
    }

    @AfterTest
    fun restore() {
        window.asDynamic().open = realOpen
    }

    @Test
    fun linksOpenInTheRequestedTab() {
        services.openLink("https://example.com", newTab = true)
        services.openLink("otpauth://totp/example", newTab = false)
        assertEquals(
            listOf(listOf<String?>("https://example.com", "_blank", "noopener"), listOf("otpauth://totp/example", "_self", null)),
            opened,
        )
    }

    @Test
    fun onlyAddressesAreOpened() {
        assertFailsWith<IllegalArgumentException> { services.openLink("javascript:void(0)") }
        assertFailsWith<IllegalArgumentException> { services.openLink(" java\nscript:void(0)", newTab = false) }
        assertEquals(listOf(), opened)
    }

    @Test
    fun aSocketsLogTagLeavesOutTheQuery() {
        val socket = WebSocketWrapper(org.w3c.dom.WebSocket("ws://localhost:18459/live?token=abc"))
        socket.close(1000, "")
        assertEquals("WS to ws://localhost:18459/live", socket.log!!.tag)
    }
}
