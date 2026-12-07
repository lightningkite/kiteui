@file:OptIn(com.lightningkite.kiteui.OverrideOnly::class, kotlin.experimental.ExperimentalNativeApi::class)

package com.lightningkite.kiteui.views.l2

import com.lightningkite.kiteui.PerformanceInfo
import com.lightningkite.kiteui.UnsafeModifier
import com.lightningkite.kiteui.WeakReference
import com.lightningkite.kiteui.debugMode
import com.lightningkite.kiteui.markdown.MarkdownNode
import com.lightningkite.kiteui.markdown.MarkdownParser
import com.lightningkite.kiteui.models.*
import com.lightningkite.kiteui.views.*
import com.lightningkite.kiteui.views.direct.*
import com.lightningkite.reactive.core.BaseListenable
import com.lightningkite.reactive.core.MutableReactiveValue
import com.lightningkite.reactive.core.Signal
import kotlinx.cinterop.*
import platform.CoreGraphics.*
import platform.Foundation.*
import platform.UIKit.*
import platform.darwin.NSObject

private val OrderedListContinue = Regex("^\\d+\\.\\s+.*")
private val OrderedListPrefix = Regex("^(\\d+)\\.\\s+")
private val OrderedItemLine = Regex("^(\\s*)(\\d+)\\. ")
private val FlattenWhitespace = Regex("\\s+")

/** The order inline markers are opened in, so nested styles close and reopen predictably. */
private val StyleOrder = listOf("~~", "**", "*", "`")

/** Bold and italic travel together: everything that reads or rewrites a font keeps these. */
private val StyleTraits: UInt = UIFontDescriptorTraitBold or UIFontDescriptorTraitItalic

// ---------------------------------------------------------------------------
// Gesture selectors
//
// Shared with MarkdownRichTextEditorGestureIosTest so the recognizers and whatever has
// to answer them cannot drift apart. UIKit resolves the action by selector at fire time;
// a mismatch is a runtime NSInvalidArgumentException, invisible to the compiler.
// ---------------------------------------------------------------------------

internal val SwipeRightSelector = NSSelectorFromString("swipeRight:")
internal val SwipeLeftSelector = NSSelectorFromString("swipeLeft:")
internal val EditorGestureSelectors = listOf(SwipeRightSelector, SwipeLeftSelector)

// ---------------------------------------------------------------------------
// NSRange plumbing
//
// In these bindings `NSRange` is the raw struct and values are `CValue<NSRange>`;
// the fields are only readable inside `useContents`. These two helpers keep the
// call sites free of that noise.
// ---------------------------------------------------------------------------

private val CValue<NSRange>.start: Int get() = useContents { location.toInt() }
private val CValue<NSRange>.count: Int get() = useContents { length.toInt() }
private fun rangeOf(location: Int, length: Int): CValue<NSRange> =
    NSMakeRange(location.toULong(), length.toULong())

private fun lineStartOf(text: String, index: Int): Int {
    if (index <= 0) return 0
    val from = (index - 1).coerceAtMost(text.length - 1)
    if (from < 0) return 0
    val newline = text.lastIndexOf('\n', from)
    return if (newline == -1) 0 else newline + 1
}

private fun lineEndOf(text: String, from: Int): Int {
    if (from >= text.length) return text.length
    val newline = text.indexOf('\n', from)
    return if (newline == -1) text.length else newline
}

/** The first scroll view in this view's subtree, [this] included. */
internal fun UIView.findScrollView(): UIScrollView? {
    if (this is UIScrollView) return this
    for (subview in subviews) {
        (subview as? UIView)?.findScrollView()?.let { return it }
    }
    return null
}

/**
 * The long-press recognizers attached in this view's subtree.
 *
 * One with nothing bound to it still takes part: until it gives up - half a second after
 * touch-down, or as soon as the finger moves past its allowance - it competes with whatever
 * else wants the same touch, and losing that fight is what a swipe that goes nowhere looks
 * like.
 */
private fun UIView.longPressRecognizers(): List<UIGestureRecognizer> {
    val found = ArrayList<UIGestureRecognizer>()
    fun walk(view: UIView) {
        view.gestureRecognizers.orEmpty().forEach {
            if (it is UILongPressGestureRecognizer) found.add(it)
        }
        view.subviews.forEach { (it as? UIView)?.let { child -> walk(child) } }
    }
    walk(this)
    return found
}

private fun UIView.dropInertLongPressRecognizers() {
    longPressRecognizers().forEach { it.view?.removeGestureRecognizer(it) }
}

/**
 * How far to shift a pinned toolbar down so its bottom lands on the keyboard's top edge.
 *
 * [appliedBottomPadding] is what the container's own layout used to inset it, and
 * [keyboardInset] is the part of that the keyboard observer deliberately leaves *inside*
 * the container: it raises the container by `keyboardHeight - safeAreaInsets.bottom`, so the
 * home-indicator region stays under the keys. Cancelling the padding in full would put the
 * toolbar into the keyboard by exactly [keyboardInset] - a whole toolbar's worth of coverage
 * on a notched device, and no visible effect on one without a home indicator.
 */
internal fun pinnedToolbarShift(appliedBottomPadding: Double, keyboardInset: Double): Double =
    appliedBottomPadding - keyboardInset

// ---------------------------------------------------------------------------
// Fonts
// ---------------------------------------------------------------------------

/**
 * Whether a font is monospaced. The symbolic trait is authoritative; the name check
 * covers fonts that do not report it, and is case-insensitive so `Menlo-Regular` and
 * `.SF Mono` both match while `.AppleSystemUIFont` does not.
 */
internal fun UIFont.isCodeFont(): Boolean =
    (fontDescriptor.symbolicTraits and UIFontDescriptorTraitMonoSpace) != 0u ||
            fontName.contains("Mono", ignoreCase = true) ||
            fontName.contains("Courier", ignoreCase = true) ||
            fontName.contains("Menlo", ignoreCase = true)

private fun defaultFont(): UIFont = UIFont.systemFontOfSize(UIFont.systemFontSize)

/** This font with [trait] forced on or off, at the same size. */
private fun UIFont.withTrait(trait: UInt, on: Boolean): UIFont {
    val traits = fontDescriptor.symbolicTraits
    val updated = if (on) traits or trait else traits and trait.inv()
    if (updated == traits) return this
    val descriptor = fontDescriptor.fontDescriptorWithSymbolicTraits(updated) ?: return this
    return UIFont.fontWithDescriptor(descriptor, pointSize)
}

/** This font at [size], keeping its symbolic traits. */
private fun UIFont.withSize(size: Double): UIFont =
    UIFont.fontWithDescriptor(fontDescriptor, size)

/** Monospaced variant at this font's size, keeping bold and italic. */
private fun UIFont.asCodeFont(): UIFont {
    val base = UIFont.monospacedSystemFontOfSize(pointSize, UIFontWeightRegular)
    val traits = fontDescriptor.symbolicTraits and StyleTraits
    if (traits == 0u) return base
    val descriptor = base.fontDescriptor.fontDescriptorWithSymbolicTraits(traits) ?: return base
    return UIFont.fontWithDescriptor(descriptor, base.pointSize)
}

/** Proportional system font at this font's size, keeping bold and italic. */
private fun UIFont.asPlainFont(): UIFont {
    val base = UIFont.systemFontOfSize(pointSize)
    val traits = fontDescriptor.symbolicTraits and StyleTraits
    if (traits == 0u) return base
    val descriptor = base.fontDescriptor.fontDescriptorWithSymbolicTraits(traits) ?: return base
    return UIFont.fontWithDescriptor(descriptor, base.pointSize)
}

/** Heading level 1-3 for a font, decided by point size against the shared factors. */
internal fun headingLevelFor(font: UIFont?): Int {
    if (font == null) return 0
    val base = UIFont.systemFontSize
    return when {
        font.pointSize >= base * HEADING1_FACTOR.toDouble() -> 1
        font.pointSize >= base * HEADING2_FACTOR.toDouble() -> 2
        font.pointSize >= base * HEADING3_FACTOR.toDouble() -> 3
        else -> 0
    }
}

// ---------------------------------------------------------------------------
// Attribute helpers
// ---------------------------------------------------------------------------

private fun fontAt(attributed: NSAttributedString, index: Int): UIFont? {
    if (index < 0 || index >= attributed.length.toInt()) return null
    return attributed.attribute(NSFontAttributeName, atIndex = index.toULong(), effectiveRange = null) as? UIFont
}

/**
 * Rewrites the font across [range], one run per distinct result of [transform].
 *
 * Per character rather than through `enumerateAttribute` so gaps without a font are
 * covered too, and so [transform] always sees the font that was actually there -
 * the whole point is to merge into it instead of replacing it, which is what dropped
 * a heading's inline code and one half of every nested emphasis on this platform.
 */
private fun NSMutableAttributedString.updateFonts(
    range: CValue<NSRange>,
    transform: (UIFont?) -> UIFont,
) {
    val start = range.start
    val total = range.count
    if (total <= 0 || start >= length.toInt()) return
    val end = minOf(start + total, length.toInt())
    var runStart = start
    var runFont = transform(fontAt(this, start))
    var i = start + 1
    while (i < end) {
        val next = transform(fontAt(this, i))
        if (next != runFont) {
            addAttribute(NSFontAttributeName, runFont, rangeOf(runStart, i - runStart))
            runStart = i
            runFont = next
        }
        i++
    }
    addAttribute(NSFontAttributeName, runFont, rangeOf(runStart, end - runStart))
}

