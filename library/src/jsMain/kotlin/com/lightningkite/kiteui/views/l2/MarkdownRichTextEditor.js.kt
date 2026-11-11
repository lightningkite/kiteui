package com.lightningkite.kiteui.views.l2

import com.lightningkite.kiteui.OverrideOnly
import com.lightningkite.kiteui.UnsafeModifier
import com.lightningkite.kiteui.dom.Event
import com.lightningkite.kiteui.models.Icon
import com.lightningkite.kiteui.models.SelectedSemantic
import com.lightningkite.kiteui.reactive.Action
import com.lightningkite.kiteui.views.*
import com.lightningkite.kiteui.views.direct.*
import com.lightningkite.reactive.context.onRemove
import com.lightningkite.reactive.core.BaseListenable
import com.lightningkite.reactive.core.MutableReactiveValue
import com.lightningkite.reactive.core.Signal
import com.lightningkite.kiteui.models.*
import com.lightningkite.kiteui.views.direct.icon
import com.lightningkite.kiteui.views.l2.editorHelpers.*
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.launch
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.html.HtmlGenerator
import org.intellij.markdown.parser.MarkdownParser
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.Node
import org.w3c.dom.parsing.DOMParser
import kotlin.coroutines.CoroutineContext
import kotlin.js.json

/** turndown pads list markers to a four-column width ('*   text', '1.  text'); the canonical
 *  form used by the Android serializer and the fixtures is a single space, so collapse the
 *  padding back at line starts. The number itself is kept - only the spacing is normalized.
 *  Quote prefixes are passed through, and lines that hold only the padding turndown leaves
 *  on blank lines inside a list item are emptied. */
private fun canonicalizeListMarkers(markdown: String): String = markdown
    .replace(Regex("""^[ \t]+$""", RegexOption.MULTILINE)) { "" }
    .replace(Regex("""^([ \t]*(?:>[ \t]*)*)(\d+)\. +""", RegexOption.MULTILINE)) {
        it.groupValues[1] + it.groupValues[2] + ". "
    }
    .replace(Regex("""^([ \t]*(?:>[ \t]*)*)\* +""", RegexOption.MULTILINE)) {
        it.groupValues[1] + "* "
    }

/** turndown's whitespace collapse eats the newlines of a soft-wrapped paragraph, so turn
 *  them into line-break elements first. Only newlines between text are converted - a
 *  newline next to a tag is the HTML generator's formatting, and newlines inside pre or
 *  code regions survive turndown as they are (and must stay raw text, not line breaks). */
private fun softBreaksToBr(html: String): String {
    val src = html.replace("\r\n", "\n")
    val preformatted = Regex("(?is)<(?:pre|code)\\b[^>]*>.*?</(?:pre|code)>")
    val softBreak = Regex("\n(?=[^<>\n])")
    val out = StringBuilder()
    var last = 0
    for (match in preformatted.findAll(src)) {
        out.append(src.substring(last, match.range.first).replace(softBreak, "<br>"))
        out.append(match.value)
        last = match.range.last + 1
    }
    out.append(src.substring(last).replace(softBreak, "<br>"))
    return out.toString()
}


