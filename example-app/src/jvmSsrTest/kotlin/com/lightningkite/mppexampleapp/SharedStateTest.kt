package com.lightningkite.mppexampleapp

import com.lightningkite.kiteui.ssr.SsrRouter
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** The first page that uses shared state is also the one that makes it, so only the next can tell: render each twice. */
class SharedStateTest {
    @Test
    fun noPageSharesStateWithAnother() = runBlocking {
        val router = SsrRouter(AutoRoutes, defaultTheme, appWrapper = { navigator -> app(navigator) })
        val sources = listOf("src/commonMain", "example-app/src/commonMain").map(::File).first { it.isDirectory }
        val routes = sources.walk().filter { it.extension == "kt" }
            .flatMap { Regex("@Routable\\(\"([^\"{]*)\"\\)").findAll(it.readText()) }
            .map { "/" + it.groupValues[1].trim('/') }.toSortedSet()
        // The one changes the theme that apps give their root, before there is any page; the server has no maps.
        routes -= setOf("/color-test", "/map-view-test")
        val failures = List(2) { routes }.flatten().mapNotNull { route ->
            try {
                router.renderOrFallbackWithPreload(route)
                null
            } catch (e: Exception) {
                "$route: $e"
            }
        }
        assertEquals(emptyList(), failures)
    }
}