/** True when every character in [start, until) carries a monospaced font. */
private fun isCodeLine(attributed: NSAttributedString, start: Int, until: Int): Boolean {
    if (start >= until) return false
    for (c in start until until) {
        val font = fontAt(attributed, c) ?: return false
        if (!font.isCodeFont()) return false
    }
    return true
}

/** The monospaced run containing [index], widened to both ends. */
private fun codeRunAround(attributed: NSAttributedString, index: Int): IntRange {
    val total = attributed.length.toInt()
    var start = index.coerceIn(0, total)
    var end = start
    while (start > 0 && fontAt(attributed, start - 1)?.isCodeFont() == true) start--
    while (end < total && fontAt(attributed, end)?.isCodeFont() == true) end++
    return start until end
}

private fun urlOfString(value: Any?): String = when (value) {
    is NSURL -> value.absoluteString ?: ""
    is String -> value
    else -> ""
}

// ---------------------------------------------------------------------------
// Markdown -> attributed text
// ---------------------------------------------------------------------------

/**
 * Renders markdown into an attributed string using the editor's model: markdown syntax
 * is literal text (list markers, quote markers, fences), so what comes out serializes
 * straight back to what went in.
 *
 * Internal so the roundtrip test can drive the real pipeline without a view hierarchy.
 */
internal fun attributedFromMarkdown(markdown: String): NSAttributedString {
    if (markdown.isBlank()) return NSAttributedString.create(string = "")
    val doc = MarkdownParser().parse(markdown)
    val builder = NSMutableAttributedString.create(string = "")
    renderNode(doc, builder, 0)
    return builder
}

private fun NSMutableAttributedString.appendText(value: String) {
    if (value.isEmpty()) return
    appendAttributedString(NSAttributedString.create(string = value))
}

/**
 * Renders a list item's children: blocks inside an item carry no trailing blank lines of
 * their own - a nested list follows on the next line, other blocks after a blank line -
 * and the item itself contributes a single line break.
 */
private fun NSMutableAttributedString.appendItemChildren(children: List<MarkdownNode>, depth: Int) {
    children.forEachIndexed { index, child ->
        val childStart = length.toInt()
        val isList = child is MarkdownNode.OrderedList || child is MarkdownNode.UnorderedList
        // Only the first block continues the marker's line; later ones start a new line and
        // must align under the marker (four spaces per level, the indent the parser strips
        // back down). Nested lists indent themselves through the depth they render with.
        if (index > 0 && !isList) appendText("    ".repeat(depth + 1))
        renderNode(child, this, if (isList) depth + 1 else depth)
        while (length.toInt() > childStart && string.endsWith("\n")) {
            deleteCharactersInRange(rangeOf(length.toInt() - 1, 1))
        }
        if (index < children.lastIndex) {
            val next = children[index + 1]
            appendText(
                if (next is MarkdownNode.OrderedList || next is MarkdownNode.UnorderedList) "\n" else "\n\n"
            )
        }
    }
    appendText("\n")
}

/**
 * A list item holding more than one block ends with a blank line before the next item -
 * that is what the web serializer emits for the same item, and without it the two
 * platforms disagree on the markdown. Items whose last block is a nested list join
 * without a blank there, so they are exempt.
 */
private fun NSMutableAttributedString.appendBlankAfterMultiBlockItem(
    item: MarkdownNode.ListItemNode,
    hasNextItem: Boolean,
) {
    if (!hasNextItem || item.children.size <= 1) return
    val last = item.children.last()
    if (last is MarkdownNode.OrderedList || last is MarkdownNode.UnorderedList) return
    appendText("\n")
}

private fun renderNode(node: MarkdownNode, builder: NSMutableAttributedString, depth: Int) {
    when (node) {
        is MarkdownNode.Document -> node.children.forEachIndexed { index, child ->
            renderNode(child, builder, depth)
            // Consecutive top-level lists are serialized with a blank line between them,
            // which is what the web serializer emits for the same document.
            val next = node.children.getOrNull(index + 1)
            // A list already ends with a single line break, so one more is the blank line
            // that separates it from whatever follows - which is what the web serializer
            // emits. Without it `* a\n* b\n\nAfter` reloads as two blocks with no gap.
            if (child is MarkdownNode.OrderedList || child is MarkdownNode.UnorderedList) {
                if (next != null) builder.appendText("\n")
            }
        }

        is MarkdownNode.Paragraph -> {
            node.content.forEach { renderNode(it, builder, depth) }
            builder.appendText("\n\n")
        }

        is MarkdownNode.Heading -> {
            val start = builder.length.toInt()
            node.content.forEach { renderNode(it, builder, depth) }
            val factor = when (node.level) {
                1 -> HEADING1_FACTOR.toDouble()
                2 -> HEADING2_FACTOR.toDouble()
                3 -> HEADING3_FACTOR.toDouble()
                else -> 1.0
            }
            val targetSize = UIFont.systemFontSize * factor
            // Merged, not assigned: inline code and italic inside the heading have to survive.
            builder.updateFonts(rangeOf(start, builder.length.toInt() - start)) { existing ->
                val base = existing ?: UIFont.boldSystemFontOfSize(targetSize)
                base.withSize(targetSize).withTrait(UIFontDescriptorTraitBold, true)
            }
            builder.appendText("\n\n")
        }

        is MarkdownNode.Text -> builder.appendText(node.content)

        is MarkdownNode.Bold -> {
            val start = builder.length.toInt()
            node.children.forEach { renderNode(it, builder, depth) }
            builder.updateFonts(rangeOf(start, builder.length.toInt() - start)) {
                (it ?: defaultFont()).withTrait(UIFontDescriptorTraitBold, true)
            }
        }

        is MarkdownNode.Italic -> {
            val start = builder.length.toInt()
            node.children.forEach { renderNode(it, builder, depth) }
            builder.updateFonts(rangeOf(start, builder.length.toInt() - start)) {
                (it ?: defaultFont()).withTrait(UIFontDescriptorTraitItalic, true)
            }
        }

        is MarkdownNode.Strikethrough -> {
            val start = builder.length.toInt()
            node.children.forEach { renderNode(it, builder, depth) }
            builder.addAttribute(
                NSStrikethroughStyleAttributeName,
                NSUnderlineStyleSingle,
                rangeOf(start, builder.length.toInt() - start)
            )
        }

        is MarkdownNode.InlineCode -> {
            val start = builder.length.toInt()
            builder.appendText(node.content)
            builder.updateFonts(rangeOf(start, builder.length.toInt() - start)) {
                (it ?: defaultFont()).asCodeFont()
            }
        }

        is MarkdownNode.Link -> {
            val start = builder.length.toInt()
            node.children.forEach { renderNode(it, builder, depth) }
            builder.addAttribute(
                NSLinkAttributeName,
                NSURL.URLWithString(node.url) ?: node.url,
                rangeOf(start, builder.length.toInt() - start)
            )
        }

        is MarkdownNode.CodeBlock -> {
            val start = builder.length.toInt()
            builder.appendText(node.code)
            builder.updateFonts(rangeOf(start, builder.length.toInt() - start)) {
                (it ?: defaultFont()).asCodeFont()
            }
            builder.appendText("\n\n")
        }

        is MarkdownNode.OrderedList -> node.items.forEachIndexed { index, item ->
            builder.appendText("    ".repeat(depth))
            builder.appendText("${index + node.startNumber}. ")
            renderNode(item, builder, depth)
            builder.appendBlankAfterMultiBlockItem(item, index < node.items.lastIndex)
        }

        is MarkdownNode.UnorderedList -> node.items.forEachIndexed { index, item ->
            builder.appendText("    ".repeat(depth))
            // Displayed as a bullet; the serializer writes it back as the asterisk.
            builder.appendText("• ")
            renderNode(item, builder, depth)
            builder.appendBlankAfterMultiBlockItem(item, index < node.items.lastIndex)
        }

        is MarkdownNode.ListItem -> builder.appendItemChildren(node.children, depth)

        is MarkdownNode.TaskListItem -> {
            builder.appendText(if (node.checked) "☑ " else "☐ ")
            builder.appendItemChildren(node.children, depth)
        }

        // The editor's model is markdown syntax as literal text (lists already work this way),
        // so blocks are serialized back to their source form and re-parse cleanly.
        is MarkdownNode.Blockquote -> {
            val start = builder.length.toInt()
            node.children.forEach { renderNode(it, builder, depth) }
            val end = builder.length.toInt()
            // Insert "> " per line rather than replacing the block text, which would
            // destroy the child attributes.
            if (end > start) {
                val text = builder.string
                val lineStarts = ArrayList<Int>()
                var p = start
                while (p < end) {
                    val found = text.indexOf('\n', p)
                    val lineEnd = if (found == -1 || found > end) end else found
                    if (lineEnd > p) lineStarts.add(p)
                    if (lineEnd >= end) break
                    p = lineEnd + 1
                }
                lineStarts.asReversed().forEach {
                    builder.insertAttributedString(NSAttributedString.create(string = "> "), atIndex = it.toULong())
                }
            }
        }

        is MarkdownNode.HorizontalRule -> builder.appendText("---\n\n")

        is MarkdownNode.Table -> {
            fun appendRow(cells: List<List<MarkdownNode.InlineNode>>) {
                cells.forEachIndexed { index, cell ->
                    if (index > 0) builder.appendText(" | ")
                    cell.forEach { renderNode(it, builder, depth) }
                }
                builder.appendText("\n")
            }
            appendRow(node.headers)
            if (node.alignments.isNotEmpty()) {
                node.alignments.forEachIndexed { index, align ->
                    if (index > 0) builder.appendText(" | ")
                    builder.appendText(
                        when (align) {
                            Align.Start -> ":---"
                            Align.Center -> ":---:"
                            Align.End -> "---:"
                            else -> "---"
                        }
                    )
                }
                builder.appendText("\n")
            } else {
                builder.appendText("---\n")
            }
            builder.appendText("\n")
        }

        is MarkdownNode.Image -> builder.appendText("![${node.alt}](${node.url})")

        is MarkdownNode.LineBreak -> builder.appendText("\n")

        is MarkdownNode.CustomBlock -> {
            val attrs = node.attributes.entries.joinToString(" ") { "${it.key}=\"${it.value}\"" }
            builder.appendText("::: ${node.type}${if (attrs.isNotEmpty()) " $attrs" else ""}\n")
            node.children.forEach { renderNode(it, builder, depth) }
            builder.appendText(":::\n\n")
        }

        is MarkdownNode.BlockLink -> {
            // Flat editor text: flatten the block content into one bracketed link line so
            // neither the content nor the url is lost. Formatting inside is not preserved.
            val temp = NSMutableAttributedString.create(string = "")
            node.children.forEach { renderNode(it, temp, depth) }
            val flat = temp.string.replace(FlattenWhitespace, " ").trim()
            builder.appendText("[$flat](${node.url})\n\n")
        }

        else -> {}
    }
}