@OptIn(UnsafeModifier::class)
public actual class MarkdownRichTextEditor actual constructor(context: ElementContext) :
    NativeContainerElementWithAction(context) {
    internal val ZERO_WIDTH_SPACE = "\u200B"
    internal val FORMATTING_TAGS =
        listOf("STRONG", "EM", "B", "I", "CODE", "A", "H1", "H2", "H3", "BLOCKQUOTE", "PRE", "S", "DEL", "U")
    internal val BLOCK_ELEMENTS = listOf("P", "H1", "H2", "H3", "LI", "BLOCKQUOTE", "PRE")
    internal val DELETE_INPUT_TYPES = listOf("deleteContentBackward", "deleteContentForward", "deleteByCut")

    internal var isProcessingEnter = false

    internal var cursorIndex: Pair<Int, Int>? = null

    internal var currentTrigger: String? = null
    internal var currentQuery: String = ""

    internal val isOrderedList = Signal(false)
    internal val _listOnly = Signal(false)

    internal var suggestionPopup: Element? = null
    internal var suggestionStartPosition: Int = 0
    internal var currentSuggestions: List<String> = emptyList()
    internal var selectedSuggestionIndex: Int = 0
    internal var isSuggestionActive: Boolean = false
    internal var documentClickListener: ((Event) -> Unit)? = null

    internal var linkToolbarButton: com.lightningkite.kiteui.views.Element? = null

    internal var isListeningForSuggestions = false

    internal val currentSelectedRichTextTags = Signal<Set<RichTextTags>>(emptySet())

    internal fun modifyIndent(increase: Boolean) {
        val doc = window.document.asDynamic()
        if (increase) {
            doc.execCommand("indent", false, null)
        } else {
            doc.execCommand("outdent", false, null)
        }
        notifyContentChanged()
    }

    internal val htmlToMarkdownProcessor = TurndownService(
        json(
            "headingStyle" to "atx",
            "emDelimiter" to "*",
            "codeBlockStyle" to "fenced"
        ).unsafeCast<TurndownOptions>()
    ).also { svc ->
        svc.keep(arrayOf("u", "sup", "sub"))
        // Line breaks stay plain newlines in markdown: the default rule would emit a
        // two-space hard break, and keeping br instead returned only its (empty) content,
        // dropping the break entirely.
        val brRule: dynamic = js("{}")
        brRule.filter = "br"
        brRule.replacement = { _: String, _: dynamic, _: dynamic -> "\n" }
        svc.addRule("lineBreak", brRule)
        val strikethroughRule: dynamic = js("{}")
        // The GFM flavour renders ~~x~~ as <span class="user-del">, not as del/s, so the
        // filter has to recognize the class too or strikethrough silently drops on roundtrip.
        strikethroughRule.filter = { node: dynamic ->
            val name = node.nodeName as? String
            name == "DEL" || name == "S" || name == "STRIKE" ||
                    (name == "SPAN" && node.classList.contains("user-del"))
        }
        strikethroughRule.replacement = { content: String, _: dynamic, _: dynamic -> "~~$content~~" }
        svc.addRule("strikethrough", strikethroughRule)
        val preRule: dynamic = js("{}")
        preRule.filter = arrayOf("pre")
        preRule.replacement = { _: String, node: dynamic, _: dynamic ->
            val element = node as org.w3c.dom.HTMLElement

            // 1. Try innerText first, as it naturally respects <p> and <br> newlines.
            var rawText = element.asDynamic().innerText as? String

            // 2. Fallback if innerText is unavailable in a detached DOM state
            if (rawText.isNullOrEmpty() || rawText == "undefined") {
                val htmlContent = element.innerHTML
                rawText = htmlContent
                    .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                    .replace(Regex("</p>\\s*<p[^>]*>", RegexOption.IGNORE_CASE), "\n")
                    .replace(Regex("</p>|<p[^>]*>|</div>|<div[^>]*>"), "\n")
                    .replace(Regex("<[^>]*>"), "") // Strip all remaining tags
                    .replace("&nbsp;", " ")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&amp;", "&")
            }

            "\n```\n${rawText.trimEnd()}\n```\n"
        }
        svc.addRule("forceFencedPre", preRule)
    }

    init {
        native.tag = "div"
        native.setAttribute("markdown-container", "true")
        native.setStyleProperty("display", "flex")
        native.setStyleProperty("flex-direction", "column")
        native.setStyleProperty("align-items", "stretch")

        // Forward background clicks to the editable text area
        native.addEventListener("click") { event ->
            // If the user clicked the empty background of the container itself
            if (event.target == native) {
                val el = textArea.element as? HTMLElement
                el?.focus()
            }
        }
        val selectedTags = currentSelectedRichTextTags
        scrollingHorizontally.row {
            // Local rather than a member extension: inside these lambdas the DSL marker blocks
            // the outer MarkdownRichTextEditor instance, so a member would need an explicit
            // receiver at every call. The action takes the editor as its receiver instead.
            // Return type is FQN: this file imports org.w3c.dom.Element, which shadows the bare name.
            fun formatToolbarButton(
                icon: Icon,
                description: String,
                tag: RichTextTags? = null,
                action: MarkdownRichTextEditor.() -> Unit,
            ): com.lightningkite.kiteui.views.Element = button {
                native.addEventListener("mousedown") { it.preventDefault() }
                if (tag != null) {
                    applyDynamicTheme {
                        if (selectedTags().contains(tag)) SelectedSemantic else null
                    }
                }
                icon(icon, description)
                onClick { action(this@MarkdownRichTextEditor) }
            }
            formatToolbarButton(Icon.header1, "Header 1", RichTextTags.HEADER1) { insertHtmlElement("h1") }
            formatToolbarButton(Icon.header2, "Header 2", RichTextTags.HEADER2) { insertHtmlElement("h2") }
            formatToolbarButton(Icon.header3, "Header 3", RichTextTags.HEADER3) { insertHtmlElement("h3") }
            formatToolbarButton(Icon.bold, "Bold", RichTextTags.BOLD) { insertHtmlElement("strong") }
            formatToolbarButton(Icon.italic, "Italic", RichTextTags.ITALIC) { insertHtmlElement("em") }
            formatToolbarButton(Icon.strikeThrough, "Strikethrough", RichTextTags.STRIKETHROUGH) { insertHtmlElement("s") }
            formatToolbarButton(Icon.quote, "Quote", RichTextTags.QUOTE) { insertHtmlElement("blockquote") }
            formatToolbarButton(Icon.unorderedList, "Unordered List", RichTextTags.UNORDERED_LIST) {
                insertList(ordered = false)
            }
            formatToolbarButton(Icon.orderedList, "Ordered List", RichTextTags.ORDERED_LIST) {
                insertList(ordered = true)
            }
            formatToolbarButton(Icon.chevronRight, "Indent") { modifyIndent(true) }
            formatToolbarButton(Icon.chevronLeft, "Outdent") { modifyIndent(false) }
            formatToolbarButton(Icon.code, "Code", RichTextTags.CODE) { insertHtmlElement("code") }
            this@MarkdownRichTextEditor.linkToolbarButton = formatToolbarButton(Icon.link, "Insert Link", RichTextTags.LINK) { openLinkEditor() }
            formatToolbarButton(Icon.codeBlock, "Code Block", RichTextTags.CODE_BLOCK) { insertHtmlElement("pre") }
        }
    }


    private var invokeContentListeners: () -> Unit = {}
    internal fun notifyContentChanged() = invokeContentListeners()

    internal var savedSelectionRange: dynamic = null

    internal val textArea = FutureElement().apply {
        tag = "div"
        setAttribute("contenteditable", "true")
        setStyleProperty("min-height", "3rem")
        setStyleProperty("outline", "none")
        // Let the text area expand and occupy all remaining vertical space inside the 50rem box
        setStyleProperty("flex-grow", "1")
        setStyleProperty("overflow-y", "auto")
        native.appendChild(this)
    }
    public actual var hint: String = ""
        set(value) {
            field = value
            textArea.setAttribute("data-placeholder", value)
        }

    internal var lastEnterInPreTime: Double = 0.0

    internal data class ListContext(
        val listItem: HTMLElement,
        val listElement: HTMLElement,
        val formattingElements: List<HTMLElement>,
        val selection: dynamic
    )

    public actual val content: MutableReactiveValue<String> = object : MutableReactiveValue<String>, BaseListenable() {
        init {
            invokeContentListeners = { invokeAllListeners() }

            textArea.addEventListener("beforeinput") { event ->
                beforeInput(event)
                return@addEventListener
            }

            textArea.addEventListener("input") {
                handleInput(it)
                invokeAllListeners()
            }
            textArea.addEventListener("click") {
                handleClick(it)
            }

            textArea.addEventListener("keyup") { event ->
                handleKeyUp(event)
            }

            textArea.addEventListener("blur") {
                val sel = window.asDynamic().getSelection()
                if (sel != null && sel.rangeCount > 0) {
                    savedSelectionRange = sel.getRangeAt(0).cloneRange()
                }
                launch {
                    currentSelectedRichTextTags.set(emptySet())
                }
            }

            textArea.addEventListener("focus") {
                launch {
                    updateSelectedRichTextTag()
                }
            }

            textArea.addEventListener("keydown") { event ->
                handleKeyDown(event)
            }

            textArea.addEventListener("paste") { event ->
                event.preventDefault()

                val clipboardData = event.asDynamic().clipboardData ?: window.asDynamic().clipboardData
                val plainText = clipboardData.getData("text/plain") as? String ?: ""
                val htmlData = clipboardData.getData("text/html") as? String ?: ""

                val selection = window.asDynamic().getSelection()
                if (selection == null || selection.rangeCount == 0) return@addEventListener
                val range = selection.getRangeAt(0)

                val cleanText = plainText.trim()
                val isUrl =
                    cleanText.matches(Regex("""^(https?|ftp):\/\/[^\s/$.?#].[^\s]*$""", RegexOption.IGNORE_CASE))

                // ==========================================
                // 1. MAGIC LINKING & AUTO-LINKING
                // Prioritize this so copying from an address bar always creates a clean link
                // ==========================================
                if (isUrl && cleanText.isNotEmpty()) {
                    val anchorElement = document.createElement("a") as HTMLElement
                    anchorElement.setAttribute("href", cleanText)
                    anchorElement.setAttribute("target", "_blank")
                    anchorElement.setAttribute("rel", "noopener noreferrer")

                    if (!range.collapsed) {
                        // Magic Link: User highlighted text, wrap it in the anchor tag
                        anchorElement.appendChild(range.extractContents())
                        range.insertNode(anchorElement)
                    } else {
                        // Auto-Link: User pasted at a blinking cursor, create text link
                        anchorElement.textContent = cleanText
                        range.insertNode(anchorElement)
                    }

                    // Move cursor to the end of the newly created link
                    range.setStartAfter(anchorElement)
                    range.collapse(true)
                    selection.removeAllRanges()
                    selection.addRange(range)

                    invokeAllListeners()
                    launch { updateSelectedRichTextTag() }
                    return@addEventListener
                }

                // ==========================================
                // 2. RICH HTML PRESERVATION
                // Safely extract links and formatting using your Markdown pipeline
                // ==========================================
                if (htmlData.isNotEmpty()) {
                    try {
                        if (!range.collapsed) {
                            range.deleteContents()
                        }

                        // A. Safely parse clipboard junk WITHOUT executing it (Fixes DOM XSS)
                        val parser = DOMParser()
                        val tempDoc = parser.parseFromString(softBreaksToBr(htmlData), "text/html")
                        val safeBody = tempDoc.body ?: throw Exception("DOMParser returned null body")

                        // B. Convert to Markdown using the sanitized DOM body directly
                        val markdown = canonicalizeListMarkers(
                            htmlToMarkdownProcessor.turndown(safeBody.asDynamic()) as? String ?: ""
                        )
                        if (markdown.isBlank()) throw Exception("Turndown returned empty markdown")

                        // C. Convert pure Markdown back to Safe HTML native to your editor
                        val f = GFMFlavourDescriptor()
                        val parsedTree = MarkdownParser(f).buildMarkdownTreeFromString(markdown)
                        val generatedHtml = HtmlGenerator(markdown, parsedTree, f, false).generateHtml()

                        // D. Parse the safe HTML into native DOM nodes
                        val safeDoc = parser.parseFromString(generatedHtml, "text/html")
                        val fragment = document.createDocumentFragment()

                        // E. Sanitize anchor tags against secondary javascript: URI XSS
                        val anchorTags = safeDoc.body?.querySelectorAll("a")
                        if (anchorTags != null) {
                            for (i in 0 until anchorTags.length) {
                                val a = anchorTags.item(i) as HTMLElement
                                val href = a.getAttribute("href") ?: ""
                                if (href.trim().lowercase().startsWith("javascript:")) {
                                    a.setAttribute("href", "#") // Neutralize the malicious link
                                }
                            }
                        }

                        // F. Flatten formatting to prevent block-level insertion crashes (Data-Loss Bug Fixed)
                        val body = safeDoc.body
                        if (body != null) {
                            var currentNode = body.firstChild
                            while (currentNode != null) {
                                val nextNode = currentNode.nextSibling

                                // If it's a block element, extract its children and append line breaks
                                if (currentNode is HTMLElement && currentNode.tagName.matches(
                                        Regex(
                                            "^(P|DIV|H[1-6]|UL|OL|LI|BLOCKQUOTE)$",
                                            RegexOption.IGNORE_CASE
                                        )
                                    )
                                ) {
                                    while (currentNode.firstChild != null) {
                                        fragment.appendChild(currentNode.firstChild!!)
                                    }
                                    // Add spacing after block elements to simulate paragraph breaks
                                    fragment.appendChild(document.createElement("br"))
                                    fragment.appendChild(document.createElement("br"))
                                } else {
                                    // It's an inline element (like <a>, <strong>) or text node, append it directly
                                    fragment.appendChild(currentNode)
                                }

                                currentNode = nextNode
                            }
                        }

                        // G. Insert safely into the editor
                        val lastChild = fragment.lastChild
                        if (fragment.childNodes.length > 0) {
                            range.insertNode(fragment)
                        }

                        // Safely move the cursor to the end of the pasted content
                        if (lastChild != null) {
                            range.setStartAfter(lastChild)
                            range.collapse(true)
                        } else {
                            range.collapse(false)
                        }

                        selection.removeAllRanges()
                        selection.addRange(range)

                        invokeAllListeners()
                        launch { updateSelectedRichTextTag() }
                        return@addEventListener

                    } catch (e: Throwable) {
                        console.log("HTML Paste failed, safely falling back to plain text. Error: ${e.message}")
                        // Do not return here. Allow the code to fall through to Step 3 (Plain Text Fallback)
                    }
                }

                // ==========================================
                // 3. STANDARD PLAIN TEXT FALLBACK
                // ==========================================
                if (plainText.isNotEmpty()) {
                    if (!range.collapsed) {
                        range.deleteContents()
                    }

                    val lines = plainText.split(Regex("\\r?\\n"))
                    val fragment = document.createDocumentFragment()
                    var lastNode: Node? = null

                    lines.forEachIndexed { index, line ->
                        val textContent = if (line.isEmpty()) "\u00A0" else line
                        val textNode = document.createTextNode(textContent)

                        fragment.appendChild(textNode)
                        lastNode = textNode

                        if (index < lines.lastIndex) {
                            val br = document.createElement("br")
                            fragment.appendChild(br)
                            lastNode = br
                        }
                    }

                    range.insertNode(fragment)

                    if (lastNode != null) {
                        range.setStartAfter(lastNode!!)
                        range.collapse(true)
                    } else {
                        range.collapse(false)
                    }

                    selection.removeAllRanges()
                    selection.addRange(range)

                    invokeAllListeners()
                    launch { updateSelectedRichTextTag() }
                }
            }

            // Held in a val and installed through asDynamic so removal passes the same function
            // reference; the document outlives the editor, so without this every instance leaks
            // and keeps running after teardown.
            val selectionChangeListener: (Event) -> Unit = { _ ->
                val selection = window.asDynamic().getSelection()
                if (selection != null && selection.rangeCount > 0) {
                    val range = selection.getRangeAt(0)
                    val startContainer = range.startContainer
                    val endContainer = range.endContainer
                    // A bare cast would throw on every later selection change once the editor
                    // is gone.
                    val editorElement = textArea.element as? HTMLElement

                    if (editorElement != null &&
                        (isNodeInsideEditor(startContainer, editorElement) ||
                                isNodeInsideEditor(endContainer, editorElement))
                    ) {
                        launch {
                            updateSelectedRichTextTag()
                        }
                    }
                }
            }
            val documentTarget = document.asDynamic()
            documentTarget.addEventListener("selectionchange", selectionChangeListener)
            onRemove { documentTarget.removeEventListener("selectionchange", selectionChangeListener) }
        }

        override var value: String
            get() {
                val rawHtml = textArea.element?.innerHTML ?: textArea.innerHtmlUnsafe ?: ""
                // Strip out all zero-width spaces before Markdown conversion
                val cleanedHtml = rawHtml.replace("\u200B", "")

                val md = htmlToMarkdownProcessor.turndown(softBreaksToBr(cleanedHtml))
                return canonicalizeListMarkers(md)
            }
            set(value) {
                fun String.normalizeForComparison(): String {
                    return this.replace("\u200B", "")
                        .replace(Regex("""^[-*+]\s+""", RegexOption.MULTILINE), "* ")
                        .replace(Regex("""^\d+\.\s+""", RegexOption.MULTILINE), "1. ")
                        .trimEnd()
                }

                if (this.value.normalizeForComparison() == value.normalizeForComparison()) {
                    return
                }

                val isFocused = document.activeElement == textArea.element
                val targetOffset = if (isFocused) getCleanCursorOffset() else 0
                if (value.isBlank()) {
                    textArea.innerHtmlUnsafe = ""
                    if (isFocused) restoreCursorPosition(targetOffset)
                    return
                }
                val f = GFMFlavourDescriptor()
                val html = MarkdownParser(f).buildMarkdownTreeFromString(value).let {
                    HtmlGenerator(value, it, f, false).generateHtml()
                }

                val cleanHtml = html
                    .removePrefix("<body>")
                    .removeSuffix("</body>")
                    .trim()

                textArea.element?.let { element ->
                    val parser = DOMParser()
                    val doc = parser.parseFromString(cleanHtml, "text/html")

                    // 1. Clear existing content safely
                    while (element.firstChild != null) {
                        element.removeChild(element.firstChild!!)
                    }

                    // 2. Safely transfer the parsed native W3C nodes into the editor
                    val body = doc.body
                    while (body != null && body.firstChild != null) {
                        val child = body.firstChild!!
                        element.appendChild(child)
                    }
                } ?: run {
                    textArea.innerHtmlUnsafe = cleanHtml
                }

                if (isFocused) {
                    restoreCleanCursorOffset(targetOffset)
                }
                launch {
                    updateSelectedRichTextTag()
                }
            }
    }

    public actual var suggestionHandler: SuggestionHandler? = null
}
