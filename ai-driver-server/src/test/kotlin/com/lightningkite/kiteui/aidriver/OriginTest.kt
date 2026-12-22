package com.lightningkite.kiteui.aidriver

import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import java.net.http.WebSocket
import java.time.Duration
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OriginTest {
    private val port = ServerSocket(0).use { it.localPort }
    private val client = HttpClient.newHttpClient()

    init {
        thread(isDaemon = true) { serve(port) }
        var attempts = 0
        while (runCatching { post(null) }.isFailure) {
            check(attempts++ < 100) { "The server didn't start" }
            Thread.sleep(200)
        }
    }

    private fun post(origin: String?): Int {
        val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$port/"))
            .timeout(Duration.ofSeconds(10))
            .POST(HttpRequest.BodyPublishers.ofString("ls"))
        if (origin != null) request.header("Origin", origin)
        return client.send(request.build(), BodyHandlers.ofString()).statusCode()
    }

    private fun registers(app: String, origin: String?): Boolean {
        val builder = client.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10))
        if (origin != null) builder.header("Origin", origin)
        val address = URI("ws://127.0.0.1:$port/?app=$app&platform=js&postfix=x")
        val socket = runCatching { builder.buildAsync(address, object : WebSocket.Listener {}).join() }.getOrNull() ?: return false
        try {
            repeat(20) {
                if (apps.containsKey("$app-js-x")) return true
                Thread.sleep(50)
            }
            return false
        } finally {
            socket.abort()
        }
    }

    @Test
    fun appsAndToolsOnThisMachineConnect() {
        val origins = listOf(null, "http://localhost:8080", "https://app.localhost", "http://127.0.0.1:8941", "http://0.0.0.0:8941", "http://[::1]:8941")
        for ((index, origin) in origins.withIndex()) {
            assertEquals(200, post(origin), "$origin")
            assertTrue(registers("local$index", origin), "$origin")
        }
    }

    @Test
    fun pagesFromElsewhereDoNot() {
        for (origin in listOf("https://example.com", "http://localhost.example.com", "http://127.0.0.1.example.com", "null")) {
            assertEquals(403, post(origin), origin)
            assertFalse(registers("elsewhere", origin), origin)
        }
    }
}
