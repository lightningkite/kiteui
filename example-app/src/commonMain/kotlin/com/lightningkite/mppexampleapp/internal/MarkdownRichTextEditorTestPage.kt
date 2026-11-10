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

// Fixtures use the canonical forms the serializer emits (asterisk list markers, four-space
// list nesting, no language tag on fences) so a roundtrip that reproduces them exactly
// reads PASS.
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
        "Heading code",
        """
            # Heading with `code` inside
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
        "List styles",
        """
            * **bold item**
            * *italic item*
            * ~~struck item~~
            * `code item`

            1. **bold ordered**
            2. *italic ordered*
        """.trimIndent()
    ),
    EditorFixture(
        "Sub-lists",
        """
            1. first ordered
                1. nested ordered
                2. nested ordered two
            2. second ordered
                * nested unordered
        """.trimIndent()
    ),
    EditorFixture(
        "Deep nesting",
        """
            * level one
                1. level two
                    * level three with **bold** and `code`
        """.trimIndent()
    ),
    EditorFixture(
        "Loose item",
        """
            * first paragraph of the item

                second paragraph of the same item

            * next item
        """.trimIndent()
    ),
    EditorFixture(
        "Numbering",
        """
            10. ten
            11. eleven
            12. twelve
        """.trimIndent()
    ),
    EditorFixture(
        "Quote",
        """
            > a single line of quote
        """.trimIndent()
    ),
    EditorFixture(
        "Quote list",
        """
            > * alpha
            > * beta
        """.trimIndent()
    ),
    EditorFixture(
        "List quote",
        """
            * > quoted line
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
        "Fence content",
        """
            ```
            # not a heading
            * not a list
            [not a link](x)
            1. not ordered
            ```
        """.trimIndent()
    ),
    EditorFixture(
        "Links",
        """
            **bold before** [a plain link](https://example.com) *italic after*.
        """.trimIndent()
    ),
    EditorFixture(
        "Link in list",
        """
            * see [docs](https://example.com) here
            * second item
        """.trimIndent()
    ),
    EditorFixture(
        "Multi-tag",
        """
            **bold** and ~~**bold and struck**~~ and ***all three*** and *`italic code`*.
        """.trimIndent()
    ),
    EditorFixture(
        "Emphasis edges",
        """
            End with **bold**. Then *italic*! Then ~~strike~~, and finally `code`.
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
        "Kitchen",
        """
            # Kitchen sink

            Some **bold**, *italic* and `code` in a paragraph.

            > a quote line

            ```
            code line
            ```

            * list item one
            * list item two
        """.trimIndent()
    ),
    EditorFixture("Empty", ""),
)

// Each probe pins a gap that is known (or likely) to fail today; they sit apart so a DIFF
// here never taints a fixture that must pass.
private val probeFixtures = listOf(
    EditorFixture(
        "Line breaks",
        """
            First source line
            second source line of the same paragraph.

            > quote line one
            > quote line two
        """.trimIndent()
    ),
    EditorFixture(
        "Heading bold",
        """
            # **bold heading** with normal
        """.trimIndent()
    ),
    EditorFixture(
        "Styled link",
        """
            [**bold link text**](https://example.com) around *plain*.
        """.trimIndent()
    ),
    EditorFixture(
        "Fence lang",
        """
            ```kotlin
            val x = 1
            ```
        """.trimIndent()
    ),
    EditorFixture(
        "Nested emphasis",
        """
            **bold with *italic* inside** and ~~strike with **bold** inside~~.
        """.trimIndent()
    ),
    EditorFixture(
        "Blank after list",
        """
            * item one
            * item two

            After the list.
        """.trimIndent()
    ),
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

        fun loadFixture(fixture: EditorFixture) {
            expected.value = fixture.markdown
            source.value = fixture.markdown
            // The binding settles synchronously: source now holds serialize(parse(fixture)),
            // so comparing it against the fixture shows whether the roundtrip was lossless.
            baseline.value = source.value
            roundtrip.value = source.value == fixture.markdown
        }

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
                                onClick { loadFixture(fixture) }
                            }
                        }
                    }
                }
            }

            card.col {
                h3("Probes - expected DIFF")
                probeFixtures.chunked(3).forEach { group ->
                    row {
                        group.forEach { fixture ->
                            button {
                                text(fixture.name)
                                onClick { loadFixture(fixture) }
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
                text("Lists: unordered items show a bullet point in the editor - typed, loaded and Enter-continued alike - while the raw markdown keeps the asterisk.")
                text("Visuals: code shows monospace plus a tint, including fences loaded from a fixture.")
                text("Roundtrip: the badge reads PASS right after a load. Roundtrip DIFF without touching the editor means a serializer bug - note which fixture.")
                text("Multiple tags: apply two buttons to the same selection (bold, then strike). The Multi-tag fixture holds the combinations that must serialize and reload intact.")
                text("Indent: pressing indent on an ordered item renumbers it as the first item of its sublist (1.); indenting another item beside an existing sublist numbers it after its sibling.")
                text("Reload: edit a fixture, then press its button again - the editor must return to the fixture exactly.")
                text("Probes pin known gaps: they read DIFF on Android today, while several already pass on the web. A PASS where you expect red means that gap is fixed on this platform.")
            }
        }
    }
}
