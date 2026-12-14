package com.lightningkite.kiteui.views

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.text.TextRange
import com.lightningkite.kiteui.models.*
import com.lightningkite.kiteui.reactive.Action
import com.lightningkite.kiteui.views.direct.*
import com.lightningkite.kiteui.views.l2.overlayFrame
import com.lightningkite.reactive.context.*
import com.lightningkite.reactive.core.*
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.math.abs
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height

@OptIn(ExperimentalTestApi::class)
class InputsTest {
    private fun ComposeUiTest.field(index: Int) = onAllNodes(hasSetTextAction())[index]

    // `bind` syncs through coroutines on the main dispatcher, which waitForIdle doesn't wait for.
    private fun ComposeUiTest.awaitText(index: Int, text: String) = waitUntil("field $index shows '$text'", 2_000) {
        field(index).fetchSemanticsNode().config[SemanticsProperties.EditableText].text == text
    }

    private fun <T> ComposeUiTest.awaitValue(signal: Signal<T>, value: T) = waitUntil("signal holds $value, not ${signal.value}", 2_000) {
        signal.value == value
    }

    // As the web's `.kui::placeholder { color: currentcolor; opacity: 0.3 }`.
    @Test
    fun hintsAreTheForegroundAtThirtyPercent() {
        val theme = testTheme.copy(id = "half-red", foreground = Color.red.withAlpha(0.5f))
        assertEquals(Color.red.withAlpha(0.15f).toCompose(), theme.hintColor)
    }

    // As on the web, Enter in a single-line field runs its action.
    @Test
    fun enterInSingleLineFieldsRunsTheAction() = runKiteUiTest {
        val submitted = ArrayList<String>()
        fun submit(name: String) = Action(name, frequencyCap = null) { submitted += name }
        showKiteUi {
            col {
                fieldTheme.textInput { action = submit("text") }
                fieldTheme.numberInput { action = submit("number") }
                fieldTheme.phoneNumberInput { action = submit("formatted") }
                fieldTheme.autoCompleteTextField { action = submit("autocomplete") }
                fieldTheme.localDateField { action = submit("date") }
            }
        }
        for (i in 0 until 5) {
            field(i).performClick()
            field(i).performKeyInput { pressKey(Key.Enter) }
        }
        waitUntil("all submitted, got $submitted", 2_000) { submitted.size == 5 }
        assertEquals(listOf("text", "number", "formatted", "autocomplete", "date"), submitted)
    }

    @Test
    fun textAreaTakesLinesAndSubmitsOnEnter() = runKiteUiTest {
        val notes = Signal("")
        var submitted = 0
        showKiteUi {
            col {
                fieldTheme.textArea {
                    hint = "Notes"
                    content bind notes
                    action = Action("Submit") { submitted++ }
                }
            }
        }
        field(0).performTextInput("one\ntwo")
        awaitValue(notes, "one\ntwo")
        field(0).performKeyInput { pressKey(Key.Enter) }
        waitUntil("submitted", 2_000) { submitted == 1 }
        field(0).assertTextEquals("one\ntwo")
        notes.value = "replaced"
        awaitText(0, "replaced")
    }

