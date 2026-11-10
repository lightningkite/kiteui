package com.lightningkite.kiteui.views.l2

import com.lightningkite.kiteui.models.*
import com.lightningkite.kiteui.reactive.Action
import com.lightningkite.kiteui.views.*
import com.lightningkite.kiteui.views.direct.*
import com.lightningkite.kiteui.markdown.MarkdownNode
import com.lightningkite.kiteui.markdown.MarkdownParser
import com.lightningkite.reactive.core.BaseListenable
import com.lightningkite.reactive.core.MutableReactiveValue
import com.lightningkite.reactive.core.Signal
import kotlinx.cinterop.*
import kotlinx.coroutines.launch
import platform.Foundation.*
import platform.UIKit.*
import platform.darwin.NSObject

private val OrderedListContinue = Regex("^\\d+\\.\\s+.*")
private val OrderedListPrefix = Regex("^(\\d+)\\.\\s+")
private val FlattenWhitespace = Regex("\\s+")

@OptIn(com.lightningkite.kiteui.UnsafeModifier::class)
public actual class MarkdownRichTextEditor actual constructor(context: ElementContext) :
    NativeContainerElementWithAction(context) {

    override val native: UIStackView = UIStackView().apply {
        axis = UILayoutConstraintAxisVertical
        alignment = UIStackViewAlignmentFill
        distribution = UIStackViewDistributionFill
    }

    override fun nativeApplyTheme(theme: ThemeAndBack) {
        nativeTextView.textColor = theme.theme.foreground.closestColor().toUiColor()
        placeholderLabel.textColor = theme.theme.foreground.applyAlpha(0.5f).closestColor().toUiColor()
    }

    /** Repositions the placeholder over the empty text view. Programmatic text changes do not
     *  reach [UITextViewDelegate.textViewDidChange], so every direct mutation calls this too. */
    private fun refreshPlaceholder() {
        val show = hint.isNotEmpty() && nativeTextView.attributedText.length == 0uL
        placeholderLabel.hidden = !show
        if (!show) return
        placeholderLabel.text = hint
        placeholderLabel.sizeToFit()
        val inset = nativeTextView.textContainerInset.useContents { this }
        val size = placeholderLabel.frame.size
        placeholderLabel.frame = CGRectMake(
            inset.left + nativeTextView.textContainer.lineFragmentPadding,
            inset.top,
            size.width,
            size.height
        )
    }

    private var recursive = false
    internal val currentSelectedRichTextTags = Signal<Set<RichTextTags>>(emptySet())

    internal var linkToolbarButton: Element? = null

    public actual var suggestionHandler: SuggestionHandler? = null

    // Shown while the text view is empty; UITextView has no native hint property.
    private val placeholderLabel = UILabel().apply {
        numberOfLines = 1
        hidden = true
    }

    // Native iOS UITextView
    internal val nativeTextView = UITextView().apply {
        addSubview(placeholderLabel)
        font = UIFont.systemFontOfSize(UIFont.systemFontSize)
        allowsEditingTextAttributes = true
        backgroundColor = UIColor.clearColor

        // Swipe gestures for indent/outdent
        val swipeRight =
            UISwipeGestureRecognizer(target = this@MarkdownRichTextEditor, action = NSSelectorFromString("swipeRight:"))
        swipeRight.direction = UISwipeGestureRecognizerDirectionRight
        addGestureRecognizer(swipeRight)

        val swipeLeft =
            UISwipeGestureRecognizer(target = this@MarkdownRichTextEditor, action = NSSelectorFromString("swipeLeft:"))
        swipeLeft.direction = UISwipeGestureRecognizerDirectionLeft
        addGestureRecognizer(swipeLeft)

        val linkTap =
            UITapGestureRecognizer(
                target = this@MarkdownRichTextEditor,
                action = NSSelectorFromString("handleLinkTap:")
            )
        linkTap.cancelsTouchesInView = false
        addGestureRecognizer(linkTap)
    }

    @ObjCAction
    internal fun swipeRight(sender: UISwipeGestureRecognizer) {
        modifyIndent(true)
    }

    @ObjCAction
    internal fun swipeLeft(sender: UISwipeGestureRecognizer) {
        modifyIndent(false)
    }

    @ObjCAction
    internal fun handleLinkTap(sender: UITapGestureRecognizer) {
        if (sender.state != UIGestureRecognizerStateEnded) return
        val offset = nativeTextView.offsetFromPosition(
            nativeTextView.beginningOfDocument,
            toPosition = nativeTextView.closestPositionToPoint(sender.locationInView(nativeTextView)) ?: return
        )
        if (offset < 0L) return
        val uoffset = offset.toULong()
        if (uoffset >= nativeTextView.attributedText.length) return

        val text = nativeTextView.attributedText
        text.enumerateAttribute(
            NSLinkAttributeName,
            inRange = NSMakeRange(0u, text.length),
            options = 0u
        ) { value, range, _ ->
            if (value != null) {
                val inRange = range.useContents { location <= uoffset && uoffset < location + length }
                if (inRange) {
                    val url = when (value) {
                        is NSURL -> value.absoluteString ?: ""
                        is String -> value
                        else -> ""
                    }
                    if (url.isNotEmpty()) {
                        val loc = range.useContents { location }
                        val len = range.useContents { length }
                        editLink(url, NSMakeRange(loc, len))
                    }
                }
            }
        }
    }

    private fun modifyIndent(increase: Boolean) {
        val selectedRange = nativeTextView.selectedRange
        val text = nativeTextView.text ?: return
        val nsText = text as NSString

        // Find line start
        val lineStart = if (selectedRange.location > 0u) {
            val range =
                nsText.rangeOfString("\n", options = NSBackwardsSearch, range = NSMakeRange(0u, selectedRange.location))
            if (range.location == NSNotFound.toULong()) 0u else range.location + 1u
        } else 0u

        if (increase) {
            val mAttr = NSMutableAttributedString.create(attributedString = nativeTextView.attributedText)
            mAttr.replaceCharactersInRange(NSMakeRange(lineStart, 0u), withString = "    ")
            nativeTextView.attributedText = mAttr
            nativeTextView.selectedRange = NSMakeRange(selectedRange.location + 4u, selectedRange.length)
        } else {
            val linePrefix = nsText.substringWithRange(NSMakeRange(lineStart, minOf(4u, nsText.length - lineStart)))
            if (linePrefix.startsWith("    ")) {
                val mAttr = NSMutableAttributedString.create(attributedString = nativeTextView.attributedText)
                mAttr.replaceCharactersInRange(NSMakeRange(lineStart, 4u), withString = "")
                nativeTextView.attributedText = mAttr
                // Clamp the cursor instead of subtracting unsigned: below 4 the subtraction
                // would wrap, and inside the removed indent it must land on the line start.
                val newLocation = when {
                    selectedRange.location >= lineStart + 4u -> selectedRange.location - 4u
                    selectedRange.location > lineStart -> lineStart
                    else -> selectedRange.location
                }
                nativeTextView.selectedRange = NSMakeRange(newLocation, selectedRange.length)
            }
        }
        (content as? ContentValue)?.update()
        refreshPlaceholder()
    }

    private val delegate = object : NSObject(), UITextViewDelegateProtocol {
        override fun textViewDidChange(textView: UITextView) {
            if (recursive) return
            updateSelectedTags()
            refreshPlaceholder()
            (content as? ContentValue)?.update()
        }

        override fun textViewDidChangeSelection(textView: UITextView) {
            if (recursive) return
            updateSelectedTags()
        }

        override fun textView(
            textView: UITextView,
            shouldChangeTextInRange: CValue<NSRange>,
            replacementText: String
        ): Boolean {
            if (recursive) return true

            // Handle automatic list generation on newline
            if (replacementText == "\n") {
                val nsText = textView.text as NSString
                val location = shouldChangeTextInRange.useContents { location }

                val lineStart = if (location > 0u) {
                    val range =
                        nsText.rangeOfString("\n", options = NSBackwardsSearch, range = NSMakeRange(0u, location))
                    if (range.location == NSNotFound.toULong()) 0u else range.location + 1u
                } else 0u

                val lineText = nsText.substringWithRange(NSMakeRange(lineStart, location - lineStart))
                val trimmed = lineText.trimStart()
                val indentLength = lineText.length - trimmed.length
                val indent = lineText.take(indentLength)

                if (trimmed.startsWith("* ")) {
                    recursive = true
                    // Mutate the attributed string, not `text =`: assigning plain text would
                    // strip every attribute in the document.
                    val mAttr = NSMutableAttributedString.create(attributedString = textView.attributedText)
                    if (trimmed == "* ") {
                        mAttr.replaceCharactersInRange(NSMakeRange(lineStart, location - lineStart), withString = "")
                        textView.attributedText = mAttr
                        textView.selectedRange = NSMakeRange(lineStart, 0u)
                    } else {
                        val insert = "\n$indent* "
                        mAttr.replaceCharactersInRange(shouldChangeTextInRange, withString = insert)
                        textView.attributedText = mAttr
                        textView.selectedRange = NSMakeRange(location + insert.length.toULong(), 0u)
                    }
                    recursive = false
                    // Programmatic text changes do not reach textViewDidChange; notify here.
                    (content as? ContentValue)?.update()
                    refreshPlaceholder()
                    return false
                } else if (trimmed.matches(OrderedListContinue)) {
                    val match = OrderedListPrefix.find(trimmed)
                    if (match != null) {
                        recursive = true
                        val num = match.groupValues[1].toInt()
                        val mAttr = NSMutableAttributedString.create(attributedString = textView.attributedText)
                        if (trimmed.length <= match.value.length) {
                            mAttr.replaceCharactersInRange(NSMakeRange(lineStart, location - lineStart), withString = "")
                            textView.attributedText = mAttr
                            textView.selectedRange = NSMakeRange(lineStart, 0u)
                        } else {
                            val insert = "\n$indent${num + 1}. "
                            mAttr.replaceCharactersInRange(shouldChangeTextInRange, withString = insert)
                            textView.attributedText = mAttr
                            textView.selectedRange = NSMakeRange(location + insert.length.toULong(), 0u)
                        }
                        recursive = false
                        (content as? ContentValue)?.update()
                        refreshPlaceholder()
                        return false
                    }
                }
            }
            return true
        }
    }

    init {
        nativeTextView.delegate = delegate

        scrollingHorizontally.row {
            button {
                applyDynamicTheme {
                    if (currentSelectedRichTextTags.invoke().contains(RichTextTags.HEADER1)) SelectedSemantic else null
                }
                icon(Icon.header1, "Header 1")
                onClick {
                    toggleAttribute(
                        NSFontAttributeName,
                        UIFont.boldSystemFontOfSize(UIFont.systemFontSize * 2.0),
                        RichTextTags.HEADER1
                    )
                }
            }
            button {
                applyDynamicTheme {
                    if (currentSelectedRichTextTags.invoke().contains(RichTextTags.HEADER2)) SelectedSemantic else null
                }
                icon(Icon.header2, "Header 2")
                onClick {
                    toggleAttribute(
                        NSFontAttributeName,
                        UIFont.boldSystemFontOfSize(UIFont.systemFontSize * 1.5),
                        RichTextTags.HEADER2
                    )
                }
            }
            button {
                applyDynamicTheme {
                    if (currentSelectedRichTextTags.invoke().contains(RichTextTags.HEADER3)) SelectedSemantic else null
                }
                icon(Icon.header3, "Header 3")
                onClick {
                    toggleAttribute(
                        NSFontAttributeName,
                        UIFont.boldSystemFontOfSize(UIFont.systemFontSize * 1.17),
                        RichTextTags.HEADER3
                    )
                }
            }
            button {
                applyDynamicTheme {
                    if (currentSelectedRichTextTags.invoke().contains(RichTextTags.BOLD)) SelectedSemantic else null
                }
                icon(Icon.bold, "Bold")
                onClick { toggleFontTrait(UIFontDescriptorTraitBold, RichTextTags.BOLD) }
            }
            button {
                applyDynamicTheme {
                    if (currentSelectedRichTextTags.invoke().contains(RichTextTags.ITALIC)) SelectedSemantic else null
                }
                icon(Icon.italic, "Italic")
                onClick { toggleFontTrait(UIFontDescriptorTraitItalic, RichTextTags.ITALIC) }
            }
            button {
                applyDynamicTheme {
                    if (currentSelectedRichTextTags.invoke()
                            .contains(RichTextTags.STRIKETHROUGH)
                    ) SelectedSemantic else null
                }
                icon(Icon.strikeThrough, "Strikethrough")
                onClick {
                    toggleAttribute(
                        NSStrikethroughStyleAttributeName,
                        NSUnderlineStyleSingle,
                        RichTextTags.STRIKETHROUGH
                    )
                }
            }
            button {
                applyDynamicTheme {
                    if (currentSelectedRichTextTags.invoke().contains(RichTextTags.QOUTE)) SelectedSemantic else null
                }
                icon(Icon.qoute, "Quote")
                onClick { insertLinePrefix("> ") }
            }
            button {
                applyDynamicTheme {
                    if (currentSelectedRichTextTags.invoke().contains(RichTextTags.UNORDERED_LIST)) SelectedSemantic else null
                }
                icon(Icon.unorderedList, "Unordered List")
                onClick { insertList(ordered = false) }
            }
            button {
                applyDynamicTheme {
                    if (currentSelectedRichTextTags.invoke().contains(RichTextTags.ORDERED_LIST)) SelectedSemantic else null
                }
                icon(Icon.orderList, "Ordered List")
                onClick { insertList(ordered = true) }
            }
            button {
                applyDynamicTheme { null }
                icon(Icon.chevronRight, "Indent")
                onClick { modifyIndent(true) }
            }
            button {
                applyDynamicTheme { null }
                icon(Icon.chevronLeft, "Outdent")
                onClick { modifyIndent(false) }
            }
            button {
                applyDynamicTheme {
                    if (currentSelectedRichTextTags.invoke().contains(RichTextTags.CODE)) SelectedSemantic else null
                }
                icon(Icon.code, "Code")
                onClick {
                    toggleAttribute(
                        NSFontAttributeName,
                        UIFont.monospacedSystemFontOfSize(UIFont.systemFontSize, UIFontWeightRegular),
                        RichTextTags.CODE
                    )
                }
            }
            this@MarkdownRichTextEditor.linkToolbarButton = (button {
                applyDynamicTheme {
                    if (currentSelectedRichTextTags.invoke().contains(RichTextTags.LINK)) SelectedSemantic else null
                }
                icon(Icon.link, "Insert Link")
                onClick { this@MarkdownRichTextEditor.insertLink() }
            } as Element)
            button {
                applyDynamicTheme {
                    if (currentSelectedRichTextTags.invoke()
                            .contains(RichTextTags.CODE_BLOCK)
                    ) SelectedSemantic else null
                }
                icon(Icon.codeBlock, "Code Block")
                onClick { toggleCodeBlock() }
            }
        }

        addChild(object : NativeElement(context) {
            override val native: UITextView = this@MarkdownRichTextEditor.nativeTextView
        })
    }

    public actual var hint: String = ""
        set(value) {
            field = value
            refreshPlaceholder()
        }

    public actual val content: MutableReactiveValue<String> = ContentValue()

    internal inner class ContentValue : MutableReactiveValue<String>, BaseListenable() {
        internal fun update() = invokeAllListeners()
        override var value: String
            get() = serializeToMarkdown(nativeTextView.attributedText)
            set(value) {
                if (serializeToMarkdown(nativeTextView.attributedText) != value) {
                    val isFocused = nativeTextView.isFirstResponder
                    val selectedRange = nativeTextView.selectedRange

                    recursive = true
                    nativeTextView.attributedText = parseMarkdownToAttributedString(value)
                    recursive = false

                    // The new text can be shorter than the old selection; clamp or UITextView
                    // gets an out-of-bounds range.
                    if (isFocused) {
                        val length = nativeTextView.attributedText.length
                        if (selectedRange.location <= length) {
                            val end = minOf(selectedRange.location + selectedRange.length, length)
                            nativeTextView.selectedRange =
                                NSMakeRange(selectedRange.location, end - selectedRange.location)
                        }
                    }
                    updateSelectedTags()
                    refreshPlaceholder()
                }
            }
    }

    // --- Formatting Toggles ---

    private fun toggleFontTrait(trait: UInt, tag: RichTextTags) {
        val range = nativeTextView.selectedRange
        if (range.useContents { length == 0uL }) {
            // Collapsed cursor: format what will be typed next, via typingAttributes.
            val typing = nativeTextView.typingAttributes
            val font = typing[NSFontAttributeName] as? UIFont ?: UIFont.systemFontOfSize(UIFont.systemFontSize)
            val traits = font.fontDescriptor.symbolicTraits
            val newTraits = if ((traits and trait) == trait) traits and trait.inv() else traits or trait
            val newDescriptor = font.fontDescriptor.fontDescriptorWithSymbolicTraits(newTraits)
            val newFont = newDescriptor?.let { UIFont.fontWithDescriptor(it, 0.0) } ?: font
            nativeTextView.typingAttributes = typing + (NSFontAttributeName to newFont)
            updateSelectedTags()
            return
        }

        val attributedText = NSMutableAttributedString.create(attributedString = nativeTextView.attributedText)
        var hasTrait = false

        attributedText.enumerateAttribute(NSFontAttributeName, inRange = range, options = 0u) { value, attrRange, _ ->
            val font = value as? UIFont ?: return@enumerateAttribute
            val traits = font.fontDescriptor.symbolicTraits
            if ((traits and trait) == trait) {
                hasTrait = true
            }
        }

        attributedText.enumerateAttribute(NSFontAttributeName, inRange = range, options = 0u) { value, attrRange, _ ->
            val font = value as? UIFont ?: UIFont.systemFontOfSize(UIFont.systemFontSize)
            var newTraits = font.fontDescriptor.symbolicTraits

            newTraits = if (hasTrait) {
                newTraits and trait.inv()
            } else {
                newTraits or trait
            }

            val newDescriptor = font.fontDescriptor.fontDescriptorWithSymbolicTraits(newTraits)
            val newFont = newDescriptor?.let { UIFont.fontWithDescriptor(it, 0.0) } ?: font
            attributedText.addAttribute(NSFontAttributeName, newFont, range = attrRange)
        }

        nativeTextView.attributedText = attributedText
        updateSelectedTags()
        (content as? ContentValue)?.update()
    }

    private fun toggleAttribute(attrName: String, value: Any, tag: RichTextTags) {
        val range = nativeTextView.selectedRange
        if (range.useContents { length == 0uL }) {
            // Collapsed cursor: format what will be typed next, via typingAttributes.
            // Applying to a zero-length range used to be a silent no-op, so none of the
            // formatting buttons worked without a selection.
            val typing = nativeTextView.typingAttributes
            nativeTextView.typingAttributes =
                if (typing.containsKey(attrName)) typing - attrName else typing + (attrName to value)
            updateSelectedTags()
            return
        }
        val attributedText = NSMutableAttributedString.create(attributedString = nativeTextView.attributedText)

        var hasAttr = false
        attributedText.enumerateAttribute(attrName, inRange = range, options = 0u) { existingValue, _, _ ->
            if (existingValue != null) hasAttr = true
        }

        if (hasAttr) {
            attributedText.removeAttribute(attrName, range)
        } else {
            attributedText.addAttribute(attrName, value, range)
        }

        nativeTextView.attributedText = attributedText
        updateSelectedTags()
        (content as? ContentValue)?.update()
    }

    private fun insertLink() {
        val selRange = nativeTextView.selectedRange
        val attributedText = NSMutableAttributedString.create(attributedString = nativeTextView.attributedText)

        var existingUrl: String? = null
        var existingRange = NSMakeRange(0u, 0u)
        attributedText.enumerateAttribute(
            NSLinkAttributeName,
            inRange = selRange,
            options = 0u
        ) { value, attrRange, _ ->
            if (value != null) {
                existingUrl = when (value) {
                    is NSURL -> value.absoluteString ?: ""
                    is String -> value
                    else -> null
                }
                existingRange = attrRange
            }
        }

        if (existingUrl != null) {
            editLink(existingUrl!!, existingRange)
            return
        }

        val nsText = nativeTextView.text as? NSString ?: return
        val selectedText = if (selRange.length > 0u) nsText.substringWithRange(selRange) else ""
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
                                val mAttr =
                                    NSMutableAttributedString.create(attributedString = editor.nativeTextView.attributedText)
                                val sr = editor.nativeTextView.selectedRange
                                if (sr.length == 0uL) {
                                    val insertText = text.ifEmpty { url }
                                    mAttr.replaceCharactersInRange(sr, insertText)
                                    mAttr.addAttribute(
                                        NSLinkAttributeName,
                                        NSURL.create(string = url),
                                        NSMakeRange(sr.location, insertText.length.toULong())
                                    )
                                } else if (text.isNotEmpty()) {
                                    mAttr.replaceCharactersInRange(sr, text)
                                    mAttr.addAttribute(
                                        NSLinkAttributeName,
                                        NSURL.create(string = url),
                                        NSMakeRange(sr.location, text.length.toULong())
                                    )
                                } else {
                                    mAttr.addAttribute(NSLinkAttributeName, NSURL.create(string = url), sr)
                                }
                                editor.nativeTextView.attributedText = mAttr
                                editor.updateSelectedTags()
                                (editor.content as? ContentValue)?.update()
                            }
                        }
                    }
                }
            }
        }
    }

    private fun editLink(url: String, linkRange: NSRange) {
        val attributedText = nativeTextView.attributedText
        val linkText = if (linkRange.length > 0u) {
            (attributedText.string as NSString).substringWithRange(linkRange)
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
                            val mAttr =
                                NSMutableAttributedString.create(attributedString = editor.nativeTextView.attributedText)
                            mAttr.removeAttribute(NSLinkAttributeName, linkRange)
                            editor.nativeTextView.attributedText = mAttr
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
                                val mAttr =
                                    NSMutableAttributedString.create(attributedString = editor.nativeTextView.attributedText)
                                mAttr.removeAttribute(NSLinkAttributeName, linkRange)
                                if (newText.isNotEmpty()) {
                                    mAttr.replaceCharactersInRange(linkRange, newText)
                                    mAttr.addAttribute(
                                        NSLinkAttributeName,
                                        NSURL.create(string = newUrl),
                                        NSMakeRange(linkRange.location, newText.length.toULong())
                                    )
                                } else {
                                    mAttr.addAttribute(NSLinkAttributeName, NSURL.create(string = newUrl), linkRange)
                                }
                                editor.nativeTextView.attributedText = mAttr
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
        insertLinePrefix(if (ordered) "1. " else "* ")

    /** Inserts [prefix] at the start of the cursor's line. Mutates the attributed string so
     *  formatting survives, and shifts the selection with the insert. */
    private fun insertLinePrefix(prefix: String) {
        val range = nativeTextView.selectedRange
        val text = nativeTextView.text ?: return
        val location = range.location.toInt().coerceIn(0, text.length)
        val lineStart = if (location > 0) {
            val newline = text.lastIndexOf('\n', location - 1)
            if (newline == -1) 0 else newline + 1
        } else 0

        val mAttr = NSMutableAttributedString.create(attributedString = nativeTextView.attributedText)
        mAttr.replaceCharactersInRange(NSMakeRange(lineStart.toULong(), 0u), withString = prefix)
        nativeTextView.attributedText = mAttr
        // The cursor's line always starts at or before the cursor, so it shifts with the insert.
        nativeTextView.selectedRange = NSMakeRange(range.location + prefix.length.toULong(), range.length)

        updateSelectedTags()
        (content as? ContentValue)?.update()
        refreshPlaceholder()
    }

    /** Applies or removes the monospaced font across the cursor's line(s); the serializer turns
     *  fully-monospace lines into a fenced code block, which is what this button means. */
    private fun toggleCodeBlock() {
        val range = nativeTextView.selectedRange
        val text = nativeTextView.text ?: return
        val location = range.location.toInt().coerceIn(0, text.length)
        val lineStart = if (location > 0) {
            val newline = text.lastIndexOf('\n', location - 1)
            if (newline == -1) 0 else newline + 1
        } else 0
        val anchor = if (range.length > 0uL) {
            (range.location + range.length - 1u).toInt().coerceAtMost(text.length - 1)
        } else location
        val lineEnd = text.indexOf('\n', anchor).let { if (it == -1) text.length else it }
        if (lineEnd <= lineStart) return

        val monoRange = NSMakeRange(lineStart.toULong(), (lineEnd - lineStart).toULong())
        var alreadyCode = true
        nativeTextView.attributedText.enumerateAttributes(monoRange, options = 0u) { attrs, _, _ ->
            val font = attrs[NSFontAttributeName] as? UIFont
            if (font == null || !(font.fontName.contains("Courier") || font.fontName.contains("Mono"))) {
                alreadyCode = false
            }
        }

        val mAttr = NSMutableAttributedString.create(attributedString = nativeTextView.attributedText)
        mAttr.addAttribute(
            NSFontAttributeName,
            if (alreadyCode) UIFont.systemFontOfSize(UIFont.systemFontSize)
            else UIFont.monospacedSystemFontOfSize(UIFont.systemFontSize, UIFontWeightRegular),
            range = monoRange,
        )
        nativeTextView.attributedText = mAttr

        updateSelectedTags()
        (content as? ContentValue)?.update()
    }

    private fun updateSelectedTags() {
        val range = nativeTextView.selectedRange
        val tags = mutableSetOf<RichTextTags>()
        val documentLength = nativeTextView.attributedText.length

        if (documentLength > 0uL) {
            val checkRange = if (range.length > 0uL) range
            else if (range.location > 0u) NSMakeRange(range.location - 1u, 1u)
            else NSMakeRange(0u, 1u)

            nativeTextView.attributedText.enumerateAttributesInRange(checkRange, options = 0u) { attrs, _, _ ->
                if (attrs == null) return@enumerateAttributesInRange
                collectTags(
                    font = attrs[NSFontAttributeName] as? UIFont,
                    strikethrough = attrs[NSStrikethroughStyleAttributeName] != null,
                    link = attrs[NSLinkAttributeName] != null,
                    tags = tags,
                )
            }
        }

        // A collapsed cursor on empty text formats what will be typed next; those attributes
        // live in typingAttributes rather than in the document.
        if (range.length == 0uL) {
            val typing = nativeTextView.typingAttributes
            collectTags(
                font = typing[NSFontAttributeName] as? UIFont,
                strikethrough = typing[NSStrikethroughStyleAttributeName] != null,
                link = typing[NSLinkAttributeName] != null,
                tags = tags,
            )
        }

        // Line markers are literal text in this editor; detect them so their buttons light up.
        // The old early return on an empty document left the previous tags stuck on screen.
        val text = nativeTextView.text ?: ""
        val location = range.location.toInt().coerceIn(0, text.length)
        val lineStart = if (location > 0) {
            val newline = text.lastIndexOf('\n', location - 1)
            if (newline == -1) 0 else newline + 1
        } else 0
        if (text.startsWith("> ", lineStart)) tags.add(RichTextTags.QOUTE)
        if (text.startsWith("* ", lineStart)) tags.add(RichTextTags.UNORDERED_LIST)
        else if (isOrderedPrefixAt(text, lineStart)) tags.add(RichTextTags.ORDERED_LIST)

        if (currentSelectedRichTextTags.value != tags) {
            currentSelectedRichTextTags.value = tags
        }
    }

    private fun collectTags(font: UIFont?, strikethrough: Boolean, link: Boolean, tags: MutableSet<RichTextTags>) {
        if (font != null) {
            val traits = font.fontDescriptor.symbolicTraits
            if ((traits and UIFontDescriptorTraitBold) != 0u) tags.add(RichTextTags.BOLD)
            if ((traits and UIFontDescriptorTraitItalic) != 0u) tags.add(RichTextTags.ITALIC)

            if (font.fontName.contains("Courier") || font.fontName.contains("Mono")) tags.add(RichTextTags.CODE)

            val baseSize = UIFont.systemFontSize
            when {
                font.pointSize >= baseSize * HEADING1_FACTOR.toDouble() -> tags.add(RichTextTags.HEADER1)
                font.pointSize >= baseSize * HEADING2_FACTOR.toDouble() -> tags.add(RichTextTags.HEADER2)
                font.pointSize >= baseSize * HEADING3_FACTOR.toDouble() -> tags.add(RichTextTags.HEADER3)
            }
        }

        if (strikethrough) tags.add(RichTextTags.STRIKETHROUGH)
        if (link) tags.add(RichTextTags.LINK)
    }

    private fun isOrderedPrefixAt(text: String, lineStart: Int): Boolean {
        var p = lineStart
        while (p < text.length && text[p].isDigit()) p++
        return p > lineStart && text.length - p >= 2 && text[p] == '.' && text[p + 1] == ' '
    }

    // --- Markdown Conversion ---

    private fun serializeToMarkdown(attributedString: NSAttributedString?): String {
        if (attributedString == null || attributedString.length == 0uL) return ""
        val result = StringBuilder()
        val plainText = attributedString.string
        val text = plainText.toString()
        val nsText = plainText as NSString

        // Line-major so code fences and heading markers are decided per line: the old
        // run-based walk emitted "# " for every run of a heading and could not fence
        // multi-line code at all.
        var inCodeFence = false
        var lineStart = 0
        val total = text.length
        while (lineStart < total) {
            val newline = text.indexOf('\n', lineStart)
            val lineEnd = if (newline == -1) total else newline
            val lineIsBlank = lineStart == lineEnd
            val lineIsCode = !lineIsBlank && lineFullyMonospace(attributedString, lineStart, lineEnd)

            if (lineIsCode && !inCodeFence) {
                result.append("```\n")
                inCodeFence = true
            } else if (!lineIsCode && !lineIsBlank && inCodeFence) {
                result.append("```\n")
                inCodeFence = false
            }

            if (!lineIsBlank) {
                // One heading marker per line, taken from the first font on it.
                var headingLevel = 0
                attributedString.enumerateAttribute(
                    NSFontAttributeName,
                    inRange = NSMakeRange(lineStart.toULong(), 1u),
                    options = 0u
                ) { value, _, _ ->
                    if (headingLevel == 0) headingLevel = headingLevelFor(value as? UIFont)
                }
                if (headingLevel > 0) result.append("#".repeat(headingLevel)).append(" ")

                attributedString.enumerateAttributes(
                    NSMakeRange(lineStart.toULong(), (lineEnd - lineStart).toULong()),
                    options = 0u
                ) { attrs, runRange, _ ->
                    if (attrs == null) return@enumerateAttributes
                    val substring = nsText.substringWithRange(runRange)

                    var prefix = ""
                    var suffix = ""

                    val font = attrs[NSFontAttributeName] as? UIFont
                    if (font != null) {
                        val traits = font.fontDescriptor.symbolicTraits
                        // The heading marker already carries bold for a heading line; emitting
                        // "**" as well drifted every heading to "# **text**" on the next read.
                        if ((traits and UIFontDescriptorTraitBold) != 0u && headingLevel == 0) {
                            prefix += "**"; suffix = "**$suffix"
                        }
                        if ((traits and UIFontDescriptorTraitItalic) != 0u) {
                            prefix += "*"; suffix = "*$suffix"
                        }
                        if (!lineIsCode && (font.fontName.contains("Courier") || font.fontName.contains("Mono"))) {
                            prefix += "`"; suffix = "`$suffix"
                        }
                    }

                    if (attrs[NSStrikethroughStyleAttributeName] != null) {
                        prefix += "~~"
                        suffix = "~~$suffix"
                    }

                    val linkUrl = attrs[NSLinkAttributeName]
                    if (linkUrl != null) {
                        val url = when (linkUrl) {
                            is NSURL -> linkUrl.absoluteString ?: ""
                            is String -> linkUrl
                            else -> ""
                        }
                        // Styles wrap the link instead of being dropped with it.
                        result.append(prefix).append("[$substring]($url)").append(suffix)
                    } else {
                        result.append(prefix).append(substring).append(suffix)
                    }
                }
            }

            result.append("\n")
            if (newline == -1) break
            lineStart = newline + 1
        }

        if (inCodeFence) result.append("```\n")
        return result.toString()
    }

    private fun headingLevelFor(font: UIFont?): Int {
        if (font == null) return 0
        val baseSize = UIFont.systemFontSize
        return when {
            font.pointSize >= baseSize * HEADING1_FACTOR.toDouble() -> 1
            font.pointSize >= baseSize * HEADING2_FACTOR.toDouble() -> 2
            font.pointSize >= baseSize * HEADING3_FACTOR.toDouble() -> 3
            else -> 0
        }
    }

    private fun lineFullyMonospace(attributedString: NSAttributedString, start: Int, end: Int): Boolean {
        var mono = true
        attributedString.enumerateAttributes(
            NSMakeRange(start.toULong(), (end - start).toULong()),
            options = 0u
        ) { attrs, _, _ ->
            val font = attrs[NSFontAttributeName] as? UIFont
            if (font == null || !(font.fontName.contains("Courier") || font.fontName.contains("Mono"))) {
                mono = false
            }
        }
        return mono
    }

    private fun parseMarkdownToAttributedString(markdown: String): NSAttributedString {
        if (markdown.isBlank()) return NSAttributedString.create(string = "")
        val parser = MarkdownParser()
        val doc = parser.parse(markdown)
        val builder = NSMutableAttributedString.create(string = "")
        renderNodeToAttributedString(doc, builder)
        return builder
    }

    private fun renderNodeToAttributedString(node: MarkdownNode, builder: NSMutableAttributedString) {
        fun append(s: String) {
            builder.appendAttributedString(NSAttributedString.create(string = s))
        }

        when (node) {
            is MarkdownNode.Document -> node.children.forEach { renderNodeToAttributedString(it, builder) }
            is MarkdownNode.Paragraph -> {
                node.content.forEach { renderNodeToAttributedString(it, builder) }
                builder.appendAttributedString(NSAttributedString.create(string = "\n\n"))
            }

            is MarkdownNode.Heading -> {
                val start = builder.length
                node.content.forEach { renderNodeToAttributedString(it, builder) }
                val size = when (node.level) {
                    1 -> HEADING1_FACTOR.toDouble()
                    2 -> HEADING2_FACTOR.toDouble()
                    3 -> HEADING3_FACTOR.toDouble()
                    else -> 1.0
                }
                val font = UIFont.boldSystemFontOfSize(UIFont.systemFontSize * size)
                builder.addAttribute(NSFontAttributeName, font, NSMakeRange(start, builder.length - start))
                builder.appendAttributedString(NSAttributedString.create(string = "\n\n"))
            }

            is MarkdownNode.Text -> builder.appendAttributedString(NSAttributedString.create(string = node.content))
            is MarkdownNode.Bold -> {
                val start = builder.length
                node.children.forEach { renderNodeToAttributedString(it, builder) }
                // Note: Simplified. Proper trait addition requires reading existing font and appending traits.
                val font = UIFont.boldSystemFontOfSize(UIFont.systemFontSize)
                builder.addAttribute(NSFontAttributeName, font, NSMakeRange(start, builder.length - start))
            }

            is MarkdownNode.Italic -> {
                val start = builder.length
                node.children.forEach { renderNodeToAttributedString(it, builder) }
                val font = UIFont.italicSystemFontOfSize(UIFont.systemFontSize)
                builder.addAttribute(NSFontAttributeName, font, NSMakeRange(start, builder.length - start))
            }

            is MarkdownNode.Strikethrough -> {
                val start = builder.length
                node.children.forEach { renderNodeToAttributedString(it, builder) }
                builder.addAttribute(
                    NSStrikethroughStyleAttributeName,
                    NSUnderlineStyleSingle,
                    NSMakeRange(start, builder.length - start)
                )
            }

            is MarkdownNode.InlineCode -> {
                val start = builder.length
                builder.appendAttributedString(NSAttributedString.create(string = node.content))
                val font = UIFont.monospacedSystemFontOfSize(UIFont.systemFontSize, UIFontWeightRegular)
                builder.addAttribute(NSFontAttributeName, font, NSMakeRange(start, builder.length - start))
            }

            is MarkdownNode.Link -> {
                val start = builder.length
                node.children.forEach { renderNodeToAttributedString(it, builder) }
                builder.addAttribute(
                    NSLinkAttributeName,
                    NSURL.create(string = node.url),
                    NSMakeRange(start, builder.length - start)
                )
            }

            is MarkdownNode.CodeBlock -> {
                val start = builder.length
                builder.appendAttributedString(NSAttributedString.create(string = node.code))
                val font = UIFont.monospacedSystemFontOfSize(UIFont.systemFontSize, UIFontWeightRegular)
                builder.addAttribute(NSFontAttributeName, font, NSMakeRange(start, builder.length - start))
                builder.appendAttributedString(NSAttributedString.create(string = "\n\n"))
            }

            is MarkdownNode.OrderedList -> {
                node.items.forEachIndexed { index, item ->
                    builder.appendAttributedString(NSAttributedString.create(string = "${index + node.startNumber}. "))
                    renderNodeToAttributedString(item, builder)
                }
            }

            is MarkdownNode.UnorderedList -> {
                node.items.forEach { item ->
                    builder.appendAttributedString(NSAttributedString.create(string = "* "))
                    renderNodeToAttributedString(item, builder)
                }
            }

            is MarkdownNode.ListItem -> {
                node.children.forEach { renderNodeToAttributedString(it, builder) }
                builder.appendAttributedString(NSAttributedString.create(string = "\n"))
            }

            is MarkdownNode.TaskListItem -> {
                append(if (node.checked) "☑ " else "☐ ")
                node.children.forEach { renderNodeToAttributedString(it, builder) }
                append("\n")
            }

            // The editor's model is markdown syntax as literal text (lists already work this way),
            // so blocks are serialized back to their source form and re-parse cleanly.
            is MarkdownNode.Blockquote -> {
                val start = builder.length
                node.children.forEach { renderNodeToAttributedString(it, builder) }
                // Insert "> " per line rather than replacing the block text, which would
                // destroy the child attributes.
                val full = builder.string as NSString
                val lineStarts = ArrayList<ULong>()
                var p = start
                while (p < builder.length) {
                    val r = full.rangeOfString("\n", options = 0u, range = NSMakeRange(p, builder.length - p))
                    val lineEnd = if (r.location == NSNotFound.toULong()) builder.length else r.location
                    if (lineEnd > p) lineStarts.add(p)
                    if (lineEnd >= builder.length) break
                    p = lineEnd + 1u
                }
                lineStarts.asReversed().forEach {
                    builder.insertAttributedString(NSAttributedString.create(string = "> "), atIndex = it)
                }
            }

            is MarkdownNode.HorizontalRule -> append("---\n\n")

            is MarkdownNode.Table -> {
                fun appendRow(cells: List<List<MarkdownNode.InlineNode>>) {
                    cells.forEachIndexed { index, cell ->
                        if (index > 0) append(" | ")
                        cell.forEach { renderNodeToAttributedString(it, builder) }
                    }
                    append("\n")
                }
                appendRow(node.headers)
                if (node.alignments.isNotEmpty()) {
                    node.alignments.forEachIndexed { index, align ->
                        if (index > 0) append(" | ")
                        append(
                            when (align) {
                                Align.Center -> ":---:"
                                Align.End -> "---:"
                                else -> "---"
                            }
                        )
                    }
                    append("\n")
                } else {
                    append("---\n")
                }
                append("\n")
            }

            is MarkdownNode.Image -> append("![${node.alt}](${node.url})")

            is MarkdownNode.LineBreak -> append("\n")

            is MarkdownNode.CustomBlock -> {
                val attrs = node.attributes.entries.joinToString(" ") { "${it.key}=\"${it.value}\"" }
                append("::: ${node.type}${if (attrs.isNotEmpty()) " $attrs" else ""}\n")
                node.children.forEach { renderNodeToAttributedString(it, builder) }
                append(":::\n\n")
            }

            is MarkdownNode.BlockLink -> {
                // Flat editor text: flatten the block content into one bracketed link line so
                // neither the content nor the url is lost. Formatting inside is not preserved.
                val temp = NSMutableAttributedString.create(string = "")
                node.children.forEach { renderNodeToAttributedString(it, temp) }
                val flat = (temp.string as NSString).toString().replace(FlattenWhitespace, " ").trim()
                append("[$flat](${node.url})\n\n")
            }

            else -> {}
        }
    }
}