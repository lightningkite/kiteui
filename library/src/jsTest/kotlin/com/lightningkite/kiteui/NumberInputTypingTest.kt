package com.lightningkite.kiteui

import com.lightningkite.kiteui.models.Theme
import com.lightningkite.kiteui.views.direct.NumberInput
import com.lightningkite.kiteui.views.direct.col
import com.lightningkite.kiteui.views.direct.numberInput
import com.lightningkite.reactive.core.MutableReactive
import com.lightningkite.reactive.core.Signal
import com.lightningkite.reactive.extensions.asDouble
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.events.Event
import kotlin.test.Test
import kotlin.test.assertEquals

/** Types into a mounted number input as a browser does: each key edits the text, moves the caret, and fires `input`. */
class NumberInputTypingTest {
    private lateinit var view: NumberInput
    private val input: HTMLInputElement get() = view.input.native.element as HTMLInputElement

    private fun show(number: MutableReactive<Double?>) {
        root(Theme(id = "unitTest")) {
            col { numberInput { view = this; content bind number } }
        }
    }

    private val textWithCaret: String get() = input.selectionStart!!.let { input.value.take(it) + "|" + input.value.drop(it) }

    private fun type(text: String) {
        for (char in text) {
            val at = input.selectionStart!!
            input.value = input.value.take(at) + char + input.value.drop(input.selectionEnd!!)
            input.setSelectionRange(at + 1, at + 1)
            input.dispatchEvent(Event("input"))
        }
    }

    private fun backspace() {
        val at = input.selectionStart!!
        input.value = input.value.take(at - 1) + input.value.drop(at)
        input.setSelectionRange(at - 1, at - 1)
        input.dispatchEvent(Event("input"))
    }

    private fun assertTyping(number: MutableReactive<Double?>, value: () -> Any?, vararg steps: Triple<Char, String, Any?>) {
        show(number)
        for ((key, text, expected) in steps) {
            type(key.toString())
            assertEquals(text, textWithCaret)
            assertEquals(expected, value(), text)
        }
    }

    @Test
    fun halfTypedNumbersStayAsTyped() {
        val saved = Signal<Double?>(null)
        assertTyping(saved, { saved.value },
            Triple('-', "-|", null), Triple('1', "-1|", -1.0), Triple('2', "-12|", -12.0), Triple('3', "-123|", -123.0),
            Triple('4', "-1,234|", -1234.0), Triple('.', "-1,234.|", -1234.0), Triple('0', "-1,234.0|", -1234.0), Triple('5', "-1,234.05|", -1234.05),
        )
    }

    @Test
    fun aLeadingMinusZeroStaysWhileTypingAWholeNumber() {
        val saved = Signal<Int?>(null)
        assertTyping(saved.asDouble(), { saved.value },
            Triple('-', "-|", null), Triple('0', "-0|", 0), Triple('5', "-05|", -5),
        )
    }

    @Test
    fun editingInTheMiddleKeepsTheCaretBesideTheSameDigit() {
        val saved = Signal<Double?>(1234567.0)
        show(saved)
        input.setSelectionRange(3, 3)
        type("9")
        assertEquals("12,9|34,567", textWithCaret)
        backspace()
        assertEquals("1,2|34,567", textWithCaret)
        input.setSelectionRange(2, 2)
        backspace()
        assertEquals("1|,234,567", textWithCaret)
        input.setSelectionRange(0, 0)
        type("-")
        assertEquals("-|1,234,567", textWithCaret)
        assertEquals(-1234567.0, saved.value)
    }

    @Test
    fun longAndTinyNumbersStayAsTyped() {
        for (typed in listOf("123456789012345678901234", "0.12345678901234", "0.00000000001", "-0.00000000001")) {
            val saved = Signal<Double?>(null)
            show(saved)
            type(typed)
            assertEquals(typed, input.value.replace(",", ""))
            assertEquals(input.value.length, input.selectionStart)
            assertEquals(typed.toDouble(), saved.value)
        }
    }

    @Test
    fun aComputedNumberIsShownRounded() {
        val saved = Signal<Double?>(null)
        show(saved)
        saved.value = 4.35 * 100
        assertEquals("435", input.value)
    }

    @Test
    fun showingANumberDoesNotRoundTheSavedOne() {
        val saved = Signal<Double?>(null)
        show(saved)
        for ((number, text) in listOf(1.0 / 3 to "0.333333333", 4.35 * 100 to "435", 435.0 to "435")) {
            saved.value = number
            assertEquals(text, input.value)
            assertEquals(number, saved.value)
            assertEquals(number, view.content.value)
        }
        type("6")
        assertEquals(4356.0, saved.value)
    }

    @Test
    fun retypingARoundedNumberSavesWhatIsTyped() {
        val saved = Signal<Double?>(null)
        show(saved)
        saved.value = 4.35 * 100
        repeat(3) { backspace() }
        assertEquals(null, saved.value)
        type("435")
        assertEquals(435.0, saved.value)
    }

    @Test
    fun aSecondInputForTheSameNumberDoesNotChangeWhatIsTyped() {
        val saved = Signal<Double?>(null)
        root(Theme(id = "unitTest")) {
            col {
                numberInput { content bind saved }
                numberInput { view = this; content bind saved }
            }
        }
        type("1234.1234567")
        assertEquals("1,234.1234567|", textWithCaret)
        assertEquals(1234.1234567, saved.value)
    }
}