// ---------------------------------------------------------------------------
// Attributed text -> markdown
// ---------------------------------------------------------------------------

/** The inline markers active at [index], as the canonical markdown delimiters. */
private fun stylesAt(attributed: NSAttributedString, index: Int): Set<String> {
    val styles = mutableSetOf<String>()
    val font = fontAt(attributed, index)
    if (font != null) {
        val traits = font.fontDescriptor.symbolicTraits
        if ((traits and UIFontDescriptorTraitBold) != 0u) styles.add("**")
        if ((traits and UIFontDescriptorTraitItalic) != 0u) styles.add("*")
        if (font.isCodeFont()) styles.add("`")
    }
    if (attributed.attribute(NSStrikethroughStyleAttributeName, atIndex = index.toULong(), effectiveRange = null) != null) {
        styles.add("~~")
    }
    return styles
}

/** True when every character in [start, until) is monospaced. */
private fun lineFullyMonospace(attributed: NSAttributedString, start: Int, until: Int): Boolean {
    if (start >= until) return false
    for (c in start until until) {
        val font = fontAt(attributed, c) ?: return false
        if (!font.isCodeFont()) return false
    }
    return true
}

/**
 * True when [index] holds the first non-whitespace character of its line - an indented
 * or quote-prefixed marker still counts, which is how a displayed bullet is recognized
 * as a marker (a bullet after any other text is just text).
 */
private fun isBulletMarkerAt(text: String, index: Int): Boolean {
    var p = index - 1
    while (p >= 0 && (text[p] == ' ' || text[p] == '\t' || text[p] == '>')) p--
    return p < 0 || text[p] == '\n'
}

/**
 * Serializes the editor's document back to markdown.
 *
 * Walks character by character so markers open and close against an explicit style stack
 * rather than per attribute run - per run produced `**bold **` + `***italic***` for
 * nested emphasis, which is not valid markdown. Code fences and heading markers are
 * decided per line, which is why the walk is line-aware.
 *
 * Internal so the roundtrip test can compare this against the fixtures directly.
 */
internal fun serializeMarkdown(attributed: NSAttributedString?): String {
    if (attributed == null) return ""
    val text = attributed.string
    val total = text.length
    if (total == 0) return ""

    data class LinkInfo(val start: Int, val end: Int, val url: String)

    val linkSpans = ArrayList<LinkInfo>()
    attributed.enumerateAttribute(NSLinkAttributeName, inRange = rangeOf(0, total), options = 0u) { value, runRange, _ ->
        if (value != null) {
            val runStart = runRange.start
            val runCount = runRange.count
            val url = urlOfString(value)
            if (runCount > 0 && url.isNotEmpty()) linkSpans.add(LinkInfo(runStart, runStart + runCount, url))
        }
    }
    linkSpans.sortBy { it.start }

    val result = StringBuilder()
    var currentStyles = emptyList<String>()
    var linkIdx = 0
    var i = 0
    var inCodeFence = false
    var headingLine = false

    while (i < total) {
        val link = linkSpans.getOrNull(linkIdx)
        if (link != null && i == link.start) {
            // Styles stay open across the link: closing them here dropped the styles from
            // the link text and could leave a closing delimiter after a space, which
            // CommonMark will not treat as a close.
            result.append("[")
            for (j in link.start until link.end) result.append(text[j])
            result.append("](").append(link.url).append(")")
            i = link.end
            linkIdx++
            continue
        }
        if (link != null && i in link.start until link.end) {
            i++
            continue
        }

        if (i == 0 || text[i - 1] == '\n') {
            val lineEnd = lineEndOf(text, i)
            val lineIsBlank = lineEnd == i
            val lineIsCode = !lineIsBlank && lineFullyMonospace(attributed, i, lineEnd)
            if (lineIsCode && !inCodeFence) {
                result.append("```\n")
                inCodeFence = true
            } else if (!lineIsCode && !lineIsBlank && inCodeFence) {
                result.append("```\n")
                inCodeFence = false
            } else if (lineIsBlank && inCodeFence) {
                // A blank line belongs to the block only when code follows it; before
                // other content it ends the block, so the blank lands outside the fence.
                var peek = lineEnd + 1
                var endsBlock = true
                while (peek < total) {
                    val peekEnd = lineEndOf(text, peek)
                    if (peekEnd > peek) {
                        endsBlock = !lineFullyMonospace(attributed, peek, peekEnd)
                        break
                    }
                    peek = peekEnd + 1
                }
                if (endsBlock) {
                    result.append("```\n")
                    inCodeFence = false
                }
            }

            headingLine = false
            if (!lineIsBlank) {
                val level = headingLevelFor(fontAt(attributed, i))
                if (level > 0) {
                    repeat(level) { result.append('#') }
                    result.append(' ')
                    headingLine = true
                }
            }
        }

        val char = text[i]
        val stylesHere = stylesAt(attributed, i)

        val ended = currentStyles.filter { it !in stylesHere }
        if (ended.isNotEmpty()) {
            // Close only the styles that actually ended, in reverse nesting order, and leave
            // the rest open. Closing everything and reopening split `**a *b* c**` into
            // `**a *b***** c**`, which does not parse back to the same document.
            currentStyles.reversed().forEach { if (it in ended) result.append(it) }
            currentStyles = currentStyles.filter { it !in ended }
        }
        StyleOrder.forEach { style ->
            val suppressed = (headingLine && style == "**") || (inCodeFence && style == "`")
            if (style in stylesHere && style !in currentStyles && !suppressed) {
                result.append(style)
                currentStyles = currentStyles + style
            }
        }

        // Unordered markers are displayed as bullets in the editor; the serialized form
        // stays the canonical markdown asterisk (but only outside a fence, where a bullet
        // is content, not a marker).
        result.append(if (char == '•' && !inCodeFence && isBulletMarkerAt(text, i)) '*' else char)
        i++
    }

    if (inCodeFence) result.append("```\n")
    currentStyles.reversed().forEach { result.append(it) }

    // Block separation newlines are a rendering artifact; the web serializer emits none
    // either, so both platforms produce the same trailing form.
    return result.toString().trimEnd()
}

// ---------------------------------------------------------------------------
// The element
// ---------------------------------------------------------------------------

