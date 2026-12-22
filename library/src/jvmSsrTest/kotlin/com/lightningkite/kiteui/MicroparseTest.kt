package com.lightningkite.kiteui

import com.lightningkite.kiteui.dom.analyzeTagInside
import com.lightningkite.kiteui.dom.parseMinimalHtmlNodes
import com.lightningkite.kiteui.dom.starts
import kotlin.test.Test
import kotlin.test.assertEquals

class MicroparseTest {

    @Test fun secure() {
        val base = """
            <script> TEE HEE HEE </script>
            <button onclick="DIE">HEEE HEE</button>
            <p> Test <br> Content </p>
        """.trimIndent().parseMinimalHtmlNodes()
        base.let { println(it) }
        base.forEach { it.secure() }
        base.let { println(it) }
    }

    @Test fun malformed() {
        val base = """
            Something <
        """.trimIndent().parseMinimalHtmlNodes()
        base.let { println(it) }
        base.forEach { it.secure() }
        base.let { println(it) }
    }

    @Test fun malformed2() {
        val base = """
            Yeah, it's a special <p> Hello World! </
        """.trimIndent().parseMinimalHtmlNodes()
        base.let { println(it) }
        base.forEach { it.secure() }
        base.let { println(it) }
    }

    @Test fun full() {
        """
            <div class="UF5u5" other = "x" otheasr = "x" yet="another"><div class="ZHUJ9 _2SqQ">All the errors detected are listed below, from left to right, as they appear in the pattern.</div><div><span class="KrSXE w_XEF YmAvV">/</span> <span>An unescaped delimiter must be escaped; in most languages with a backslash (<span class="T0laQ"><span>\</span></span>)</span></div><div><span class="KrSXE w_XEF YmAvV">?</span> The preceding token is not quantifiable</div><div><span class="KrSXE w_XEF YmAvV">/</span> <span>An unescaped delimiter must be escaped; in most languages with a backslash (<span class="T0laQ"><span>\</span></span>)</span></div><div><span class="KrSXE w_XEF YmAvV">?</span> The preceding token is not quantifiable</div></div>
        """.trimIndent().parseMinimalHtmlNodes().let { println(it) }
    }

    @Test fun simple() {
        """
            <p>Test</p>
        """.trimIndent().parseMinimalHtmlNodes().let { println(it) }
    }

    @Test fun whitespaceBetweenTagsCollapsesToOneSpace() {
        // Rendered with `pre-line`, a kept newline here would show as a blank line between the paragraphs.
        assertEquals(
            "<p >a</p> <p ><b >b</b> <i >c</i></p>",
            "<p>a</p>\n  <p><b>b</b> <i>c</i></p>".parseMinimalHtmlNodes().joinToString(""),
        )
    }

    @Test
    fun testPrinting() {
        """
                        <p>Test</p>
        """.trimIndent().starts(
            onTag = {
                it.analyzeTagInside { tagName, start, end, kvs ->
                    println("TAG: $tagName $start $end $kvs")
                }
            },
            onContent = { println("CONTENT: $it") },
        )
    }

    @Test
    fun testTagAnalysis() {
        "div".analyzeTagInside { tagName, start, end, kvs ->
            assertEquals("div", tagName)
            assertEquals(true, start)
            assertEquals(false, end)
            assertEquals(mapOf(), kvs)
        }
        "/ div".analyzeTagInside { tagName, start, end, kvs ->
            assertEquals("div", tagName)
            assertEquals(false, start)
            assertEquals(true, end)
            assertEquals(mapOf(), kvs)
        }
        "/div".analyzeTagInside { tagName, start, end, kvs ->
            assertEquals("div", tagName)
            assertEquals(false, start)
            assertEquals(true, end)
            assertEquals(mapOf(), kvs)
        }
        "div/".analyzeTagInside { tagName, start, end, kvs ->
            assertEquals("div", tagName)
            assertEquals(true, start)
            assertEquals(true, end)
            assertEquals(mapOf(), kvs)
        }
        "div attr".analyzeTagInside { tagName, start, end, kvs ->
            assertEquals("div", tagName)
            assertEquals(true, start)
            assertEquals(false, end)
            assertEquals(mapOf("attr" to ""), kvs)
        }
        "div attr='x'".analyzeTagInside { tagName, start, end, kvs ->
            assertEquals("div", tagName)
            assertEquals(true, start)
            assertEquals(false, end)
            assertEquals(mapOf("attr" to "x"), kvs)
        }
        "div attr='x' attr2".analyzeTagInside { tagName, start, end, kvs ->
            assertEquals("div", tagName)
            assertEquals(true, start)
            assertEquals(false, end)
            assertEquals(mapOf("attr" to "x", "attr2" to ""), kvs)
        }
        "div attr='x' attr2 /".analyzeTagInside { tagName, start, end, kvs ->
            assertEquals("div", tagName)
            assertEquals(true, start)
            assertEquals(true, end)
            assertEquals(mapOf("attr" to "x", "attr2" to ""), kvs)
        }
    }

    private fun rendered(html: String) = html.parseMinimalHtmlNodes().onEach { it.secure() }.joinToString("")

    @Test
    fun characterReferencesInAttributesMeanTheSameAfterRendering() {
        assertEquals("<a href=\"/search?a=1&amp;b=2\">x</a>", rendered("<a href=\"/search?a=1&amp;b=2\">x</a>"))
        assertEquals("<a href=\"/search?a=1&amp;b=2\">x</a>", rendered("<a href=\"/search?a=1&b=2\">x</a>"))
        assertEquals("<a href=\"/search?a=1&amp;lt=2&amp;gte=3&amp;amplitude=4\">x</a>", rendered("<a href=\"/search?a=1&lt=2&gte=3&amplitude=4\">x</a>"))
        assertEquals("<a href=\"/a:b\">x</a>", rendered("<a href=\"&#x2F;a&#58b\">x</a>"))
    }

    @Test
    fun unsupportedLinksAreRemovedHoweverTheyAreWritten() {
        for (href in listOf("other&#58;thing", "oth&#101;r:thing", "oth&#x65;r:thing", "oth&#0000101r:thing")) {
            assertEquals("<a >x</a>", rendered("<a href=\"$href\">x</a>"), href)
        }
    }
}
