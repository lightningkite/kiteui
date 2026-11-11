package com.lightningkite.kiteui.views.l2

import android.graphics.Rect
import android.graphics.Typeface
import android.text.Editable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import android.text.style.URLSpan
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.EditText
import com.lightningkite.kiteui.models.Align
import com.lightningkite.kiteui.views.direct.SlightlyModifiedLinearLayout
import com.lightningkite.kiteui.views.direct.SimplifiedLinearLayout
import com.lightningkite.kiteui.models.DialogSemantic
import com.lightningkite.kiteui.models.Icon
import com.lightningkite.kiteui.models.SelectedSemantic

import com.lightningkite.kiteui.views.*
import com.lightningkite.kiteui.views.direct.*
import com.lightningkite.kiteui.views.direct.icon
import com.lightningkite.kiteui.markdown.MarkdownNode
import com.lightningkite.kiteui.markdown.MarkdownParser
import com.lightningkite.kiteui.models.ThemeAndBack
import com.lightningkite.kiteui.models.ThemeDerivation
import com.lightningkite.kiteui.models.applyAlpha
import com.lightningkite.reactive.context.reactive
import com.lightningkite.reactive.context.onRemove
import com.lightningkite.reactive.core.BaseListenable
import com.lightningkite.reactive.core.MutableReactiveValue
import com.lightningkite.reactive.core.Signal

private val FlattenWhitespace = Regex("\\s+")
private val LeadingWhitespace = Regex("^(\\s*)")
private val OrderedListContinue = Regex("^\\d+\\.\\s+.*")
private val OrderedListPrefix = Regex("^(\\d+)\\.\\s+")
private val OrderedItemLine = Regex("^(\\s*)(\\d+)\\. ")