    // Like setting an <input>'s value: a prefilled field gets typed onto the end, not the start.
    @Test
    fun valuesSetFromOutsidePutTheCursorAtTheEnd() = runKiteUiTest {
        val name = Signal("")
        val notes = Signal("")
        showKiteUi {
            col {
                fieldTheme.textInput { content bind name }
                fieldTheme.textArea { content bind notes }
            }
        }
        name.value = "Old name"
        notes.value = "Old notes"
        awaitText(0, "Old name")
        awaitText(1, "Old notes")
        for ((index, text) in listOf(0 to "Old name", 1 to "Old notes")) {
            assertEquals(TextRange(text.length), field(index).fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
        }
        field(0).performTextInput("!")
        awaitValue(name, "Old name!")
    }

    // Like an <input>: when a row stretches a single-line field, its text stays centered vertically.
    @Test
    fun stretchedFieldsCenterTheirText() = runKiteUiTest {
        val root = showKiteUi {
            col {
                row {
                    sizeConstraints(width = 10.px, height = 80.px).space()
                    fieldTheme.textInput { content.value = "Text" }
                }
            }
        }
        waitForIdle()
        val shot = saveScreenshot(root, "stretched-field")
        val box = field(0).getUnclippedBoundsInRoot()
        // 80dp, less the field's padding.
        assertTrue(box.height > 40.dp, "the row stretches the field, got ${box.height}")
        // In pixels, inside the field's outline.
        val d = root.density
        val left = (box.left.value * d).toInt()
        val top = ((box.top.value + 4) * d).toInt()
        val bottom = ((box.bottom.value - 4) * d).toInt()
        // Rows where the start of the field differs from its empty end hold the text.
        val background = shot.getRGB(((box.right.value - 20) * d).toInt(), (top + bottom) / 2)
        val textRows = (top until bottom).filter { y -> ((left + 8 * d).toInt() until (left + 60 * d).toInt()).any { x -> shot.getRGB(x, y) != background } }
        val textCenter = (textRows.first() + textRows.last()) / 2f
        assertTrue(abs(textCenter - (top + bottom) / 2f) < 4 * d, "text centered at $textCenter, field spans $top..$bottom")
    }

    @Test
    fun numberInputFormatsAndParses() = runKiteUiTest {
        val amount = Signal<Double?>(null)
        showKiteUi { col { fieldTheme.numberInput { content bind amount } } }
        field(0).performTextInput("1234.5")
        awaitValue(amount, 1234.5)
        field(0).assertTextEquals("1,234.5")
        amount.value = 98765.0
        awaitText(0, "98,765")
        field(0).performTextClearance()
        awaitValue(amount, null)
    }

    @Test
    fun formattedTextInputKeepsRawData() = runKiteUiTest {
        val phone = Signal("")
        showKiteUi { col { fieldTheme.phoneNumberInput { content bind phone } } }
        field(0).performTextInput("5551234567")
        awaitValue(phone, "5551234567")
        field(0).assertTextEquals("(555) 123-4567")
        phone.value = "8015550000"
        awaitText(0, "(801) 555-0000")
    }

    @Test
    fun phoneNumberInputKeepsEveryDigitAndTheCountryCode() = runKiteUiTest {
        val phone = Signal("")
        showKiteUi { col { fieldTheme.phoneNumberInput { content bind phone } } }
        field(0).performTextInput("+18015550123")
        awaitValue(phone, "+18015550123")
        field(0).assertTextEquals("+1 (801) 555-0123")
        phone.value = "801555012345"
        awaitText(0, "(801) 555-012345")
        // A '+' after the start is not data, so the bound value must lose it just as the shown text does.
        phone.value = "801+5550123"
        awaitText(0, "(801) 555-0123")
        awaitValue(phone, "8015550123")
    }

    @Test
    fun dateAndTimeFieldsParseWhatIsTyped() = runKiteUiTest {
        val date = Signal<LocalDate?>(null)
        val time = Signal<LocalTime?>(null)
        val dateTime = Signal<LocalDateTime?>(null)
        showKiteUi {
            col {
                fieldTheme.localDateField { content bind date }
                fieldTheme.localTimeField { content bind time }
                fieldTheme.localDateTimeField { content bind dateTime }
            }
        }
        field(0).performTextInput("202406")
        waitForIdle()
        // A partial date stays as typed, and is no date yet.
        field(0).assertTextEquals("2024-06")
        assertEquals(null, date.value)
        field(0).performTextInput("01")
        awaitValue(date, LocalDate(2024, 6, 1))
        field(0).performTextClearance()
        field(0).performTextInput("20241399")
        awaitValue(date, null)
        field(0).assertTextEquals("2024-13-99")

        field(1).performTextInput("0830")
        awaitValue(time, LocalTime(8, 30))
        field(1).assertTextEquals("08:30")

        field(2).performTextInput("202406011745")
        awaitValue(dateTime, LocalDateTime(2024, 6, 1, 17, 45))
        field(2).assertTextEquals("2024-06-01 17:45")

        date.value = LocalDate(1999, 12, 31)
        time.value = LocalTime(23, 5, 59)
        dateTime.value = null
        awaitText(0, "1999-12-31")
        awaitText(1, "23:05")
        awaitText(2, "")
    }

    @Test
    fun dateFieldsPickFromACalendar() = runKiteUiTest {
        val date = Signal<LocalDate?>(LocalDate(2024, 6, 1))
        val dateTime = Signal<LocalDateTime?>(LocalDateTime(2024, 6, 1, 17, 45))
        showKiteUi {
            frame {
            context.overlayFrame = this
            col {
                fieldTheme.localDateField {
                    range = LocalDate(2024, 1, 1)..LocalDate(2024, 7, 10)
                    content bind date
                }
                fieldTheme.localDateTimeField { content bind dateTime }
                text("Elsewhere")
            }
            }
        }
        onAllNodesWithContentDescription("Pick a date")[0].performClick()
        waitForIdle()
        onNodeWithText("June 2024").assertExists()
        saveScreenshot(onRoot().captureToImage(), "date-picker-open")
        onNodeWithContentDescription("Next month").performClick()
        waitForIdle()
        onNodeWithText("July 2024").assertExists()
        // Days past the range can't be picked.
        onNodeWithText("11").assertIsNotEnabled()
        onNodeWithText("4").performClick()
        awaitValue(date, LocalDate(2024, 7, 4))
        awaitText(0, "2024-07-04")
        onNodeWithText("July 2024").assertDoesNotExist()

        // Picking a day keeps the time, and the picker stays open for the time to be typed.
        onAllNodesWithContentDescription("Pick a date")[1].performClick()
        waitForIdle()
        onNodeWithText("20").performClick()
        awaitValue(dateTime, LocalDateTime(2024, 6, 20, 17, 45))
        field(2).performTextClearance()
        field(2).performTextInput("0915")
        awaitValue(dateTime, LocalDateTime(2024, 6, 20, 9, 15))
        onNodeWithText("Elsewhere").performClick()
        waitForIdle()
        onNodeWithText("June 2024").assertDoesNotExist()
        awaitText(1, "2024-06-20 09:15")
    }

    // Like the web's text-transform: fields, hints and selects show their text in capitals, and a field's value
    // keeps what was typed.
    @Test
    fun allCapsShowsCapitalsWithoutChangingValues() = runKiteUiTest {
        val name = Signal("")
        val fruit = Signal("Banana")
        showKiteUi {
            col {
                allCaps.fieldTheme.textInput { hint = "Your name"; content bind name }
                allCaps.fieldTheme.textArea { hint = "Notes" }
                allCaps.fieldTheme.numberInput { hint = "Amount" }
                allCaps.fieldTheme.select { bind(fruit, Constant(listOf("Apple", "Banana"))) { it } }
            }
        }
        onNodeWithText("YOUR NAME", useUnmergedTree = true).assertExists()
        onNodeWithText("NOTES", useUnmergedTree = true).assertExists()
        onNodeWithText("AMOUNT", useUnmergedTree = true).assertExists()
        onNodeWithText("BANANA").performClick()
        waitForIdle()
        // The list is styled by the select's surroundings, like other popovers.
        onNodeWithText("Apple").performClick()
        awaitValue(fruit, "Apple")
        onNodeWithText("APPLE").assertExists()

        field(0).performTextInput("ada")
        awaitValue(name, "ada")
        field(0).assertTextEquals("ADA")
    }

    @Test
    fun selectOpensAListAndChooses() = runKiteUiTest {
        val fruit = Signal("Banana")
        lateinit var element: Select
        showKiteUi {
            col {
                element = fieldTheme.select { bind(fruit, Constant(listOf("Apple", "Banana", "Cherry"))) { it } }
                text("Below")
            }
        }
        onNodeWithText("Banana").performClick()
        waitForIdle()
        saveScreenshot(onAllNodes(isPopup())[0].captureToImage(), "select-open")
        onNodeWithText("Cherry").performClick()
        awaitValue(fruit, "Cherry")
        onAllNodes(isPopup()).assertCountEquals(0)
        fruit.value = "Apple"
        waitUntil("select shows Apple", 2_000) { onAllNodesWithText("Apple").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Apple").performClick()
        waitForIdle()
        onAllNodes(isPopup()).assertCountEquals(1)
        onNodeWithText("Below").performClick()
        waitForIdle()
        onAllNodes(isPopup()).assertCountEquals(0)
        val select = onNode(hasText("Apple") and !hasAnyAncestor(isPopup()))
        select.performClick()
        waitForIdle()
        select.performClick()
        waitForIdle()
        onAllNodes(isPopup()).assertCountEquals(0)

        assertEquals("Apple", element.driverValue)
        runBlocking { element.driverActions.getValue("setValue")(listOf("Cherry")) }
        awaitValue(fruit, "Cherry")
    }

    @Test
    fun autoCompleteSuggestsAndChooses() = runKiteUiTest {
        val fruit = Signal("")
        showKiteUi {
            col {
                fieldTheme.autoCompleteTextField {
                    suggestions = listOf("Apple", "Grape", "Cherry")
                    content bind fruit
                }
            }
        }
        field(0).performTextInput("ap")
        waitForIdle()
        onNodeWithText("Apple").assertExists()
        onNodeWithText("Grape").assertExists()
        onNodeWithText("Cherry").assertDoesNotExist()
        saveScreenshot(onAllNodes(isPopup())[0].captureToImage(), "autocomplete-open")
        onNodeWithText("Grape").performClick()
        awaitValue(fruit, "Grape")
        field(0).assertTextEquals("Grape")
        field(0).assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange(5)))
        onAllNodes(isPopup()).assertCountEquals(0)
    }

