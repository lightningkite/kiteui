package com.lightningkite.kiteui

import com.lightningkite.kiteui.models.*
import com.lightningkite.kiteui.reactive.Action
import com.lightningkite.kiteui.views.direct.Button
import com.lightningkite.kiteui.views.direct.button
import com.lightningkite.kiteui.views.direct.col
import com.lightningkite.kiteui.views.direct.text
import com.lightningkite.kiteui.views.native
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.css.CSSGroupingRule
import org.w3c.dom.css.CSSRule
import org.w3c.dom.css.CSSRuleList
import org.w3c.dom.css.CSSStyleRule
import org.w3c.dom.css.CSSStyleSheet
import org.w3c.dom.events.KeyboardEvent
import org.w3c.dom.events.KeyboardEventInit
import kotlin.test.Test
import kotlin.test.assertEquals

class DisabledButtonTest {
    private var runs = 0

    private fun mountButton(): Button {
        lateinit var result: Button
        root(Theme(id = "disabledButtonTest", background = Color.white)) {
            col {
                button {
                    result = this
                    text("Save")
                    action = Action("Save", frequencyCap = null) { runs++ }
                }
            }
        }
        return result
    }

    private val Button.html get() = native.element as HTMLElement

    private fun selectors(rules: CSSRuleList): List<String> = (0 until rules.length).flatMap { i ->
        val rule: CSSRule = rules.item(i)!!
        when (rule) {
            is CSSStyleRule -> listOf(rule.selectorText)
            is CSSGroupingRule -> selectors(rule.cssRules)
            else -> emptyList()
        }
    }

    /** Whether any theme rule would apply to this button while it is in the [state] pseudo-class. */
    private fun Button.isStyledWhen(state: String): Boolean =
        (0 until document.styleSheets.length)
            .map { document.styleSheets.item(it) as CSSStyleSheet }
            // Claude: reading the rules of a linked cross-origin sheet (fonts from other tests) throws.
            .filter { it.href == null }
            .flatMap { selectors(it.cssRules) }
            .filter { ".clickable$state" in it }
            // Claude: a script can't put an element into :active or :hover, so match the rest of the selector.
            .any { html.matches(it.replace(state, "")) }

    @Test
    fun onlyAnEnabledButtonLooksPressedOrHovered() {
        val button = mountButton()
        for (state in listOf(":active", ":hover")) {
            button.enabled = true
            assertEquals(true, button.isStyledWhen(state), "enabled $state")
            button.enabled = false
            assertEquals(false, button.isStyledWhen(state), "disabled $state")
        }
    }

    @Test
    fun onlyAnEnabledButtonRunsItsAction() {
        val button = mountButton()
        fun pressEnter() = button.html.dispatchEvent(KeyboardEvent("keypress", KeyboardEventInit(code = "Enter")))
        button.enabled = false
        val _ = pressEnter()
        assertEquals(0, runs)
        button.enabled = true
        val _ = pressEnter()
        assertEquals(1, runs)
    }
}