@OptIn(com.lightningkite.kiteui.UnsafeModifier::class)
public actual class MarkdownRichTextEditor actual constructor(context: ElementContext) :
    NativeContainerElementWithAction(context) {

    override val native: SlightlyModifiedLinearLayout = SlightlyModifiedLinearLayout(context.activity).apply {
        orientation = SimplifiedLinearLayout.VERTICAL
    }

    override fun nativeApplyTheme(theme: ThemeAndBack) {
        nativeEditText.setTextColor(theme.theme.foreground.colorInt())
        // Apply a semitransparent foreground color to the hint
        nativeEditText.setHintTextColor(theme.theme.foreground.applyAlpha(0.5f).colorInt())
        // Derived from the foreground so the tint contrasts on both light and dark backgrounds.
        codeBackground = theme.theme.foreground.applyAlpha(0.15f).colorInt()
        nativeEditText.text?.let { syncCodeBackground(it) }
    }




    override fun defaultLayoutParams(): ViewGroup.LayoutParams =
        SimplifiedLinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )

    private var recursive = false

    // Tint behind code spans so code reads as code even before the monospace font registers;
    // overwritten from the theme in nativeApplyTheme.
    private var codeBackground: Int = 0x33000000

    internal val currentSelectedRichTextTags = Signal<Set<RichTextTags>>(emptySet())

    public actual var suggestionHandler: SuggestionHandler? = null

    private fun modifyIndent(increase: Boolean) {
        val start = nativeEditText.selectionStart
        val end = nativeEditText.selectionEnd
        val spannable = nativeEditText.text ?: return
        val currentLineStart = if (start > 0) {
            val lastNewline = spannable.lastIndexOf('\n', start - 1)
            if (lastNewline == -1) 0 else lastNewline + 1
        } else 0

        if (increase) {
            spannable.insert(currentLineStart, "    ")
            // Indenting an ordered item makes it part of a deeper list, so its number has to
            // follow that list rather than inherit the parent's.
            val delta = renumberOrderedListLine(spannable, currentLineStart)
            // The cursor's line starts at or before the cursor, so both ends shift; computed
            // from the pre-insert positions so it holds whether or not the platform shifts too.
            nativeEditText.setSelection(start + 4 + delta, end + 4 + delta)
        } else {
            val lineEnd = spannable.indexOf('\n', currentLineStart).let { if (it == -1) spannable.length else it }
            val lineText = spannable.substring(currentLineStart, lineEnd)
            if (lineText.startsWith("    ")) {
                spannable.delete(currentLineStart, currentLineStart + 4)
                val delta = renumberOrderedListLine(spannable, currentLineStart)
                fun shift(boundary: Int) = when {
                    boundary >= currentLineStart + 4 -> boundary - 4
                    boundary > currentLineStart -> currentLineStart
                    else -> boundary
                }
                nativeEditText.setSelection(shift(start) + delta, shift(end) + delta)
            }
        }
        (content as? ContentValue)?.update()
    }

    /** Rewrites the ordered-list number on the line at [lineStart] to continue the list
     *  directly above it at the same indent, or to start at 1 when there is none - so
     *  indenting an item begins a sublist instead of inheriting the parent's numbering.
     *  Returns how many characters the line gained or lost. */
    private fun renumberOrderedListLine(spannable: Editable, lineStart: Int): Int {
        if (lineStart >= spannable.length) return 0
        val lineEnd = spannable.indexOf('\n', lineStart).let { if (it == -1) spannable.length else it }
        val match = OrderedItemLine.find(spannable.substring(lineStart, lineEnd)) ?: return 0
        val indent = match.groupValues[1]

        var target = 1
        if (lineStart > 0) {
            val prevStart = if (lineStart >= 2) {
                val nl = spannable.lastIndexOf('\n', lineStart - 2)
                if (nl == -1) 0 else nl + 1
            } else 0
            val prevMatch = OrderedItemLine.find(spannable.substring(prevStart, lineStart - 1))
            val prevNumber = prevMatch?.groupValues?.get(2)?.toIntOrNull()
            if (prevMatch != null && prevMatch.groupValues[1] == indent && prevNumber != null) {
                target = prevNumber + 1
            }
        }

        val oldNumber = match.groupValues[2]
        val newNumber = target.toString()
        if (oldNumber == newNumber) return 0
        val digitsStart = lineStart + indent.length
        spannable.replace(digitsStart, digitsStart + oldNumber.length, newNumber)
        return newNumber.length - oldNumber.length
    }

    // Native Android EditText to handle the typing and spans
    internal val nativeEditText = EditText(context.activity).apply {
        layoutParams = SimplifiedLinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
            1f
        )
        background = null // Remove default underline
        gravity = Gravity.TOP or Gravity.START
        minLines = 3

        // Ensure it takes focus and shows keyboard
        isFocusable = true
        isFocusableInTouchMode = true

        val gestureDetector = GestureDetector(context.activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (e1 == null) return false
                val deltaX = e2.x - e1.x
                val deltaY = e2.y - e1.y
                if (Math.abs(deltaX) > Math.abs(deltaY) && Math.abs(deltaX) > 100) {
                    if (deltaX > 0) { // Swipe Right - Indent
                        modifyIndent(true)
                        return true
                    } else { // Swipe Left - Outdent
                        modifyIndent(false)
                        return true
                    }
                }
                return false
            }
        })

        setOnTouchListener { v, event ->
            val result = gestureDetector.onTouchEvent(event)
            if (result) return@setOnTouchListener true
            v.onTouchEvent(event)
        }
    }


    init {
        addChild(object : NativeElement(context) {
            override val native = this@MarkdownRichTextEditor.nativeEditText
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
                toggleSpan(RelativeSizeSpan(HEADING1_FACTOR), RichTextTags.HEADER1)
            }
            formatToolbarButton(Icon.header2, "Header 2", RichTextTags.HEADER2) {
                toggleSpan(RelativeSizeSpan(HEADING2_FACTOR), RichTextTags.HEADER2)
            }
            formatToolbarButton(Icon.header3, "Header 3", RichTextTags.HEADER3) {
                toggleSpan(RelativeSizeSpan(HEADING3_FACTOR), RichTextTags.HEADER3)
            }
            formatToolbarButton(Icon.bold, "Bold", RichTextTags.BOLD) {
                toggleStyleSpan(Typeface.BOLD, RichTextTags.BOLD)
            }
            formatToolbarButton(Icon.italic, "Italic", RichTextTags.ITALIC) {
                toggleStyleSpan(Typeface.ITALIC, RichTextTags.ITALIC)
            }
            formatToolbarButton(Icon.strikeThrough, "Strikethrough", RichTextTags.STRIKETHROUGH) {
                toggleSpan(StrikethroughSpan(), RichTextTags.STRIKETHROUGH)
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
                toggleSpan(TypefaceSpan("monospace"), RichTextTags.CODE)
            }
            formatToolbarButton(Icon.link, "Insert Link", RichTextTags.LINK) { insertLink() }
            formatToolbarButton(Icon.codeBlock, "Code Block", RichTextTags.CODE_BLOCK) { toggleCodeBlock() }
        }

        val toolbarView = native.getChildAt(native.childCount - 1)

        // 3. Toolbar position: at its natural layout position (bottom of editor) normally,
        //    sticky above the keyboard when the keyboard overlaps the editor.
        //    Only translations are used — no padding changes — to avoid layout flicker.
        val decorView = context.activity.window.decorView

        val updateToolbarPosition = {
            val r = Rect()
            decorView.getWindowVisibleDisplayFrame(r)

            val location = IntArray(2)
            native.getLocationOnScreen(location)

            val viewBottom = location[1] + native.height
            val overlap = viewBottom - r.bottom

            if (overlap > 0) {
                toolbarView.translationY = -overlap.toFloat()
            } else {
                toolbarView.translationY = 0f
            }
        }

        // 4. Attach the listeners to fire when the keyboard opens or the user scrolls.
        //    They live on the decor view, which outlives the editor, so they have to be dropped
        //    with the element or every editor instance ever created stays reachable.
        val globalLayoutListener = ViewTreeObserver.OnGlobalLayoutListener { updateToolbarPosition() }
        decorView.viewTreeObserver.addOnGlobalLayoutListener(globalLayoutListener)
        val scrollChangedListener = ViewTreeObserver.OnScrollChangedListener { updateToolbarPosition() }
        decorView.viewTreeObserver.addOnScrollChangedListener(scrollChangedListener)
        onRemove {
            decorView.viewTreeObserver.removeOnGlobalLayoutListener(globalLayoutListener)
            decorView.viewTreeObserver.removeOnScrollChangedListener(scrollChangedListener)
        }


        // Listeners for Cursor and Content updates remain unchanged below
        nativeEditText.setOnClickListener {
            val spannable = nativeEditText.text
            val start = nativeEditText.selectionStart
            if (spannable != null && start >= 0) {
                val urlSpans = spannable.getSpans(start, start, URLSpan::class.java)
                if (urlSpans.isNotEmpty()) {
                    editLink(urlSpans.first())
                    return@setOnClickListener
                }
            }
            updateSelectedTags()
        }

        nativeEditText.addTextChangedListener(object : TextWatcher {
            var newlineInsertedPos = -1

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (this@MarkdownRichTextEditor.recursive) return
                // Check if a newline was part of the change (handles autocorrect + enter)
                val changedText = s?.substring(start, start + count) ?: ""
                val newlineIndex = changedText.indexOf('\n')
                if (newlineIndex != -1) {
                    newlineInsertedPos = start + newlineIndex
                } else {
                    newlineInsertedPos = -1
                }
                updateSelectedTags()
            }
            override fun afterTextChanged(s: Editable?) {
                if (this@MarkdownRichTextEditor.recursive || s == null) return
                val pos = newlineInsertedPos
                if (pos != -1) {
                    newlineInsertedPos = -1
                    val currentLineStart = if (pos > 0) {
                        val lastNewline = s.lastIndexOf('\n', pos - 1)
                        if (lastNewline == -1) 0 else lastNewline + 1
                    } else 0

                    val lineText = s.substring(currentLineStart, pos)
                    val indentMatch = LeadingWhitespace.find(lineText)
                    val indent = indentMatch?.groupValues?.get(1) ?: ""
                    val trimmedLine = lineText.trimStart()

                    if (trimmedLine.startsWith("* ") || trimmedLine.startsWith("• ")) {
                        // Unordered list
                        if (trimmedLine == "* " || trimmedLine == "• ") {
                            this@MarkdownRichTextEditor.recursive = true
                            try {
                                s.delete(currentLineStart, pos + 1)
                            } finally {
                                this@MarkdownRichTextEditor.recursive = false
                            }
                        } else {
                            this@MarkdownRichTextEditor.recursive = true
                            try {
                                s.insert(pos + 1, indent + "• ")
                                nativeEditText.setSelection(pos + 1 + indent.length + 2)
                            } finally {
                                this@MarkdownRichTextEditor.recursive = false
                            }
                        }
                    } else if (trimmedLine.matches(OrderedListContinue)) {
                        // Ordered list
                        val match = OrderedListPrefix.find(trimmedLine)
                        if (match != null) {
                            val num = match.groupValues[1].toInt()
                            val prefixLen = match.groupValues[0].length
                            if (trimmedLine.length <= prefixLen) {
                                this@MarkdownRichTextEditor.recursive = true
                                try {
                                    s.delete(currentLineStart, pos + 1)
                                } finally {
                                    this@MarkdownRichTextEditor.recursive = false
                                }
                            } else {
                                this@MarkdownRichTextEditor.recursive = true
                                try {
                                    val nextPrefix = "${num + 1}. "
                                    s.insert(pos + 1, indent + nextPrefix)
                                    nativeEditText.setSelection(pos + 1 + indent.length + nextPrefix.length)
                                } finally {
                                    this@MarkdownRichTextEditor.recursive = false
                                }
                            }
                        }
                    } else {
                        // Modifier reset. Code blocks are the exception: Enter inside one
                        // continues it onto the new line, the way fenced blocks behave on the
                        // web, instead of resetting like inline formatting does.
                        val lineStart0 = if (pos > 0) {
                            val nl = s.lastIndexOf('\n', pos - 1)
                            if (nl == -1) 0 else nl + 1
                        } else 0
                        // The insert splits the old line at pos into [lineStart0, pos) and
                        // [pos + 1, lineEnd0); both halves must be code for it to continue.
                        val lineEnd0 = s.indexOf('\n', pos + 1).let { if (it == -1) s.length else it }
                        val emptyLine = lineStart0 == pos && lineEnd0 <= pos + 1
                        val continueCode = if (emptyLine) {
                            // Enter on an empty line exits the block - unless the block already
                            // continues below this line (a blank line inside it), where the
                            // cursor just moves down and the block must stay intact.
                            s.getSpans(pos + 1, pos + 1, TypefaceSpan::class.java).any {
                                it.family == "monospace" && s.getSpanEnd(it) > pos + 1
                            }
                        } else {
                            (lineStart0 == pos || s.isCodeLine(lineStart0, pos)) &&
                                    (lineEnd0 <= pos + 1 || s.isCodeLine(pos + 1, lineEnd0))
                        }

                        val activeSpans = s.getSpans(pos, pos, Any::class.java)
                        activeSpans.forEach { span ->
                            if (span is StyleSpan || span is StrikethroughSpan || span is TypefaceSpan || span is RelativeSizeSpan) {
                                val startSpan = s.getSpanStart(span)
                                val keepForBlock = span is TypefaceSpan && continueCode
                                when {
                                    // An armed zero-width mark grows to cover the newline when the
                                    // Enter is inserted; drop it and re-arm on the new line below.
                                    startSpan == pos && (!keepForBlock || s.getSpanEnd(span) == pos + 1) ->
                                        s.removeSpan(span)
                                    startSpan != -1 && startSpan < pos && !keepForBlock ->
                                        s.setSpan(span, startSpan, pos, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                                    // else: code block formatting survives the Enter untouched.
                                }
                            }
                        }

                        // Explicitly remove any spans starting at pos + 1
                        val nextSpans = s.getSpans(pos + 1, pos + 1, Any::class.java)
                        nextSpans.forEach { span ->
                            if (span is StyleSpan || span is StrikethroughSpan || span is TypefaceSpan || span is RelativeSizeSpan) {
                                if (s.getSpanStart(span) == pos + 1 && !(span is TypefaceSpan && continueCode)) {
                                    s.removeSpan(span)
                                }
                            }
                        }

                        if (continueCode) {
                            // The new line must be monospace too, or the block ends here.
                            val covered = s.getSpans(pos + 1, pos + 1, TypefaceSpan::class.java).any {
                                it.family == "monospace" && s.getSpanEnd(it) > pos + 1
                            }
                            if (!covered) {
                                s.setSpan(TypefaceSpan("monospace"), pos + 1, pos + 1, Spannable.SPAN_INCLUSIVE_INCLUSIVE)
                            }
                        }
                    }
                }
                // A typed "* " marker is displayed as a bullet, matching what loading markdown
                // produces; serialization writes it back as the canonical asterisk. The
                // replacement is the same length, so the cursor does not move, and lines inside
                // a code block are content, not markers, and are left alone.
                val cursor = nativeEditText.selectionStart
                if (cursor > 0) {
                    val typedLineStart = s.lastIndexOf('\n', cursor - 1).let { if (it == -1) 0 else it + 1 }
                    val typedLineEnd = s.indexOf('\n', cursor).let { if (it == -1) s.length else it }
                    var marker = typedLineStart
                    while (marker < s.length && (s[marker] == ' ' || s[marker] == '\t')) marker++
                    if (marker + 1 < s.length && s[marker] == '*' && s[marker + 1] == ' ' &&
                        !s.isCodeLine(typedLineStart, typedLineEnd)
                    ) {
                        s.replace(marker, marker + 1, "•")
                    }
                }
                // The span reset above runs after onTextChanged already refreshed the tags, so
                // refresh again here or a tag that just reset stays lit until the next keystroke.
                syncCodeBackground(s)
                updateSelectedTags()
                (content as? ContentValue)?.update()
            }
        })

    }

    public actual var hint: String
        get() = nativeEditText.hint?.toString() ?: ""
        set(value) {
            nativeEditText.hint = value
        }

    public actual val content: MutableReactiveValue<String> = ContentValue()

    // BaseListenable Binder to sync string updates
    internal inner class ContentValue : MutableReactiveValue<String>, BaseListenable() {
        internal fun update() = invokeAllListeners()
        override var value: String
            get() = serializeToMarkdown(nativeEditText.text)
            set(value) {
                if (serializeToMarkdown(nativeEditText.text) != value) {
                    val isFocused = nativeEditText.hasFocus()
                    val cursor = nativeEditText.selectionStart

                    this@MarkdownRichTextEditor.recursive = true
                    try {
                        nativeEditText.setText(parseMarkdownToSpannable(value))
                    } finally {
                        this@MarkdownRichTextEditor.recursive = false
                    }

                    if (isFocused && cursor >= 0 && cursor <= nativeEditText.text.length) {
                        nativeEditText.setSelection(cursor)
                    }
                    updateSelectedTags()
                }
            }

    }

    // --- Format Toggling Logic ---

    private fun createSimilarSpan(existing: Any): Any? {
        return when (existing) {
            is RelativeSizeSpan -> RelativeSizeSpan(existing.sizeChange)
            is StrikethroughSpan -> StrikethroughSpan()
            is TypefaceSpan -> TypefaceSpan(existing.family)
            is StyleSpan -> StyleSpan(existing.style)
            is UnderlineSpan -> UnderlineSpan()
            else -> null
        }
    }

    private fun toggleStyleSpan(style: Int, tag: RichTextTags) {
        val start = nativeEditText.selectionStart
        val end = nativeEditText.selectionEnd
        if (start < 0) return

        val spannable = nativeEditText.text ?: return

        val spans = if (start == end) {
            spannable.getSpans(start, start, StyleSpan::class.java).filter { it.style == style }
        } else {
            spannable.getSpans(start, end, StyleSpan::class.java).filter { it.style == style }
        }

        if (spans.isNotEmpty()) {
            // Turning OFF or removing from selection
            spans.forEach { span ->
                val s = spannable.getSpanStart(span)
                val e = spannable.getSpanEnd(span)

                if (s < start) {
                    // Truncate left side
                    spannable.setSpan(span, s, start, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    if (e > end) {
                        // Re-add right side
                        spannable.setSpan(StyleSpan(style), end, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                } else if (e > end) {
                    // Truncate right side
                    spannable.setSpan(span, end, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                } else {
                    // Fully within selection
                    spannable.removeSpan(span)
                }
            }
        } else {
            // Turning ON
            if (start == end) {
                // Use INCLUSIVE_INCLUSIVE so it expands as we type
                spannable.setSpan(StyleSpan(style), start, start, Spannable.SPAN_INCLUSIVE_INCLUSIVE)
            } else {
                spannable.setSpan(StyleSpan(style), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        updateSelectedTags()
        (content as? ContentValue)?.update()
    }

    private fun toggleSpan(span: Any, tag: RichTextTags) {
        val start = nativeEditText.selectionStart
        val end = nativeEditText.selectionEnd
        if (start < 0) return

        val spannable = nativeEditText.text ?: return

        val spans = if (start == end) {
            spannable.getSpans(start, start, span.javaClass).filter {
                when {
                    it is RelativeSizeSpan && span is RelativeSizeSpan -> it.sizeChange == span.sizeChange
                    it is TypefaceSpan && span is TypefaceSpan -> it.family == span.family
                    else -> true
                }
            }
        } else {
            spannable.getSpans(start, end, span.javaClass).filter {
                when {
                    it is RelativeSizeSpan && span is RelativeSizeSpan -> it.sizeChange == span.sizeChange
                    it is TypefaceSpan && span is TypefaceSpan -> it.family == span.family
                    else -> true
                }
            }
        }

        if (spans.isNotEmpty()) {
            // Turning OFF or removing from selection
            spans.forEach { existing ->
                val s = spannable.getSpanStart(existing)
                val e = spannable.getSpanEnd(existing)

                if (s < start) {
                    // Truncate left side
                    spannable.setSpan(existing, s, start, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    if (e > end) {
                        // Re-add right side
                        createSimilarSpan(existing)?.let {
                            spannable.setSpan(it, end, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                    }
                } else if (e > end) {
                    // Truncate right side
                    spannable.setSpan(existing, end, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                } else {
                    // Fully within selection
                    spannable.removeSpan(existing)
                }
            }
        } else {
            // Turning ON
            if (start == end) {
                spannable.setSpan(span, start, start, Spannable.SPAN_INCLUSIVE_INCLUSIVE)
            } else {
                spannable.setSpan(span, start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        syncCodeBackground(spannable)
        updateSelectedTags()
        (content as? ContentValue)?.update()
    }

    private fun insertLink() {
        val spannable = nativeEditText.text ?: return
        val start = nativeEditText.selectionStart
        val end = nativeEditText.selectionEnd
        if (start < 0) return

        val selectedText = if (start != end && start >= 0 && end >= 0 && end <= spannable.length) {
            spannable.substring(start, end)
        } else ""

        val existingUrlSpans = spannable.getSpans(start, start, URLSpan::class.java)
        if (existingUrlSpans.isNotEmpty()) {
            editLink(existingUrlSpans.first())
            return
        }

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
                                val sp = editor.nativeEditText.text
                                if (sp != null) {
                                    if (start == end) {
                                        val insertText = text.ifEmpty { url }
                                        sp.insert(start, insertText)
                                        sp.setSpan(
                                            URLSpan(url),
                                            start,
                                            start + insertText.length,
                                            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                                        )
                                    } else {
                                        val s = start
                                        val e = end
                                        if (text.isNotEmpty() && text != sp.substring(s, e)) {
                                            sp.replace(s, e, text)
                                            sp.setSpan(
                                                URLSpan(url),
                                                s,
                                                s + text.length,
                                                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                                            )
                                        } else {
                                            sp.setSpan(URLSpan(url), s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                                        }
                                    }
                                    editor.updateSelectedTags()
                                    (editor.content as? ContentValue)?.update()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun editLink(span: URLSpan) {
        val spannable = nativeEditText.text ?: return
        val existingS = spannable.getSpanStart(span)
        val existingE = spannable.getSpanEnd(span)
        val existingText =
            if (existingS >= 0 && existingE > existingS) spannable.substring(existingS, existingE) else ""
        val existingUrl = span.url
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
                    content.value = existingUrl
                }
                val textInputWidget = fieldTheme.textInput {
                    hint = "Link text"
                    content.value = existingText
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
                            val sp = editor.nativeEditText.text
                            if (sp != null) {
                                val ss = sp.getSpanStart(span)
                                val ee = sp.getSpanEnd(span)
                                sp.removeSpan(span)
                                if (ss >= 0 && ee > ss) {
                                    val linkText = sp.substring(ss, ee)
                                    sp.replace(ss, ee, linkText)
                                }
                                editor.updateSelectedTags()
                                (editor.content as? ContentValue)?.update()
                            }
                        }
                    }
                    expanding.space()
                    important.button {
                        text("Update")
                        onClick {
                            val url = urlInput.content.value.trim()
                            val text = textInputWidget.content.value.trim()
                            if (url.isNotEmpty()) {
                                control.close()
                                val sp = editor.nativeEditText.text
                                if (sp != null) {
                                    val ss = sp.getSpanStart(span)
                                    val ee = sp.getSpanEnd(span)
                                    sp.removeSpan(span)
                                    if (ss >= 0 && ee > ss && text.isNotEmpty()) {
                                        sp.replace(ss, ee, text)
                                        sp.setSpan(
                                            URLSpan(url),
                                            ss,
                                            ss + text.length,
                                            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                                        )
                                    } else if (ss >= 0) {
                                        sp.setSpan(URLSpan(url), ss, ee, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                                    }
                                    editor.updateSelectedTags()
                                    (editor.content as? ContentValue)?.update()
                                }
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
        val start = nativeEditText.selectionStart
        val end = nativeEditText.selectionEnd
        if (start < 0) return

        val spannable = nativeEditText.text ?: return

        val currentLineStart = if (start > 0) {
            val lastNewline = spannable.lastIndexOf('\n', start - 1)
            if (lastNewline == -1) 0 else lastNewline + 1
        } else 0

        spannable.insert(currentLineStart, prefix)
        nativeEditText.setSelection(start + prefix.length, end + prefix.length)

        updateSelectedTags()
        (content as? ContentValue)?.update()
    }

    /** Applies or removes monospace across the cursor's line(s); the serializer turns
     *  fully-monospace lines into a fenced code block, which is what this button means. */
    private fun toggleCodeBlock() {
        val selectionStart = nativeEditText.selectionStart
        val selectionEnd = nativeEditText.selectionEnd
        if (selectionStart < 0) return
        val spannable = nativeEditText.text ?: return

        val lineStart = if (selectionStart > 0) {
            val lastNewline = spannable.lastIndexOf('\n', selectionStart - 1)
            if (lastNewline == -1) 0 else lastNewline + 1
        } else 0
        val anchor = if (selectionEnd > selectionStart) selectionEnd - 1 else selectionStart
        val lineEnd = spannable.indexOf('\n', anchor).let { if (it == -1) spannable.length else it }

        val alreadyCode = spannable.isCodeLine(lineStart, lineEnd)
        if (alreadyCode) {
            // An empty line has only its own zero-width arm, so query exactly there; a real
            // line queries its own range (a multi-line block's span still overlaps it, which
            // is what lets one press turn the whole block off).
            val candidates = if (lineEnd > lineStart) {
                spannable.getSpans(lineStart, lineEnd, TypefaceSpan::class.java)
            } else {
                spannable.getSpans(lineStart, lineStart, TypefaceSpan::class.java)
            }
            candidates.filter { it.family == "monospace" }.forEach { spannable.removeSpan(it) }
        } else if (lineEnd <= lineStart) {
            // Empty line: there is nothing to style yet, so mark the insertion point - the text
            // typed next becomes code instead of the button silently doing nothing.
            spannable.setSpan(TypefaceSpan("monospace"), lineStart, lineStart, Spannable.SPAN_INCLUSIVE_INCLUSIVE)
        } else {
            spannable.setSpan(TypefaceSpan("monospace"), lineStart, lineEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        syncCodeBackground(spannable)
        updateSelectedTags()
        (content as? ContentValue)?.update()
    }

    // --- Tag Detection ---

    private fun updateSelectedTags() {
        val start = nativeEditText.selectionStart
        if (start < 0) return

        val spannable = nativeEditText.text ?: return
        val tags = mutableSetOf<RichTextTags>()
        var monoAtCursor = false

        // Grab spans immediately around the cursor
        val spans = spannable.getSpans(start, start, Any::class.java)

        spans.forEach { span ->
            when (span) {
                is StyleSpan -> {
                    if (span.style == Typeface.BOLD) tags.add(RichTextTags.BOLD)
                    if (span.style == Typeface.ITALIC) tags.add(RichTextTags.ITALIC)
                }

                is StrikethroughSpan -> tags.add(RichTextTags.STRIKETHROUGH)
                is RelativeSizeSpan -> {
                    when (span.sizeChange) {
                        HEADING1_FACTOR -> tags.add(RichTextTags.HEADER1)
                        HEADING2_FACTOR -> tags.add(RichTextTags.HEADER2)
                        HEADING3_FACTOR -> tags.add(RichTextTags.HEADER3)
                    }
                }

                is TypefaceSpan -> {
                    if (span.family == "monospace") monoAtCursor = true
                }

                is URLSpan -> tags.add(RichTextTags.LINK)
            }
        }

        // Line markers are literal text in this editor; detect them so their buttons light up.
        val lineStart = if (start > 0) {
            val lastNewline = spannable.lastIndexOf('\n', start - 1)
            if (lastNewline == -1) 0 else lastNewline + 1
        } else 0
        // Nested items carry their indent before the marker.
        var markerStart = lineStart
        while (markerStart < spannable.length &&
            (spannable[markerStart] == ' ' || spannable[markerStart] == '\t')
        ) {
            markerStart++
        }
        if (spannable.lineStartsWith(markerStart, "> ")) tags.add(RichTextTags.QUOTE)
        if (spannable.lineStartsWith(markerStart, "* ") || spannable.lineStartsWith(markerStart, "• ")) {
            tags.add(RichTextTags.UNORDERED_LIST)
        } else if (spannable.startsOrderedListAt(markerStart)) tags.add(RichTextTags.ORDERED_LIST)

        // A fully-monospace line is a fenced code block; inline `code` is monospace that does
        // not fill its line. The two are mutually exclusive so one press never lights both.
        val lineEnd = spannable.indexOf('\n', lineStart).let { if (it == -1) spannable.length else it }
        val isCodeLine = spannable.isCodeLine(lineStart, lineEnd)
        if (isCodeLine) tags.add(RichTextTags.CODE_BLOCK)
        if (monoAtCursor && !isCodeLine) tags.add(RichTextTags.CODE)

        if (currentSelectedRichTextTags.value != tags) {
            currentSelectedRichTextTags.value = tags
        }
    }

    private fun Editable.lineStartsWith(lineStart: Int, prefix: String): Boolean =
        lineStart + prefix.length <= length && (prefix.indices).all { this[lineStart + it] == prefix[it] }

    /** True when every character in [start, until) is monospace, or - on an empty line - when a
     *  zero-width monospace mark at [start] has it armed for the text typed next. */
    private fun Editable.isCodeLine(start: Int, until: Int): Boolean =
        if (start < until) {
            (start until until).all { c ->
                // Strict coverage: a bare getSpans(c, c + 1) also matches a span that merely
                // ends at c, which would count the character after inline code as code.
                getSpans(c, c + 1, TypefaceSpan::class.java).any {
                    it.family == "monospace" && getSpanStart(it) <= c && getSpanEnd(it) >= c + 1
                }
            }
        } else {
            getSpans(start, start, TypefaceSpan::class.java).any {
                it.family == "monospace" && getSpanStart(it) == start && getSpanEnd(it) == start
            }
        }

    /** True when [i] holds the first non-whitespace character of its line - an indented
     *  or quote-prefixed marker still counts, which is how a displayed bullet is recognized
     *  as a marker (a bullet after any other text is just text). */
    private fun Editable.isBulletMarkerAt(i: Int): Boolean {
        var p = i - 1
        while (p >= 0 && (this[p] == ' ' || this[p] == '\t' || this[p] == '>')) p--
        return p < 0 || this[p] == '\n'
    }

    /** Rebuilds the background tint from the monospace spans so code is visually distinct
     *  beyond the font alone; call after every change that adds or removes code styling. */
    private fun syncCodeBackground(spannable: Editable) {
        val monos = spannable.getSpans(0, spannable.length, TypefaceSpan::class.java)
            .filter { it.family == "monospace" }
        val backgrounds = spannable.getSpans(0, spannable.length, BackgroundColorSpan::class.java)
        if (monos.isEmpty() && backgrounds.isEmpty()) return
        backgrounds.forEach { spannable.removeSpan(it) }
        monos.forEach { mono ->
            // Same flags as the monospace span, so an armed zero-width mark grows with it.
            spannable.setSpan(
                BackgroundColorSpan(codeBackground),
                spannable.getSpanStart(mono),
                spannable.getSpanEnd(mono),
                spannable.getSpanFlags(mono),
            )
        }
    }

    private fun Editable.startsOrderedListAt(lineStart: Int): Boolean {
        var p = lineStart
        while (p < length && this[p].isDigit()) p++
        return p > lineStart && length - p >= 2 && this[p] == '.' && this[p + 1] == ' '
    }

    // --- Markdown Conversion ---

    private fun serializeToMarkdown(spannable: Editable?): String {
        if (spannable == null || spannable.isEmpty()) return ""
        val length = spannable.length
        val result = StringBuilder()

        data class LinkInfo(val start: Int, val end: Int, val url: String)

        val linkSpans = spannable.getSpans(0, length, URLSpan::class.java)
            .mapNotNull { span ->
                val s = spannable.getSpanStart(span)
                val e = spannable.getSpanEnd(span)
                if (s >= 0 && e >= 0 && e > s) LinkInfo(s, e, span.url) else null
            }.sortedBy { it.start }

        var currentStyles = emptyList<String>()
        val styleOrder = listOf("~~", "**", "*", "`")
        var linkIdx = 0
        var i = 0
        var inCodeFence = false
        var headingLine = false

        while (i < length) {
            val currentLink = linkSpans.getOrNull(linkIdx)?.takeIf { it.start == i }
            if (currentLink != null) {
                // Keep active styles open across the link: closing them here dropped the
                // styles from the link text and could leave the closing delimiter after a
                // space, which CommonMark will not treat as a close.
                result.append("[")
                for (j in currentLink.start until currentLink.end) {
                    result.append(spannable[j])
                }
                result.append("](${currentLink.url})")
                i = currentLink.end
                linkIdx++
                continue
            }

            if (linkSpans.getOrNull(linkIdx)?.let { i in it.start until it.end } == true) {
                i++
                continue
            }

            val char = spannable[i]

            if (i == 0 || spannable[i - 1] == '\n') {
                // A run of fully-monospace lines is a code block: wrap it in fences, and skip
                // the inline-code marker for it (the fence carries the meaning; backticks around
                // text containing newlines do not re-parse).
                val lineEnd = (i until length).firstOrNull { spannable[it] == '\n' } ?: length
                val lineIsBlank = lineEnd == i
                val lineIsCode = !lineIsBlank && spannable.isCodeLine(i, lineEnd)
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
                    while (peek < length) {
                        val peekEnd = (peek until length).firstOrNull { spannable[it] == '\n' } ?: length
                        if (peekEnd > peek) {
                            endsBlock = !spannable.isCodeLine(peek, peekEnd)
                            break
                        }
                        peek = peekEnd + 1
                    }
                    if (endsBlock) {
                        result.append("```\n")
                        inCodeFence = false
                    }
                }

                val lineSpans = spannable.getSpans(i, i + 1, RelativeSizeSpan::class.java)
                val headingSpan = lineSpans.firstOrNull { it.sizeChange > 1.0f }
                headingLine = false
                if (headingSpan != null) {
                    val level = when {
                        headingSpan.sizeChange >= HEADING1_FACTOR -> 1
                        headingSpan.sizeChange >= HEADING2_FACTOR -> 2
                        headingSpan.sizeChange >= HEADING3_FACTOR -> 3
                        else -> 0
                    }
                    if (level > 0) {
                        for (l in 0 until level) result.append("#")
                        result.append(" ")
                        // The heading parse also applies bold, so the bold marker would be
                        // emitted for every heading and never round-trip (`# x` -> `# **x**`).
                        headingLine = true
                    }
                }
            }

            val spans = spannable.getSpans(i, i + 1, Any::class.java)
            val stylesAtI = mutableSetOf<String>()
            spans.forEach { span ->
                if (spannable.getSpanStart(span) <= i && spannable.getSpanEnd(span) >= i + 1) {
                    when (span) {
                        is StyleSpan -> {
                            if (span.style == Typeface.BOLD) stylesAtI.add("**")
                            if (span.style == Typeface.ITALIC) stylesAtI.add("*")
                        }
                        is StrikethroughSpan -> stylesAtI.add("~~")
                        is TypefaceSpan -> if (span.family == "monospace") stylesAtI.add("`")
                    }
                }
            }

            val activeButShouldBeClosed = currentStyles.filter { it !in stylesAtI }
            if (activeButShouldBeClosed.isNotEmpty()) {
                currentStyles.reversed().forEach { result.append(it) }
                currentStyles = emptyList()
            }

            styleOrder.forEach { style ->
                if (style in stylesAtI && style !in currentStyles &&
                    !(headingLine && style == "**") && !(inCodeFence && style == "`")
                ) {
                    result.append(style)
                    currentStyles = currentStyles + style
                }
            }

            // Unordered markers are displayed as bullets in the editor; the serialized form
            // stays the canonical markdown asterisk (but only outside a fence, where a bullet
            // is content, not a marker).
            result.append(if (char == '•' && !inCodeFence && spannable.isBulletMarkerAt(i)) '*' else char)
            i++
        }

        if (inCodeFence) result.append("```\n")
        currentStyles.reversed().forEach { result.append(it) }

        // Block separation newlines are a rendering artifact; the web serializer emits none
        // either, so both platforms produce the same trailing form.
        return result.toString().trimEnd()
    }

    private fun parseMarkdownToSpannable(markdown: String): CharSequence {
        if (markdown.isBlank()) return ""
        val parser = MarkdownParser()
        val doc = parser.parse(markdown)
        val builder = SpannableStringBuilder()
        renderNodeToSpannable(doc, builder)
        syncCodeBackground(builder)
        return builder
    }

    /** Renders a list item's children: blocks inside an item carry no trailing blank lines of
     *  their own - a nested list follows on the next line, other blocks after a blank line -
     *  and the item itself contributes a single line break. */
    private fun SpannableStringBuilder.appendItemChildren(children: List<MarkdownNode>, depth: Int) {
        children.forEachIndexed { index, child ->
            val childStart = length
            val isList = child is MarkdownNode.OrderedList || child is MarkdownNode.UnorderedList
            // Only the first block continues the marker's line; later ones start a new line and
            // must align under the marker (four spaces per level, the indent the parser strips
            // back down). Nested lists indent themselves through the depth they render with.
            if (index > 0 && !isList) append("    ".repeat(depth + 1))
            renderNodeToSpannable(child, this, if (isList) depth + 1 else depth)
            while (length > childStart && this[length - 1] == '\n') {
                delete(length - 1, length)
            }
            if (index < children.lastIndex) {
                val next = children[index + 1]
                append(if (next is MarkdownNode.OrderedList || next is MarkdownNode.UnorderedList) "\n" else "\n\n")
            }
        }
        append("\n")
    }

    /** A list item holding more than one block ends with a blank line before the next item -
     *  that is what the web serializer emits for the same item, and without it the two
     *  platforms disagree on the markdown. Items whose last block is a nested list join
     *  without a blank there, so they are exempt. */
    private fun SpannableStringBuilder.appendBlankAfterMultiBlockItem(
        item: MarkdownNode.ListItemNode,
        hasNextItem: Boolean,
    ) {
        if (!hasNextItem || item.children.size <= 1) return
        val last = item.children.last()
        if (last is MarkdownNode.OrderedList || last is MarkdownNode.UnorderedList) return
        append("\n")
    }

    private fun renderNodeToSpannable(node: MarkdownNode, builder: SpannableStringBuilder, depth: Int = 0) {
        when (node) {
            is MarkdownNode.Document -> node.children.forEachIndexed { index, child ->
                renderNodeToSpannable(child, builder, depth)
                // Consecutive top-level lists are serialized with a blank line between them,
                // which is what the web serializer emits for the same document.
                val next = node.children.getOrNull(index + 1)
                val childIsList = child is MarkdownNode.OrderedList || child is MarkdownNode.UnorderedList
                val nextIsList = next is MarkdownNode.OrderedList || next is MarkdownNode.UnorderedList
                if (childIsList && nextIsList) builder.append("\n")
            }
            is MarkdownNode.Paragraph -> {
                node.content.forEach { renderNodeToSpannable(it, builder) }
                builder.append("\n\n")
            }

            is MarkdownNode.Heading -> {
                val start = builder.length
                node.content.forEach { renderNodeToSpannable(it, builder) }
                val size = when (node.level) {
                    1 -> HEADING1_FACTOR
                    2 -> HEADING2_FACTOR
                    3 -> HEADING3_FACTOR
                    else -> 1.0f
                }
                builder.setSpan(RelativeSizeSpan(size), start, builder.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.setSpan(StyleSpan(Typeface.BOLD), start, builder.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.append("\n\n")
            }

            is MarkdownNode.Text -> builder.append(node.content)
            is MarkdownNode.Bold -> {
                val start = builder.length
                node.children.forEach { renderNodeToSpannable(it, builder) }
                builder.setSpan(StyleSpan(Typeface.BOLD), start, builder.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }

            is MarkdownNode.Italic -> {
                val start = builder.length
                node.children.forEach { renderNodeToSpannable(it, builder) }
                builder.setSpan(StyleSpan(Typeface.ITALIC), start, builder.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }

            is MarkdownNode.Strikethrough -> {
                val start = builder.length
                node.children.forEach { renderNodeToSpannable(it, builder) }
                builder.setSpan(StrikethroughSpan(), start, builder.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }

            is MarkdownNode.InlineCode -> {
                val start = builder.length
                builder.append(node.content)
                builder.setSpan(TypefaceSpan("monospace"), start, builder.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }

            is MarkdownNode.CodeBlock -> {
                val start = builder.length
                builder.append(node.code)
                builder.setSpan(TypefaceSpan("monospace"), start, builder.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.append("\n\n")
            }

            is MarkdownNode.OrderedList -> {
                node.items.forEachIndexed { index, item ->
                    builder.append("    ".repeat(depth))
                    builder.append("${index + node.startNumber}. ")
                    renderNodeToSpannable(item, builder, depth)
                    builder.appendBlankAfterMultiBlockItem(item, index < node.items.lastIndex)
                }
            }
            is MarkdownNode.UnorderedList -> {
                node.items.forEachIndexed { index, item ->
                    builder.append("    ".repeat(depth))
                    // Displayed as a bullet; the serializer writes it back as the asterisk.
                    builder.append("• ")
                    renderNodeToSpannable(item, builder, depth)
                    builder.appendBlankAfterMultiBlockItem(item, index < node.items.lastIndex)
                }
            }


            is MarkdownNode.ListItem -> builder.appendItemChildren(node.children, depth)

            is MarkdownNode.TaskListItem -> {
                builder.append(if (node.checked) "☑ " else "☐ ")
                builder.appendItemChildren(node.children, depth)
            }

            is MarkdownNode.Link -> {
                val startPos = builder.length
                node.children.forEach { renderNodeToSpannable(it, builder) }
                builder.setSpan(URLSpan(node.url), startPos, builder.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }

            // The editor's model is markdown syntax as literal text (lists already work this way),
            // so blocks are serialized back to their source form and re-parse cleanly.
            is MarkdownNode.Blockquote -> {
                val start = builder.length
                node.children.forEach { renderNodeToSpannable(it, builder) }
                // Insert "> " per line rather than replacing the block text, which would
                // destroy the child spans.
                val lineStarts = ArrayList<Int>()
                var p = start
                while (p < builder.length) {
                    val lineEnd = (p until builder.length).firstOrNull { builder[it] == '\n' } ?: builder.length
                    if (lineEnd > p) lineStarts.add(p)
                    if (lineEnd >= builder.length) break
                    p = lineEnd + 1
                }
                lineStarts.asReversed().forEach { builder.insert(it, "> ") }
            }

            is MarkdownNode.HorizontalRule -> builder.append("---\n\n")

            is MarkdownNode.Table -> {
                fun appendRow(cells: List<List<MarkdownNode.InlineNode>>) {
                    cells.forEachIndexed { index, cell ->
                        if (index > 0) builder.append(" | ")
                        cell.forEach { renderNodeToSpannable(it, builder) }
                    }
                    builder.append("\n")
                }
                appendRow(node.headers)
                if (node.alignments.isNotEmpty()) {
                    node.alignments.forEachIndexed { index, align ->
                        if (index > 0) builder.append(" | ")
                        builder.append(
                            when (align) {
                                Align.Start -> ":---"
                                Align.Center -> ":---:"
                                Align.End -> "---:"
                                else -> "---"
                            }
                        )
                    }
                    builder.append("\n")
                } else {
                    builder.append("---\n")
                }
                builder.append("\n")
            }

            is MarkdownNode.Image -> builder.append("![${node.alt}](${node.url})")

            is MarkdownNode.LineBreak -> builder.append("\n")

            is MarkdownNode.CustomBlock -> {
                val attrs = node.attributes.entries.joinToString(" ") { "${it.key}=\"${it.value}\"" }
                builder.append("::: ${node.type}${if (attrs.isNotEmpty()) " $attrs" else ""}\n")
                node.children.forEach { renderNodeToSpannable(it, builder) }
                builder.append(":::\n\n")
            }

            is MarkdownNode.BlockLink -> {
                // Flat editor text: flatten the block content into one bracketed link line so
                // neither the content nor the url is lost. Formatting inside is not preserved.
                val temp = SpannableStringBuilder()
                node.children.forEach { renderNodeToSpannable(it, temp) }
                val flat = temp.toString().replace(FlattenWhitespace, " ").trim()
                builder.append("[$flat](${node.url})\n\n")
            }

            else -> {}
        }
    }
}