    @Test
    fun autoCompleteAnswersTheKeyboard() = runKiteUiTest {
        val fruit = Signal("")
        showKiteUi {
            fieldTheme.autoCompleteTextField {
                suggestions = listOf("Apple", "Grape", "Cherry")
                content bind fruit
            }
        }
        field(0).performTextInput("e")
        waitForIdle()
        field(0).performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionDown); pressKey(Key.Enter) }
        awaitValue(fruit, "Grape")
        field(0).assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange(5)))
        onAllNodes(isPopup()).assertCountEquals(0)
        field(0).performTextInput("x")
        field(0).performTextClearance()
        waitForIdle()
        onAllNodes(isPopup()).assertCountEquals(1)
        field(0).performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        onAllNodes(isPopup()).assertCountEquals(0)
    }

    @Test
    fun selectAnswersTheKeyboard() = runKiteUiTest {
        val fruit = Signal("Apple")
        showKiteUi {
            fieldTheme.select { bind(fruit, Constant(listOf("Apple", "Banana", "Cherry"))) { it } }
        }
        onNodeWithText("Apple").performClick()
        waitForIdle()
        // The list starts at the selected option, as a native <select> does.
        onNode(isFocused() and hasAnyAncestor(isPopup())).performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionDown); pressKey(Key.DirectionUp); pressKey(Key.Enter) }
        awaitValue(fruit, "Banana")
        onAllNodes(isPopup()).assertCountEquals(0)
        onNodeWithText("Banana").performClick()
        waitForIdle()
        onNode(isFocused() and hasAnyAncestor(isPopup())).performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        onAllNodes(isPopup()).assertCountEquals(0)
        assertEquals("Banana", fruit.value)
    }

    @Test
    fun formScreenshot() = runKiteUiTest {
        val root = showKiteUi {
            col {
                text("Inputs")
                fieldTheme.textArea { hint = "Notes" }
                fieldTheme.numberInput { content.value = 1234.5 }
                fieldTheme.phoneNumberInput { hint = "Phone" }
                fieldTheme.localDateField { content.value = LocalDate(2024, 6, 1) }
                fieldTheme.localTimeField { }
                fieldTheme.localDateTimeField { }
                fieldTheme.select { bind(Signal("Banana"), Constant(listOf("Apple", "Banana"))) { it } }
                row { fieldTheme.select { bind(Signal("Short"), Constant(listOf("Short", "A much longer option"))) { it } } }
                fieldTheme.autoCompleteTextField { hint = "Fruit" }
            }
        }
        awaitText(1, "1,234.5")
        saveScreenshot(root, "inputs")
    }
}
