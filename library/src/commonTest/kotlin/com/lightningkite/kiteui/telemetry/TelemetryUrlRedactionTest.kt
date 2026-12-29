package com.lightningkite.kiteui.telemetry

import com.lightningkite.services.telemetry.TelemetryAttributes
import com.lightningkite.services.telemetry.TelemetryKeys

import com.lightningkite.kiteui.HttpMethod
import com.lightningkite.kiteui.HttpHeaders
import kotlinx.coroutines.test.runTest
import kotlin.test.*
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

/**
 * Credentials embedded in a URL (`https://user:pass@host/path`) never reach a recorded attribute, and ordinary
 * URLs are recorded unchanged.
 */
class TelemetryUrlRedactionTest {

    /** Runs instrumentFetch with a proceed that always fails, so the fetch span is still recorded. */
    private suspend fun fetch(t: Telemetry, url: String) {
        try {
            t.instrumentFetch(url, HttpMethod.GET, HttpHeaders(), null) { _, _, _, _ ->
                throw RuntimeException("mock failure")
            }
        } catch (_: RuntimeException) {
            // expected - the span is recorded on the failure path too
        }
    }

    @Test
    fun credentialsStrippedFromSpanHostAttribute() = runTest {
        val t = testTelemetry()
        fetch(t, "https://user:s3cr3t@example.com/api")

        val span = t.recordedSpans().single()
        val host = span.attributes[TelemetryKeys.Server.address]
        assertEquals("example.com", host, "host attribute should be stripped of credentials")

        val allValues = span.attributes.map.values.map { it.toString() }
        assertTrue(
            allValues.none { it.contains("s3cr3t") || it.contains("user:") },
            "credentials leaked into a span attribute: $allValues"
        )
    }

    @Test
    fun credentialsStrippedFromUrlPathAttributeToo() = runTest {
        val t = testTelemetry()
        fetch(t, "https://admin:hunter2@example.com/api/items?token=ignored")

        val urlPath = t.recordedSpans().single().attributes[TelemetryKeys.Url.path]
        assertFalse(urlPath!!.contains("hunter2"), "credentials leaked into url.path attribute: $urlPath")
    }

    @Test
    fun normalUrlWithoutCredentialsIsNotMangled() = runTest {
        val t = testTelemetry()
        fetch(t, "https://example.com/api/items")

        val span = t.recordedSpans().single()
        val host = span.attributes[TelemetryKeys.Server.address]
        assertEquals("example.com", host, "a plain host with no '@' must not be altered by the strip")
    }

    @Test
    fun normalUrlWithAtSignInPathIsNotMangled() = runTest {
        val t = testTelemetry()
        // '@' can legitimately appear in a path segment; only userinfo before the host should be stripped.
        fetch(t, "https://example.com/users/name@example.com/profile")

        val span = t.recordedSpans().single()
        val host = span.attributes[TelemetryKeys.Server.address]
        assertEquals("example.com", host, "host should be unaffected when '@' appears only in the path")
    }

    @Test
    fun urlsInMessagesAndStackTracesAreRecordedWithoutQueryOrCredentials() {
        val t = testTelemetry()
        t.reportError(
            Exception("Could not reach https://user:s3cr3t@example.com/api?token=abc", Exception("wss://example.com/live?token=abc failed")),
            TelemetryAttributes.empty,
        )

        val log = t.recordedLogs().single()
        assertEquals("Could not reach https://example.com/api", log.message)
        assertEquals("Could not reach https://example.com/api", log.error!!.message)
        for ((message, recorded) in listOf(
            "Fail to fetch /api?q=O'Brien(x)&token=abc" to "Fail to fetch /api",
            "https://user:p@ss@example.com/api#abc failed" to "https://example.com/api failed",
            "at f (https://example.com/app.js?v=9:10:512)" to "at f (https://example.com/app.js:10:512)",
            "Is it ready? 1/2 done" to "Is it ready? 1/2 done",
        )) {
            t.reportError(Exception(message), TelemetryAttributes.empty)
            assertEquals(recorded, t.recordedLogs().last().message)
        }
        assertFalse("abc" in log.error!!.stacktrace || "s3cr3t" in log.error!!.stacktrace, log.error!!.stacktrace)
    }

    @Test
    fun aMessageWithALongUnbrokenTextIsRecordedQuickly() {
        val t = testTelemetry()
        val image = "data:image/png;base64," + "iVBORw0KGgoAAAANSUhEUgAA/".repeat(12_000)
        val elapsed = measureTime {
            t.reportError(Exception("Could not load $image from https://example.com/a?token=abc"), TelemetryAttributes.empty)
        }

        assertEquals("Could not load $image from https://example.com/a", t.recordedLogs().single().message)
        // Milliseconds normally; far longer if the time grows with the square of the length.
        assertTrue(elapsed < 10.seconds, "took $elapsed")
    }
}
