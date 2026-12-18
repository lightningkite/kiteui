@file:OptIn(ExperimentalContracts::class)

package com.lightningkite.kiteui.views.l2

import com.lightningkite.kiteui.ExperimentalKiteUi
import com.lightningkite.kiteui.OverrideOnly
import com.lightningkite.kiteui.models.*
import com.lightningkite.kiteui.views.*
import com.lightningkite.kiteui.views.direct.LinearLayoutElement
import com.lightningkite.kiteui.views.direct.RowOrCol
import com.lightningkite.kiteui.views.direct.col
import com.lightningkite.kiteui.views.direct.text
import com.lightningkite.kiteui.reactive.issueText
import com.lightningkite.kiteui.reactive.validate
import com.lightningkite.reactive.context.ReactiveContext
import com.lightningkite.reactive.context.invoke
import com.lightningkite.reactive.core.Signal
import com.lightningkite.reactive.lensing.validation.IssueTracking
import com.lightningkite.reactive.lensing.validation.issues
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.InvocationKind
import kotlin.contracts.contract

/**
 * Semantic for label text (usually smaller)
 *
 * Automatically applied to [labels][label]
 * */
public data object LabelSemantic : Semantic("label") {
    override fun default(theme: Theme): ThemeAndBack = theme[SubtextSemantic]
}

/**
 * Semantic for sections with a label, used to control the space between labels and main content
 *
 * Automatically applied to [labels][label]
 * */
public data object LabelGapSemantic : Semantic("labelgp") {
    override fun default(theme: Theme): ThemeAndBack = theme.withoutBack(
        cascading = false,
        gap = theme.gap * 0.1
    )
}

public class LabeledView(private val container: RowOrCol): LinearLayoutElement by container {
    public constructor(context: ElementContext) : this(RowOrCol(context))

    private val label = atStart.themed(LabelSemantic).text()
    public var content: String by label::content

    init {
        themeChoice += LabelGapSemantic
        container.vertical = true
    }

    @OverrideOnly
    override fun onStartup() {
        container.onStartup()
        val target = findFirstInteractiveDescendant()
        if (target != null) {
            label.labelFor = target
        }
    }
}

internal fun Element.findFirstInteractiveDescendant(): InteractiveElement? {
    if (this is InteractiveElement) return this
    if (this is ElementWithChildren) {
        for (child in children) {
            val found = child.findFirstInteractiveDescendant()
            if (found != null) return found
        }
    }
    return null
}

public inline fun ElementWriter.label(setup: LabeledView.() -> Unit = {}): LabeledView {
    contract { callsInPlace(setup, InvocationKind.EXACTLY_ONCE) }
    return write(LabeledView(context), setup)
}

public inline fun ElementWriter.label(label: String, setup: LinearLayoutElement.() -> Unit): LabeledView {
    contract { callsInPlace(setup, InvocationKind.EXACTLY_ONCE) }
    return label {
        content = label
        setup()
    }
}

public inline fun ElementWriter.field(label: String, content: ElementWriter.CanAddTheme.() -> Unit): LabeledView {
    contract { callsInPlace(content, InvocationKind.EXACTLY_ONCE) }
    return label(label) {
        fieldTheme.content()
        errorText()
    }
}

/**
 * Whether the user has tried to submit the form this context is in. The form's screen sets it; [field] shows issues once it is `true`.
 *
 * Everything inside the context that sets it shares it, so a screen sets it at its top, before writing its fields:
 * `context.submitAttempted = Signal(false)`.  Unset, each context that reads it makes its own.  Each page and dialog
 * has its own context, so a submit attempt on one doesn't show the issues of another.
 */
public var ElementContext.submitAttempted: Signal<Boolean> by lazyContextAddon { Signal(false) }

/** Labels the input made by [setup] and shows [validate]'s issues under it, once the user has tried to submit the form. */
public inline fun ElementWriter.field(label: String, validate: IssueTracking, setup: ElementWriter.CanAddTheme.() -> Unit) {
    contract { callsInPlace(setup, InvocationKind.EXACTLY_ONCE) }
    val submitAttempted = context.submitAttempted
    val showValidation: ReactiveContext.() -> Boolean = { submitAttempted() }
    label(label) {
        fieldTheme.validate(validate, appliedWhen = showValidation).setup()
        issueText(validate.issues, shownWhen = showValidation)
    }
}

/** Shows [validate]'s issues under the input made by [setup], once the user has tried to submit the form. */
public inline fun ElementWriter.field(validate: IssueTracking, setup: ElementWriter.CanAddTheme.() -> Unit) {
    contract { callsInPlace(setup, InvocationKind.EXACTLY_ONCE) }
    val submitAttempted = context.submitAttempted
    val showValidation: ReactiveContext.() -> Boolean = { submitAttempted() }
    col {
        themeChoice += LabelGapSemantic
        fieldTheme.validate(validate, appliedWhen = showValidation).setup()
        issueText(validate.issues, shownWhen = showValidation)
    }
}