@OptIn(com.lightningkite.kiteui.UnsafeModifier::class)
public actual class MarkdownRichTextEditor actual constructor(context: ElementContext) :
    NativeContainerElementWithAction(context) {

    /**
     * KiteUI's own vertical container rather than a `UIStackView`: it manages arranged
     * subviews itself (a plain `addSubview` on a stack view is not arranged, so the stack
     * would lay nothing out), it measures its children the way every other container here
     * does, and it keeps the toolbar at its natural height under the editor.
     */
    override val native: LinearLayout = LinearLayout().apply { horizontal = false }

    override fun nativeAddChild(index: Int, element: Element) {
        if (index == native.arrangedSubviews.size) native.addArrangedSubview(element.native)
        else native.insertArrangedSubview(element.native, index.toLong())
    }

    /**
     * An editor has no UIControl of its own; this one carries the element's
     * enabled/highlighted/focused state for theming, the same way Android reads them
     * off its container. It stays out of the hierarchy so it cannot affect layout.
     */
    private val stateControl: FrameLayoutButton = FrameLayoutButton().apply {
        hidden = true
        isAccessibilityElement = false
    }

    override val control: UIControl get() = stateControl

    /**
     * UIKit delivers a recognizer's action to an ObjC object, and this element is not one -
     * it derives from [Element], not NSObject - so with the element as the target the
     * recognizers threw `unrecognized selector` the moment they fired. Every other
     * `@ObjCAction` in iosMain already sits inside an NSObject subclass for this reason;
     * this is the holder that follows LocalDateTimeField's `ClearDoneTrigger`.
     *
     * Weak, so the recognizers the text view owns for the editor's lifetime cannot pin the
     * element tree through it.
     */
    internal class GestureActions(private val owner: WeakReference<MarkdownRichTextEditor>) : NSObject() {
        @ObjCAction
        fun swipeRight(sender: UISwipeGestureRecognizer) {
            owner.get()?.modifyIndent(true)
        }

        @ObjCAction
        fun swipeLeft(sender: UISwipeGestureRecognizer) {
            owner.get()?.modifyIndent(false)
        }
    }

    internal val gestureActions: GestureActions = GestureActions(WeakReference(this))

    // Shown while the text view is empty; UITextView has no native hint property.
    private val placeholderLabel = UILabel().apply {
        numberOfLines = 1
        hidden = true
    }

    // Tint behind code spans so code reads as code even before the monospace font registers;
    // overwritten from the theme in nativeApplyTheme.
    private var codeBackground: UIColor = UIColor.blackColor.colorWithAlphaComponent(0.15)

    private var recursive = false
    private var pendingEnterPos: Int = -1

    internal val currentSelectedRichTextTags = Signal<Set<RichTextTags>>(emptySet())

    public actual var suggestionHandler: SuggestionHandler? = null

    internal val nativeTextView = UITextView().apply {
        addSubview(placeholderLabel)
        font = UIFont.systemFontOfSize(UIFont.systemFontSize)
        allowsEditingTextAttributes = true
        backgroundColor = UIColor.clearColor

        // The field is a UIScrollView too, and UIScrollView's default holds a touch back by
        // ~150ms before the view ever sees it - so the caret lands late or, if anything
        // decides you were dragging, not at all. Same reasoning as the toolbar strip.
        delaysContentTouches = false

        // Android asks for three lines with `minLines`; without this an empty document
        // measures to a single line and the whole editor collapses.
        extensionSizeConstraints = SizeConstraints(minHeight = (UIFont.systemFontSize * 4.0).dp)

        // Swipe gestures for indent/outdent. The target is the NSObject holder, not this:
        // see GestureActions.
        //
        // cancelsTouchesInView = false mirrors Android, where the touch listener always
        // forwards the event to the EditText unless a fling consumed it. UIKit's default
        // would let a swipe recognizer claim a tap that merely wobbled sideways - Android's
        // fling threshold is ~100px, so the same tap lands the caret there but not here.
        val swipeRight = UISwipeGestureRecognizer(gestureActions, SwipeRightSelector)
        swipeRight.direction = UISwipeGestureRecognizerDirectionRight
        swipeRight.cancelsTouchesInView = false
        addGestureRecognizer(swipeRight)

        val swipeLeft = UISwipeGestureRecognizer(gestureActions, SwipeLeftSelector)
        swipeLeft.direction = UISwipeGestureRecognizerDirectionLeft
        swipeLeft.cancelsTouchesInView = false
        addGestureRecognizer(swipeLeft)
        // No tap recognizer of ours: link taps go through
        // textView(_:shouldInteractWith:inRange:interaction:) in the delegate instead, so
        // nothing of ours competes with UIKit's own single-tap recognizer for the caret.
    }

    private val documentText: String get() = nativeTextView.attributedText.string

    /** The document length, in characters. */
    private val documentLength: Int get() = nativeTextView.attributedText.length.toInt()

    /**
     * Replaces the document. UITextView drops the selection when `attributedText` is
     * assigned, and programmatic changes never reach `textViewDidChange`, so both the
     * selection and the caller's follow-up notification are handled here.
     */
    private fun replaceDocument(newText: NSAttributedString, selection: CValue<NSRange>? = null) {
        val wanted = selection ?: nativeTextView.selectedRange
        recursive = true
        try {
            nativeTextView.attributedText = newText
        } finally {
            recursive = false
        }
        val total = documentLength
        val start = wanted.start.coerceIn(0, total)
        val end = (start + wanted.count).coerceIn(start, total)
        nativeTextView.selectedRange = rangeOf(start, end - start)
    }

    private fun modifyIndent(increase: Boolean) {
        val text = documentText
        val selected = nativeTextView.selectedRange
        val start = selected.start
        val end = start + selected.count
        val lineStart = lineStartOf(text, start)
        val updated = NSMutableAttributedString.create(attributedString = nativeTextView.attributedText)

        if (increase) {
            updated.replaceCharactersInRange(rangeOf(lineStart, 0), withString = "    ")
            // Indenting an ordered item makes it part of a deeper list, so its number has to
            // follow that list rather than inherit the parent's.
            val delta = renumberOrderedListLine(updated, lineStart)
            replaceDocument(updated, rangeOf(start + 4 + delta, end - start))
        } else {
            val lineEnd = lineEndOf(text, lineStart)
            if (lineEnd - lineStart < 4 || text.substring(lineStart, lineStart + 4) != "    ") {
                updateSelectedTags()
                return
            }
            updated.deleteCharactersInRange(rangeOf(lineStart, 4))
            val delta = renumberOrderedListLine(updated, lineStart)
            fun shift(boundary: Int) = when {
                boundary >= lineStart + 4 -> boundary - 4
                boundary > lineStart -> lineStart
                else -> boundary
            }
            val newStart = (shift(start) + delta).coerceAtLeast(0)
            val newEnd = (shift(end) + delta).coerceAtLeast(newStart)
            replaceDocument(updated, rangeOf(newStart, newEnd - newStart))
        }
        (content as? ContentValue)?.update()
        updateSelectedTags()
        refreshPlaceholder()
    }

    /**
     * Rewrites the ordered-list number on the line at [lineStart] to continue the list
     * directly above it at the same indent, or to start at 1 when there is none - so
     * indenting an item begins a sublist instead of inheriting the parent's numbering.
     * Returns how many characters the line gained or lost.
     */
    private fun renumberOrderedListLine(target: NSMutableAttributedString, lineStart: Int): Int {
        val text = target.string
        if (lineStart >= text.length) return 0
        val lineEnd = lineEndOf(text, lineStart)
        val match = OrderedItemLine.find(text.substring(lineStart, lineEnd)) ?: return 0
        val indent = match.groupValues[1]

        var number = 1
        if (lineStart > 0) {
            val previousStart = if (lineStart >= 2) {
                val newline = text.lastIndexOf('\n', lineStart - 2)
                if (newline == -1) 0 else newline + 1
            } else 0
            val previous = OrderedItemLine.find(
                text.substring(previousStart, (lineStart - 1).coerceAtLeast(previousStart))
            )
            val previousNumber = previous?.groupValues?.get(2)?.toIntOrNull()
            if (previous != null && previous.groupValues[1] == indent && previousNumber != null) {
                number = previousNumber + 1
            }
        }

        val oldNumber = match.groupValues[2]
        val newNumber = number.toString()
        if (oldNumber == newNumber) return 0
        target.replaceCharactersInRange(
            rangeOf(lineStart + indent.length, oldNumber.length),
            withString = newNumber
        )
        return newNumber.length - oldNumber.length
    }

    private fun lineStartOfSelection(): Int = lineStartOf(documentText, nativeTextView.selectedRange.start)

    private val delegate = object : NSObject(), UITextViewDelegateProtocol {
        override fun textViewDidChange(textView: UITextView) {
            if (recursive) return
            val pending = pendingEnterPos
            if (pending >= 0) {
                pendingEnterPos = -1
                applyEnterReset(pending)
            }
            substituteTypedBullet()
            updateSelectedTags()
            refreshPlaceholder()
            (content as? ContentValue)?.update()
            revealToolbarIfBelowFold()
        }

        override fun textViewDidBeginEditing(textView: UITextView) {
            pinToolbar()
            // Fallback only: a no-op once the toolbar is pinned.
            revealToolbarIfBelowFold()
        }

        override fun textViewDidEndEditing(textView: UITextView) {
            unpinToolbar()
        }

        /**
         * A tap on a link. Handled through the delegate rather than a UITapGestureRecognizer
         * of our own: UIKit places the caret from its own single-tap recognizer on the text
         * view, and a second tap recognizer competing with it is the kind of thing that makes
         * a tap land sometimes and not others. This fires only for real link taps, which is
         * exactly what the old recognizer was scanning for after the fact.
         *
         * Returning false means "do not open the URL" - we open the link editor instead.
         */
        override fun textView(
            textView: UITextView,
            shouldInteractWithURL: NSURL,
            inRange: CValue<NSRange>,
            interaction: UITextItemInteraction
        ): Boolean {
            val start = inRange.start
            val length = inRange.count
            if (length <= 0) return true
            val url = urlOfString(shouldInteractWithURL)
            if (url.isEmpty()) return true
            editLink(url, rangeOf(start, length))
            return false
        }

        override fun textViewDidChangeSelection(textView: UITextView) {
            if (recursive) return
            updateSelectedTags()
            // Deliberately no toolbar reveal here. Revealing on every caret move scrolled the
            // page on each tap, which reads as "the tap did nothing" and as the toolbar and
            // the page fighting each other - the reported "double scrolling". Revealing on
            // typing (below) is enough to keep it put while editing.
        }

        override fun textView(
            textView: UITextView,
            shouldChangeTextInRange: CValue<NSRange>,
            replacementText: String
        ): Boolean {
            if (recursive) return true
            if (replacementText != "\n") return true

            val text = documentText
            val position = shouldChangeTextInRange.start
            val lineStart = lineStartOf(text, position)
            val lineText = text.substring(lineStart, position.coerceIn(lineStart, text.length))
            val trimmed = lineText.trimStart()
            val indent = lineText.take(lineText.length - trimmed.length)
            val updated = NSMutableAttributedString.create(attributedString = textView.attributedText)

            if (trimmed == "* " || trimmed == "• ") {
                // An empty item ends the list: drop the marker instead of inserting a newline.
                updated.deleteCharactersInRange(rangeOf(lineStart, position - lineStart))
                replaceDocument(updated, rangeOf(lineStart, 0))
                (content as? ContentValue)?.update()
                refreshPlaceholder()
                return false
            }
            if (trimmed.startsWith("* ") || trimmed.startsWith("• ")) {
                val marker = if (trimmed.startsWith("• ")) "• " else "* "
                val insert = "\n$indent$marker"
                updated.replaceCharactersInRange(rangeOf(position, 0), withString = insert)
                replaceDocument(updated, rangeOf(position + insert.length, 0))
                (content as? ContentValue)?.update()
                refreshPlaceholder()
                return false
            }
            if (trimmed.matches(OrderedListContinue)) {
                val match = OrderedListPrefix.find(trimmed)
                if (match != null) {
                    val number = (match.groupValues[1].toIntOrNull() ?: 1) + 1
                    if (trimmed.length <= match.value.length) {
                        updated.deleteCharactersInRange(rangeOf(lineStart, position - lineStart))
                        replaceDocument(updated, rangeOf(lineStart, 0))
                    } else {
                        val insert = "\n$indent$number. "
                        updated.replaceCharactersInRange(rangeOf(position, 0), withString = insert)
                        replaceDocument(updated, rangeOf(position + insert.length, 0))
                    }
                    (content as? ContentValue)?.update()
                    refreshPlaceholder()
                    return false
                }
            }

            // Plain Enter: let UIKit insert it, then reset the formatting afterwards -
            // a new line starts plain, except inside a code block, which continues.
            pendingEnterPos = position
            return true
        }
    }

    init {
        // The stall was reported right after the editor was tracked, so construction gets
        // its own line in the performance dump instead of hiding inside the aggregates.
        PerformanceInfo["MarkdownRichTextEditor.init"] { buildEditor() }
    }

    private fun buildEditor() {
        nativeTextView.delegate = delegate
        // The text view first so the toolbar lands below it, where Android and the web put it.
        addChild(object : NativeElement(context) {
            override val native: UITextView = this@MarkdownRichTextEditor.nativeTextView
        })

        val selectedTags = currentSelectedRichTextTags
        themed(ThemeDerivation { it.withBack }).scrollingHorizontally.row {
            // Local rather than a member extension: inside these lambdas the DSL marker blocks
            // the outer MarkdownRichTextEditor instance, so a member would need an explicit
            // receiver at every call. The action takes the editor as its receiver instead.
            fun formatToolbarButton(
                icon: Icon,
                description: String,
                tag: RichTextTags? = null,
                action: MarkdownRichTextEditor.() -> Unit,
            ): Element = button {
                if (tag != null) {
                    applyDynamicTheme {
                        if (selectedTags().contains(tag)) SelectedSemantic else null
                    }
                }
                icon(icon, description)
                onClick { action(this@MarkdownRichTextEditor) }
            }
            formatToolbarButton(Icon.header1, "Header 1", RichTextTags.HEADER1) {
                toggleAttribute(
                    NSFontAttributeName,
                    UIFont.boldSystemFontOfSize(UIFont.systemFontSize * HEADING1_FACTOR.toDouble()),
                    RichTextTags.HEADER1
                )
            }
            formatToolbarButton(Icon.header2, "Header 2", RichTextTags.HEADER2) {
                toggleAttribute(
                    NSFontAttributeName,
                    UIFont.boldSystemFontOfSize(UIFont.systemFontSize * HEADING2_FACTOR.toDouble()),
                    RichTextTags.HEADER2
                )
            }
            formatToolbarButton(Icon.header3, "Header 3", RichTextTags.HEADER3) {
                toggleAttribute(
                    NSFontAttributeName,
                    UIFont.boldSystemFontOfSize(UIFont.systemFontSize * HEADING3_FACTOR.toDouble()),
                    RichTextTags.HEADER3
                )
            }
            formatToolbarButton(Icon.bold, "Bold", RichTextTags.BOLD) {
                toggleFontTrait(UIFontDescriptorTraitBold, RichTextTags.BOLD)
            }
            formatToolbarButton(Icon.italic, "Italic", RichTextTags.ITALIC) {
                toggleFontTrait(UIFontDescriptorTraitItalic, RichTextTags.ITALIC)
            }
            formatToolbarButton(Icon.strikeThrough, "Strikethrough", RichTextTags.STRIKETHROUGH) {
                toggleAttribute(NSStrikethroughStyleAttributeName, NSUnderlineStyleSingle, RichTextTags.STRIKETHROUGH)
            }
            formatToolbarButton(Icon.quote, "Quote", RichTextTags.QUOTE) { insertLinePrefix("> ") }
            formatToolbarButton(Icon.unorderedList, "Unordered List", RichTextTags.UNORDERED_LIST) {
                insertList(ordered = false)
            }
            formatToolbarButton(Icon.orderedList, "Ordered List", RichTextTags.ORDERED_LIST) {
                insertList(ordered = true)
            }
            formatToolbarButton(Icon.chevronRight, "Indent") { modifyIndent(true) }
            formatToolbarButton(Icon.chevronLeft, "Outdent") { modifyIndent(false) }
            formatToolbarButton(Icon.code, "Code", RichTextTags.CODE) {
                toggleAttribute(
                    NSFontAttributeName,
                    UIFont.monospacedSystemFontOfSize(UIFont.systemFontSize, UIFontWeightRegular),
                    RichTextTags.CODE
                )
            }
            formatToolbarButton(Icon.link, "Insert Link", RichTextTags.LINK) { insertLink() }
            formatToolbarButton(Icon.codeBlock, "Code Block", RichTextTags.CODE_BLOCK) { toggleCodeBlock() }
        }

        // The toolbar keeps its measured height and the text view takes what is left, which
        // is what LinearLayout does with an unweighted pair; nothing to pin here.

        // The toolbar is a horizontally scrolling strip of buttons, and UIScrollView holds a
        // touch meant for its content for ~150ms before passing it on - on a main thread that
        // is already busy that reads as "the button did nothing". Deliver at once. Scoped to
        // this toolbar rather than every scroll view in the app.
        //
        // Note what this does *not* do: it decides when the button sees the touch, not which
        // of the button and the strip's pan wins it. That contest is settled by the
        // recognizers below, which is why a swipe that starts on a button scrolls while one
        // that starts on the padding scrolls too.
        val strip = children.getOrNull(1)?.underlyingNativeElement?.native?.findScrollView()
        strip?.delaysContentTouches = false

        // Each button in the strip also carries a long-press recognizer for an action none
        // of them bind. It cannot fire, but for the half second after touch-down it is a
        // live recognizer competing with the strip's pan, and winning that fight is what a
        // swipe that begins on a button looks like: the button lights up, the pan never
        // starts, and the drag does nothing until the finger lifts. These buttons are built
        // right here and only ever use onClick, so theirs go.
        strip?.dropInertLongPressRecognizers()
    }

    /**
     * Pulls the toolbar back above the fold while the editor has focus.
     *
     * Android lifts its toolbar over the keyboard; iOS raises the whole view instead and
     * then centres the *text view*, so as the document grows the toolbar slides below the
     * visible area and only comes back by luck - which is what "sometimes sticky" looks
     * like. Only a toolbar that has fallen below the bottom edge is moved, so a user who
     * has scrolled past it is never yanked back down.
     */
    private fun revealToolbarIfBelowFold() {
        if (pinnedToolbar != null) return
        if (!nativeTextView.isFirstResponder) return
        val toolbar = children.getOrNull(1)?.underlyingNativeElement?.native ?: return

        // The outermost scroll view: an inner one scrolling does not unclip the toolbar from
        // an outer one that is showing a different part of the page.
        var ancestor: UIView? = toolbar.superview
        var scroller: UIScrollView? = null
        while (ancestor != null) {
            if (ancestor is UIScrollView) scroller = ancestor
            ancestor = ancestor.superview
        }
        val target = scroller ?: return

        val rect = toolbar.convertRect(toolbar.bounds, toView = target)
        val (rectTop, rectHeight) = rect.useContents { origin.y to size.height }
        val (visibleTop, visibleHeight) = target.bounds.useContents { origin.y to size.height }
        if (rectTop + rectHeight > visibleTop + visibleHeight) {
            target.scrollRectToVisible(rect, true)
        }
    }

    // --- Pinning the toolbar above the keyboard while editing ---

    private var pinnedToolbar: UIView? = null
    private var pinnedSpacer: UIView? = null
    private var pinnedLayout: LinearLayout? = null
    private var pinnedAlign: Align? = null
    private var pinnedSizeConstraints: SizeConstraints? = null

    /**
     * The view iOS raises above the keyboard: the root element's view, which sits directly
     * under the view controller's own view. The keyboard observer moves *its* bottom, so
     * putting the toolbar at the bottom of it puts the toolbar above the keyboard without
     * doing any keyboard arithmetic of our own.
     *
     * The controller's own view looks like an equally good candidate - it is higher up and
     * it is in the same chain - but the keyboard never moves it. A toolbar pinned there
     * keeps a fixed distance from the keys instead of tracking them, which is what
     * "sticky but not flush" looks like.
     */
    internal fun raisedContainer(startingAt: UIView): UIView? {
        raisedRootContainer(startingAt)?.let { return it }
        // Not under a kiteUi root (a tree built some other way): fall back to the outermost
        // view in the chain, which is at least a stable thing to pin against.
        var candidate: UIView? = startingAt
        while (candidate?.superview?.superview != null) candidate = candidate.superview
        return if (candidate?.superview != null) candidate else null
    }

    /**
     * Lifts the toolbar out of the document and pins it to the bottom of the raised view,
     * so page scrolling can no longer push it away while editing.
     *
     * Two things make this work without a keyboard observer: the raised view is a KiteUI
     * frame layout, whose own layout pass re-runs whenever the keyboard resizes it, and it
     * places an `Align.End` child at its bottom. A spacer of the same height stays behind
     * in the document so the editor does not shrink the instant it loses its toolbar - which
     * would jump everything below it, trading one form of double scrolling for another.
     */
    internal fun pinToolbar() {
        if (pinnedToolbar != null) return
        val toolbar = children.getOrNull(1)?.underlyingNativeElement?.native ?: return
        val layout = toolbar.superview as? LinearLayout ?: return
        val index = layout.arrangedSubviews.indexOf(toolbar)
        if (index < 0) return
        val container = raisedContainer(startingAt = toolbar) ?: return
        val height = toolbar.frame.useContents { size.height }

        val spacer = UIView(CGRectZero.readValue())
        spacer.userInteractionEnabled = false
        spacer.extensionSizeConstraints = SizeConstraints(height = height.dp)
        layout.insertArrangedSubview(spacer, index.toLong())
        toolbar.removeFromSuperview()

        pinnedAlign = toolbar.extensionVerticalAlign
        pinnedSizeConstraints = toolbar.extensionSizeConstraints
        toolbar.extensionVerticalAlign = Align.End
        toolbar.extensionSizeConstraints = SizeConstraints(height = height.dp)
        container.addSubview(toolbar)

        // Where the toolbar has to end up: flush with the keyboard's top edge.
        //
        // The container's own bottom deliberately sits *below* that edge - the observer raises
        // it by `keyboardHeight - window.safeAreaInsets.bottom`, leaving the home-indicator
        // region inside it. Cancelling the container's whole bottom padding (what this did)
        // therefore pushed the toolbar into the keys by exactly that much: half a toolbar on
        // a notched device, nothing at all on one without a home indicator, which is why it
        // read as a gap before and as coverage now.
        //
        // So cancel the padding the layout applies, minus the inset the observer left behind.
        // Force the pass first so the toolbar is measured where the layout put it rather than
        // where the document did. The shift equals padding-minus-inset, a constant rather than
        // a position, so it stays right as the keyboard resizes the container - and setFrame
        // and setBounds leave the transform alone, so it survives those passes.
        container.setNeedsLayout()
        container.layoutIfNeeded()
        val keyboardInset = container.window?.safeAreaInsets?.useContents { bottom } ?: 0.0
        val applied = (container.extensionPadding ?: Edges.ZERO)
            .plus(container.extensionSafeInsetPadding ?: Edges.ZERO).bottom.value
        toolbar.transform = CGAffineTransformMakeTranslation(0.0, pinnedToolbarShift(applied, keyboardInset))

        if (debugMode) {
            val scroller = toolbar.findScrollView()
            val contentWidth = scroller?.let { it.contentSize.useContents { width } }
            val delaysTouches = scroller?.delaysContentTouches
            val longPresses = scroller?.longPressRecognizers()?.size
            val (frameX, frameY) = toolbar.frame.useContents { origin.x to origin.y }
            val (frameWidth, frameHeight) = toolbar.frame.useContents { size.width to size.height }
            val landed = toolbar.frame.useContents { origin.y + size.height }
            val containerHeight = container.frame.useContents { size.height }
            val containerName = container.toString().substringAfter('<').substringBefore(';')
            println(
                "MARKDOWN-EDITOR-PIN container=$containerName $containerHeight " +
                        "toolbar=$frameX,$frameY ${frameWidth}x$frameHeight " +
                        "landed=$landed target=${containerHeight - keyboardInset} " +
                        "keyboardInset=$keyboardInset applied=$applied " +
                        "shift=${pinnedToolbarShift(applied, keyboardInset)} " +
                        "contentWidth=$contentWidth " +
                        "delaysTouches=$delaysTouches longPresses=$longPresses"
            )
        }

        pinnedToolbar = toolbar
        pinnedSpacer = spacer
        pinnedLayout = layout
    }

    /** Puts the toolbar back in the document and drops the spacer that held its place. */
    internal fun unpinToolbar() {
        val toolbar = pinnedToolbar ?: return
        val spacer = pinnedSpacer
        val layout = pinnedLayout
        val previousAlign = pinnedAlign
        val previousConstraints = pinnedSizeConstraints
        pinnedToolbar = null
        pinnedSpacer = null
        pinnedLayout = null
        pinnedAlign = null
        pinnedSizeConstraints = null

        toolbar.removeFromSuperview()
        toolbar.extensionVerticalAlign = previousAlign
        toolbar.extensionSizeConstraints = previousConstraints
        toolbar.transform = CGAffineTransformMake(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        if (layout == null) return

        val slot = spacer?.let { layout.arrangedSubviews.indexOf(it) } ?: -1
        spacer?.removeFromSuperview()
        if (slot in 0..layout.arrangedSubviews.size) {
            layout.insertArrangedSubview(toolbar, slot.toLong())
        } else {
            layout.addArrangedSubview(toolbar)
        }
    }

    override fun onShutdown() {
        // The pinned toolbar lives outside the element tree, so nothing else would put it
        // back - leaving it behind would park a view on the view controller for good.
        unpinToolbar()
        super.onShutdown()
    }

    public actual var hint: String = ""
        set(value) {
            field = value
            refreshPlaceholder()
        }

    public actual val content: MutableReactiveValue<String> = ContentValue()

    /** Repositions the placeholder over the empty text view. Programmatic text changes do not
     *  reach [UITextViewDelegate.textViewDidChange], so every direct mutation calls this too. */
    private fun refreshPlaceholder() {
        val show = hint.isNotEmpty() && documentLength == 0
        placeholderLabel.hidden = !show
        if (!show) return
        placeholderLabel.text = hint
        placeholderLabel.sizeToFit()
        // Read the scalars inside useContents: returning the struct itself hands back a
        // view over a temporary that is gone by the next statement, which reads as garbage.
        val (insetLeft, insetTop) = nativeTextView.textContainerInset.useContents { left to top }
        val (labelWidth, labelHeight) = placeholderLabel.frame.useContents { size.width to size.height }
        placeholderLabel.setFrame(
            CGRectMake(
                insetLeft + nativeTextView.textContainer.lineFragmentPadding,
                insetTop,
                labelWidth,
                labelHeight
            )
        )
    }

    internal inner class ContentValue : MutableReactiveValue<String>, BaseListenable() {
        internal fun update() = invokeAllListeners()
        override var value: String
            get() = serializeMarkdown(nativeTextView.attributedText)
            set(value) {
                if (serializeMarkdown(nativeTextView.attributedText) != value) {
                    replaceDocument(attributedFromMarkdown(value))
                    applyCodeBackground()
                    updateSelectedTags()
                    refreshPlaceholder()
                }
            }
    }

    override fun nativeApplyTheme(theme: ThemeAndBack) {
        nativeTextView.textColor = theme.theme.foreground.closestColor().toUiColor()
        placeholderLabel.textColor = theme.theme.foreground.applyAlpha(0.5f).closestColor().toUiColor()
        val tint = theme.theme.foreground.applyAlpha(0.15f).closestColor().toUiColor()
        // Only rebuild when the tint actually moved. Assigning attributedText resets
        // typingAttributes, so re-tinting on every theme application was silently throwing
        // away whatever formatting the user had armed with only a cursor - the buttons did
        // the work and then unlit themselves.
        if (tint != codeBackground) {
            codeBackground = tint
            applyCodeBackground()
        }
    }

    // --- Formatting toggles ---

    private fun toggleFontTrait(trait: UInt, tag: RichTextTags) {
        val selected = nativeTextView.selectedRange
        if (selected.count == 0) {
            // Collapsed cursor: format what will be typed next, via typingAttributes.
            val typing = nativeTextView.typingAttributes
            val font = typing[NSFontAttributeName] as? UIFont ?: defaultFont()
            val traits = font.fontDescriptor.symbolicTraits
            val newTraits = if ((traits and trait) == trait) traits and trait.inv() else traits or trait
            val descriptor = font.fontDescriptor.fontDescriptorWithSymbolicTraits(newTraits)
            val newFont = descriptor?.let { UIFont.fontWithDescriptor(it, font.pointSize) } ?: font
            nativeTextView.typingAttributes = typing + (NSFontAttributeName to newFont)
            updateSelectedTags()
            return
        }

        val start = selected.start
        val count = selected.count
        val updated = NSMutableAttributedString.create(attributedString = nativeTextView.attributedText)
        var hasTrait = false
        for (i in start until start + count) {
            val font = fontAt(updated, i) ?: continue
            if ((font.fontDescriptor.symbolicTraits and trait) == trait) {
                hasTrait = true
                break
            }
        }
        updated.updateFonts(rangeOf(start, count)) { (it ?: defaultFont()).withTrait(trait, !hasTrait) }
        replaceDocument(updated)
        updateSelectedTags()
        (content as? ContentValue)?.update()
    }

    private fun toggleAttribute(attrName: String?, value: Any, tag: RichTextTags) {
        val selected = nativeTextView.selectedRange
        if (selected.count == 0) {
            // Collapsed cursor: format what will be typed next, via typingAttributes.
            // Applying to a zero-length range used to be a silent no-op, so none of the
            // formatting buttons worked without a selection.
            val typing = nativeTextView.typingAttributes
            nativeTextView.typingAttributes =
                if (typing.containsKey(attrName)) typing - attrName else typing + (attrName to value)
            updateSelectedTags()
            return
        }

        val start = selected.start
        val count = selected.count
        val updated = NSMutableAttributedString.create(attributedString = nativeTextView.attributedText)
        var hasAttribute = false
        for (i in start until start + count) {
            if (updated.attribute(attrName, atIndex = i.toULong(), effectiveRange = null) != null) {
                hasAttribute = true
                break
            }
        }
        if (hasAttribute) updated.removeAttribute(attrName, rangeOf(start, count))
        else updated.addAttribute(attrName, value, rangeOf(start, count))

        replaceDocument(updated)
        updateSelectedTags()
        (content as? ContentValue)?.update()
    }

    private fun insertLink() {
        val selected = nativeTextView.selectedRange
        val start = selected.start
        val attributed = nativeTextView.attributedText

        // Android checks the spans touching the cursor, not only the selection, so a link
        // button press with the caret inside a link opens the editor for that link.
        val probe = when {
            selected.count > 0 -> start
            start < documentLength -> start
            else -> start - 1
        }
        if (probe >= 0 && probe < documentLength) {
            val existing = attributed.attribute(NSLinkAttributeName, atIndex = probe.toULong(), effectiveRange = null)
            if (existing != null) {
                val url = urlOfString(existing)
                if (url.isNotEmpty()) {
                    var from = probe
                    while (from > 0 && attributed.attribute(
                            NSLinkAttributeName, atIndex = (from - 1).toULong(), effectiveRange = null
                        ) != null
                    ) from--
                    var until = probe + 1
                    while (until < documentLength && attributed.attribute(
                            NSLinkAttributeName, atIndex = until.toULong(), effectiveRange = null
                        ) != null
                    ) until++
                    editLink(url, rangeOf(from, until - from))
                    return
                }
            }
        }

        val selectedText = if (selected.count > 0) {
            documentText.substring(start, (start + selected.count).coerceAtMost(documentLength))
        } else ""
        val editor = this
        context.coordinatorFrame?.bottomSheet(
            partialRatio = 0.5f,
            blockBehind = true,
            startState = BottomSheetState.PARTIALLY_EXPANDED
        ) { control ->
            themed(DialogSemantic).col {
                applySafeInsets()
                centered.coordinatorDragHandle()
                text("Insert Link")
                space()
                val urlInput = fieldTheme.textInput { hint = "URL" }
                val textInputWidget = fieldTheme.textInput {
                    hint = "Link text"
                    if (selectedText.isNotEmpty()) content.value = selectedText
                }
                space()
                row {
                    expanding.button {
                        text("Cancel")
                        onClick { control.close() }
                    }
                    important.button {
                        text("Insert")
                        onClick {
                            val url = urlInput.content.value.trim()
                            val text = textInputWidget.content.value.trim()
                            if (url.isNotEmpty()) {
                                control.close()
                                editor.applyLink(url, text)
                            }
                        }
                    }
                }
            }
        }
    }

    /** Inserts or replaces a link at the current selection. */
    private fun applyLink(url: String, text: String) {
        val updated = NSMutableAttributedString.create(attributedString = nativeTextView.attributedText)
        val selected = nativeTextView.selectedRange
        val start = selected.start
        val count = selected.count
        val linkValue: Any = NSURL.URLWithString(url) ?: url

        if (count == 0) {
            val insertText = text.ifEmpty { url }
            updated.replaceCharactersInRange(rangeOf(start, 0), withString = insertText)
            updated.addAttribute(NSLinkAttributeName, linkValue, rangeOf(start, insertText.length))
        } else {
            val existing = updated.string.substring(start, (start + count).coerceAtMost(updated.length.toInt()))
            if (text.isNotEmpty() && text != existing) {
                updated.replaceCharactersInRange(rangeOf(start, count), withString = text)
                updated.addAttribute(NSLinkAttributeName, linkValue, rangeOf(start, text.length))
            } else {
                updated.addAttribute(NSLinkAttributeName, linkValue, rangeOf(start, count))
            }
        }
        replaceDocument(updated)
        updateSelectedTags()
        (content as? ContentValue)?.update()
    }

    private fun editLink(url: String, linkRange: CValue<NSRange>) {
        val start = linkRange.start
        val count = linkRange.count
        val attributed = nativeTextView.attributedText
        val linkText = if (count > 0 && start + count <= attributed.length.toInt()) {
            attributed.string.substring(start, start + count)
        } else ""
        val editor = this

        context.coordinatorFrame?.bottomSheet(
            partialRatio = 0.5f,
            blockBehind = true,
            startState = BottomSheetState.PARTIALLY_EXPANDED
        ) { control ->
            themed(DialogSemantic).col {
                applySafeInsets()
                centered.coordinatorDragHandle()
                text("Edit Link")
                space()
                val urlInput = fieldTheme.textInput {
                    hint = "URL"
                    content.value = url
                }
                val textInputWidget = fieldTheme.textInput {
                    hint = "Link text"
                    content.value = linkText
                }
                space()
                row {
                    expanding.button {
                        text("Cancel")
                        onClick { control.close() }
                    }
                    important.button {
                        text("Remove")
                        onClick {
                            control.close()
                            val updated =
                                NSMutableAttributedString.create(attributedString = editor.nativeTextView.attributedText)
                            updated.removeAttribute(NSLinkAttributeName, linkRange)
                            editor.replaceDocument(updated)
                            editor.updateSelectedTags()
                            (editor.content as? ContentValue)?.update()
                        }
                    }
                    expanding.space()
                    important.button {
                        text("Update")
                        onClick {
                            val newUrl = urlInput.content.value.trim()
                            val newText = textInputWidget.content.value.trim()
                            if (newUrl.isNotEmpty()) {
                                control.close()
                                val updated = NSMutableAttributedString.create(
                                    attributedString = editor.nativeTextView.attributedText
                                )
                                updated.removeAttribute(NSLinkAttributeName, linkRange)
                                val linkValue: Any = NSURL.URLWithString(newUrl) ?: newUrl
                                if (newText.isNotEmpty()) {
                                    updated.replaceCharactersInRange(linkRange, withString = newText)
                                    updated.addAttribute(
                                        NSLinkAttributeName,
                                        linkValue,
                                        rangeOf(start, newText.length)
                                    )
                                } else {
                                    updated.addAttribute(NSLinkAttributeName, linkValue, linkRange)
                                }
                                editor.replaceDocument(updated)
                                editor.updateSelectedTags()
                                (editor.content as? ContentValue)?.update()
                            }
                        }
                    }
                }
            }
        }
    }

    private fun insertList(ordered: Boolean) =
        insertLinePrefix(if (ordered) "1. " else "• ")

    /** Inserts [prefix] at the start of the cursor's line, keeping the selection on the same text. */
    private fun insertLinePrefix(prefix: String) {
        val selected = nativeTextView.selectedRange
        val start = selected.start
        val lineStart = lineStartOfSelection()

        val updated = NSMutableAttributedString.create(attributedString = nativeTextView.attributedText)
        updated.replaceCharactersInRange(rangeOf(lineStart, 0), withString = prefix)
        replaceDocument(updated, rangeOf(start + prefix.length, selected.count))

        updateSelectedTags()
        (content as? ContentValue)?.update()
        refreshPlaceholder()
    }

    /**
     * Applies or removes the monospaced font across the cursor's line(s); the serializer turns
     * fully-monospace lines into a fenced code block, which is what this button means.
     */
    private fun toggleCodeBlock() {
        val text = documentText
        val selected = nativeTextView.selectedRange
        val start = selected.start
        val lineStart = lineStartOf(text, start)
        val anchor = if (selected.count > 0) {
            (start + selected.count - 1).coerceIn(0, text.length - 1)
        } else {
            start.coerceIn(0, text.length - 1)
        }
        val lineEnd = lineEndOf(text, anchor.coerceAtLeast(0))

        if (lineEnd <= lineStart) {
            // Empty line: arm the insertion point so the next keystroke becomes code instead
            // of the button silently doing nothing.
            val typing = nativeTextView.typingAttributes.toMutableMap()
            val current = typing[NSFontAttributeName] as? UIFont
            if (current?.isCodeFont() == true) {
                typing[NSFontAttributeName] = current.asPlainFont()
                typing.remove(NSBackgroundColorAttributeName)
            } else {
                typing[NSFontAttributeName] = (current ?: defaultFont()).asCodeFont()
                typing[NSBackgroundColorAttributeName] = codeBackground
            }
            nativeTextView.typingAttributes = typing
            updateSelectedTags()
            (content as? ContentValue)?.update()
            return
        }

        val updated = NSMutableAttributedString.create(attributedString = nativeTextView.attributedText)
        if (isCodeLine(updated, lineStart, lineEnd)) {
            // Widened to the whole run: a multi-line block is one span, so one press turns
            // the entire fence off rather than just the line under the cursor.
            val block = codeRunAround(updated, lineStart)
            updated.updateFonts(rangeOf(block.first, block.count())) { (it ?: defaultFont()).asPlainFont() }
            updated.removeAttribute(NSBackgroundColorAttributeName, rangeOf(block.first, block.count()))
        } else {
            val range = rangeOf(lineStart, lineEnd - lineStart)
            updated.updateFonts(range) { (it ?: defaultFont()).asCodeFont() }
            updated.addAttribute(NSBackgroundColorAttributeName, codeBackground, range)
        }

        replaceDocument(updated)
        updateSelectedTags()
        (content as? ContentValue)?.update()
    }

    // --- Enter and typed markers ---

    /**
     * Runs after UIKit has inserted a newline. The old line keeps its formatting up to the
     * newline and the new line starts plain, except inside a code block, which continues -
     * the split Android performs by truncating spans at the insertion point.
     */
    private fun applyEnterReset(newlinePos: Int) {
        if (newlinePos < 0 || newlinePos >= documentLength) return
        val updated = NSMutableAttributedString.create(attributedString = nativeTextView.attributedText)
        val text = updated.string
        val total = updated.length.toInt()

        val oldLineStart = lineStartOf(text, newlinePos)
        val newLineEnd = lineEndOf(text, newlinePos + 1)
        val emptyLine = oldLineStart == newlinePos && newLineEnd <= newlinePos + 1
        val continueCode = if (emptyLine) {
            // Enter on an empty line exits the block - unless the block already continues
            // below this line (a blank line inside it), where the cursor just moves down
            // and the block must stay intact.
            newlinePos + 1 < total && fontAt(updated, newlinePos + 1)?.isCodeFont() == true
        } else {
            val leftIsCode = oldLineStart == newlinePos || isCodeLine(updated, oldLineStart, newlinePos)
            val rightIsCode = newLineEnd <= newlinePos + 1 ||
                    isCodeLine(updated, newlinePos + 1, newLineEnd)
            leftIsCode && rightIsCode
        }

        // The newline plus whatever of the old line moved down must not carry inline style.
        val stripEnd = newLineEnd
        if (stripEnd > newlinePos) {
            val strip = rangeOf(newlinePos, stripEnd - newlinePos)
            updated.updateFonts(strip) { defaultFont() }
            updated.removeAttribute(NSStrikethroughStyleAttributeName, strip)
            updated.removeAttribute(NSBackgroundColorAttributeName, strip)
        }
        if (continueCode && stripEnd > newlinePos + 1) {
            val rest = rangeOf(newlinePos + 1, stripEnd - newlinePos - 1)
            updated.updateFonts(rest) { defaultFont().asCodeFont() }
            updated.addAttribute(NSBackgroundColorAttributeName, codeBackground, rest)
        }

        replaceDocument(updated)

        // What gets typed next has to match the line it lands on.
        val typing = nativeTextView.typingAttributes.toMutableMap()
        if (continueCode) {
            typing[NSFontAttributeName] = defaultFont().asCodeFont()
            typing[NSBackgroundColorAttributeName] = codeBackground
        } else {
            typing[NSFontAttributeName] = defaultFont()
            typing.remove(NSStrikethroughStyleAttributeName)
            typing.remove(NSBackgroundColorAttributeName)
        }
        nativeTextView.typingAttributes = typing
    }

    /**
     * A typed `* ` marker is displayed as a bullet, matching what loading markdown produces;
     * serialization writes it back as the canonical asterisk. The replacement is the same
     * length, so the cursor does not move, and lines inside a code block are content, not
     * markers, and are left alone.
     */
    private fun substituteTypedBullet() {
        val text = documentText
        val cursor = nativeTextView.selectedRange.start
        if (cursor <= 0 || cursor > text.length) return
        val lineStart = lineStartOf(text, cursor)
        val lineEnd = lineEndOf(text, lineStart)
        var marker = lineStart
        while (marker < text.length && (text[marker] == ' ' || text[marker] == '\t')) marker++
        if (marker + 1 < text.length && text[marker] == '*' && text[marker + 1] == ' ' &&
            !isCodeLine(nativeTextView.attributedText, lineStart, lineEnd)
        ) {
            val updated = NSMutableAttributedString.create(attributedString = nativeTextView.attributedText)
            updated.replaceCharactersInRange(rangeOf(marker, 1), withString = "•")
            replaceDocument(updated)
        }
    }

    // --- Tag detection ---

    /**
     * Recomputes which format buttons are lit.
     *
     * With a collapsed cursor the buttons work by rewriting [UITextView.typingAttributes] and
     * leaving the document alone - that is the documented model ("with only a cursor,
     * formatting applies to what you type next") - so reading the document here would never
     * light anything, which is the "it works but the button doesn't show it" symptom.
     * typingAttributes is also where UITextView mirrors the document's attributes at the
     * cursor, so it covers the already-applied case as well.
     */
    internal fun updateSelectedTags() {
        val text = documentText
        val selected = nativeTextView.selectedRange
        val start = selected.start.coerceIn(0, text.length)
        val count = selected.count.coerceAtMost((text.length - start).coerceAtLeast(0))
        val tags = mutableSetOf<RichTextTags>()

        if (count == 0) {
            val typing = nativeTextView.typingAttributes
            collectTags(
                font = typing[NSFontAttributeName] as? UIFont,
                strikethrough = typing[NSStrikethroughStyleAttributeName] != null,
                link = typing[NSLinkAttributeName] != null,
                tags = tags,
            )
        } else {
            // Android unions the spans overlapping the selection, so a selection that is only
            // partly bold still lights the button; probing just its first character would not.
            val attributed = nativeTextView.attributedText
            for (i in start until start + count) {
                collectTags(
                    font = fontAt(attributed, i),
                    strikethrough = attributed.attribute(
                        NSStrikethroughStyleAttributeName, atIndex = i.toULong(), effectiveRange = null
                    ) != null,
                    link = attributed.attribute(
                        NSLinkAttributeName, atIndex = i.toULong(), effectiveRange = null
                    ) != null,
                    tags = tags,
                )
            }
        }

        // Line markers are literal text in this editor; detect them so their buttons light up.
        // Nested items carry their indent before the marker.
        val lineStart = lineStartOf(text, start)
        var markerStart = lineStart
        while (markerStart < text.length && (text[markerStart] == ' ' || text[markerStart] == '\t')) {
            markerStart++
        }
        if (text.startsWith("> ", markerStart)) tags.add(RichTextTags.QUOTE)
        if (text.startsWith("* ", markerStart) || text.startsWith("• ", markerStart)) {
            tags.add(RichTextTags.UNORDERED_LIST)
        } else if (isOrderedPrefixAt(text, markerStart)) tags.add(RichTextTags.ORDERED_LIST)

        // A fully-monospace line is a fenced code block; inline `code` is monospace that does
        // not fill its line. The two are mutually exclusive so one press never lights both.
        // An empty line has no characters to test, so it counts when the monospace mark is
        // armed there - which is what the Code Block button sets when pressed on a blank line.
        val lineEnd = lineEndOf(text, lineStart)
        val isCodeBlock = if (lineEnd == lineStart) {
            (nativeTextView.typingAttributes[NSFontAttributeName] as? UIFont)?.isCodeFont() == true
        } else {
            lineFullyMonospace(nativeTextView.attributedText, lineStart, lineEnd)
        }
        if (isCodeBlock) tags.add(RichTextTags.CODE_BLOCK)
        if (tags.contains(RichTextTags.CODE) && isCodeBlock) tags.remove(RichTextTags.CODE)

        if (currentSelectedRichTextTags.value != tags) {
            currentSelectedRichTextTags.value = tags
        }
    }

    private fun collectTags(
        font: UIFont?,
        strikethrough: Boolean,
        link: Boolean,
        tags: MutableSet<RichTextTags>,
    ) {
        if (font != null) {
            val traits = font.fontDescriptor.symbolicTraits
            if ((traits and UIFontDescriptorTraitBold) != 0u) tags.add(RichTextTags.BOLD)
            if ((traits and UIFontDescriptorTraitItalic) != 0u) tags.add(RichTextTags.ITALIC)
            when (headingLevelFor(font)) {
                1 -> tags.add(RichTextTags.HEADER1)
                2 -> tags.add(RichTextTags.HEADER2)
                3 -> tags.add(RichTextTags.HEADER3)
            }
            if (font.isCodeFont()) tags.add(RichTextTags.CODE)
        }
        if (strikethrough) tags.add(RichTextTags.STRIKETHROUGH)
        if (link) tags.add(RichTextTags.LINK)
    }

    private fun isOrderedPrefixAt(text: String, lineStart: Int): Boolean {
        var p = lineStart
        while (p < text.length && text[p].isDigit()) p++
        return p > lineStart && text.length - p >= 2 && text[p] == '.' && text[p + 1] == ' '
    }

    // --- Code tint ---

    /**
     * Rebuilds the background tint from the monospaced runs so code is visually distinct
     * beyond the font alone; call after every change that adds or removes code styling.
     */
    private fun applyCodeBackground() {
        val total = documentLength
        if (total == 0) return
        // The document's text does not change here, so whatever is armed at the cursor has
        // to survive the rewrite: replaceDocument reassigns attributedText, and that resets
        // typingAttributes to whatever the document says.
        val typing = nativeTextView.typingAttributes
        val updated = NSMutableAttributedString.create(attributedString = nativeTextView.attributedText)
        updated.removeAttribute(NSBackgroundColorAttributeName, rangeOf(0, total))
        var i = 0
        while (i < total) {
            if (fontAt(updated, i)?.isCodeFont() == true) {
                var j = i + 1
                while (j < total && fontAt(updated, j)?.isCodeFont() == true) j++
                updated.addAttribute(NSBackgroundColorAttributeName, codeBackground, rangeOf(i, j - i))
                i = j
            } else {
                i++
            }
        }
        replaceDocument(updated)
        nativeTextView.typingAttributes = typing
    }
}
