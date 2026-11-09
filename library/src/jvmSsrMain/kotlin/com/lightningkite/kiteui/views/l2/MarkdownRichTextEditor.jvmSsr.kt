package com.lightningkite.kiteui.views.l2

import com.lightningkite.kiteui.views.*
import com.lightningkite.reactive.core.BaseListenable
import com.lightningkite.reactive.core.MutableReactiveValue
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.html.HtmlGenerator
import org.intellij.markdown.parser.MarkdownParser

// Claude: server rendering shows the formatted content only; editing happens after hydration on JS.
public actual class MarkdownRichTextEditor actual constructor(context: ElementContext) : NativeContainerElementWithAction(context) {
    internal val textArea = FutureElement().apply {
        tag = "div"
        setAttribute("contenteditable", "true")
        setStyleProperty("min-height", "3rem")
        setStyleProperty("outline", "none")
        setStyleProperty("flex-grow", "1")
        setStyleProperty("overflow-y", "auto")
        native.appendChild(this)
    }

    init {
        native.tag = "div"
        native.setAttribute("markdown-container", "true")
        native.setStyleProperty("display", "flex")
        native.setStyleProperty("flex-direction", "column")
        native.setStyleProperty("align-items", "stretch")
    }

    public actual var hint: String = ""
        set(value) {
            field = value
            textArea.setAttribute("data-placeholder", value)
        }

    public actual val content: MutableReactiveValue<String> = object : MutableReactiveValue<String>, BaseListenable() {
        private var markdown: String = ""

        override var value: String
            get() = markdown
            set(value) {
                if (markdown == value) return
                markdown = value
                textArea.innerHtmlUnsafe = if (value.isBlank()) "" else {
                    val flavour = GFMFlavourDescriptor()
                    MarkdownParser(flavour).buildMarkdownTreeFromString(value).let {
                        HtmlGenerator(value, it, flavour, false).generateHtml()
                    }.removePrefix("<body>").removeSuffix("</body>").trim()
                }
                invokeAllListeners()
            }
    }

    public actual var suggestionHandler: SuggestionHandler? = null
}
