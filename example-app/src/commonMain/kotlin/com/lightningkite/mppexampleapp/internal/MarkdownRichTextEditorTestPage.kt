package com.lightningkite.mppexampleapp.internal

import com.lightningkite.kiteui.Routable
import com.lightningkite.kiteui.navigation.Page
import com.lightningkite.kiteui.reactive.*
import com.lightningkite.kiteui.views.*
import com.lightningkite.kiteui.views.direct.*
import com.lightningkite.reactive.core.Constant
import com.lightningkite.reactive.core.Reactive
import com.lightningkite.readable.Property

private data class EditorFixture(val name: String, val markdown: String)

// Fixtures use the canonical forms the serializer emits (asterisk list markers, no language
// tag on fences, blank line before a custom block's closing colons) so a roundtrip that
// reproduces them exactly reads PASS. Fixtures that are known not to round-trip yet sit in
// their own buttons so their DIFF does not taint the ones that should pass.
private val editorFixtures = listOf(
    EditorFixture(
        "Inline",
        """
            Plain text with **bold**, *italic*, ~~strikethrough~~ and `inline code` on one line.

            Separate **bold next to** *italic* styles without nesting.
        """.trimIndent()
    ),
    EditorFixture(
        "Headings",
        """
            # Heading one

            ## Heading two

            ### Heading three
        """.trimIndent()
    ),
    EditorFixture(
        "Lists",
        """
            * alpha
            * beta with `code`
            * gamma with **bold**
            1. first
            2. second
            3. third
        """.trimIndent()
    ),
    EditorFixture(
        "Quote",
        """
            > a single line of quote
        """.trimIndent()
    ),
    EditorFixture(
        "Code",
        """
            ```
            val x = 1

            val y = 2
            ```
        """.trimIndent()
    ),
    EditorFixture(
        "Table",
        """
            Left | Center | Right
            :--- | :---: | ---:
            a | b | c
            d | e | f
        """.trimIndent()
    ),
    EditorFixture(
        "Image+HR",
        """
            An image ![alt text](https://example.com/pic.png) inside a paragraph.

            ---

            Text after the rule.
        """.trimIndent()
    ),
    EditorFixture(
        "Links",
        """
            **bold before** [a plain link](https://example.com) *italic after*.
        """.trimIndent()
    ),
    EditorFixture(
        "Nested",
        """
            * parent item
              * child one
              * child two
        """.trimIndent()
    ),
    EditorFixture(
        "Tasks",
        """
            - [ ] unchecked task
            - [x] checked task
        """.trimIndent()
    ),
    EditorFixture(
        "Custom",
        """
            ::: note href="/docs"
            Some custom block text.

            :::
        """.trimIndent()
    ),
    EditorFixture(
        "BlockLink",
        """
            [> a quoted block link](https://example.com)
        """.trimIndent()
    ),
    EditorFixture(
        "Kitchen",
        """
            # Kitchen sink

            Some **bold**, *italic* and `code` in a paragraph.

            > a quote line

            ```
            code line
            ```

            A | B
            --- | ---
            1 | 2

            * list item one
            * list item two
        """.trimIndent()
    ),
    EditorFixture("Empty", ""),
)

@Routable("markdown-rich-text-editor-test")
object MarkdownRichTextEditorTestPage : Page {

    override val title: Reactive<String> = Constant("Editor Test")

    override fun ElementWriter.CanAddTheme.render(): Unit = run {
        // expected: the fixture source as loaded, never touched again until the next load.
        // source: two-way bound to the editor, so it always holds the live serialization.
        val expected = Property("")
        val source = Property("")
        // source as it stood right after the load settled; edits are measured against it.
        val baseline = Property("")
        // Whether serialize(parse(fixture)) reproduced the fixture at load time.
        val roundtrip = Property<Boolean?>(null)

        scrolling.col {
            padded.h1("MarkdownRichTextEditor Test")
            text("Load a fixture, then poke the editor. The roundtrip line and badge tell you immediately if serialization drifted.")

            card.col {
                h3("Fixtures")
                editorFixtures.chunked(3).forEach { group ->
                    row {
                        group.forEach { fixture ->
                            button {
                                text(fixture.name)
                                onClick {
                                    expected.value = fixture.markdown
                                    source.value = fixture.markdown
                                    // The binding settles synchronously: source now holds
                                    // serialize(parse(fixture)), so comparing it against the
                                    // fixture shows whether the roundtrip was lossless.
                                    baseline.value = source.value
                                    roundtrip.value = source.value == fixture.markdown
                                }
                            }
                        }
                    }
                }
            }

            card.col {
                h3("Editor")
                markdownRichTextEditor {
                    hint = "Load a fixture above, or type markdown here"
                    content bind source
                }
            }

            card.col {
                h3("Roundtrip")
                text {
                    ::content {
                        when (roundtrip()) {
                            null -> "Roundtrip at load: (no fixture loaded)"
                            true -> "Roundtrip at load: PASS"
                            false -> "Roundtrip at load: DIFF - serialization did not reproduce the fixture"
                        }
                    }
                }
                text {
                    ::content {
                        if (source() == baseline()) "Badge: PASS (untouched)" else "Badge: EDITED"
                    }
                }
                text {
                    ::content { "Serialized now:\n" + source() }
                }
                text {
                    ::content { "Expected:\n" + expected() }
                }
            }

            card.col {
                h3("Checklist")
                text("Buttons: select text, press to apply, press again to toggle off. With only a cursor, formatting applies to what you type next.")
                text("Enter: a plain line resets bold/italic/code. A code line continues the block. An empty code line exits it. List numbering continues.")
                text("Tag lights: Code and Code Block never light together. Quote and list buttons light from the line's text. No stale light after Enter.")
                text("Visuals: code shows monospace plus a tint, including fences loaded from a fixture.")
                text("Roundtrip: the badge reads PASS right after a load. Roundtrip DIFF without touching the editor means a serializer bug - note which fixture.")
                text("Known-suspect fixtures: Nested, Tasks and BlockLink are expected to show DIFF today (known gaps, not regressions).")
            }
        }
    }
}
