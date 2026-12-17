package com.lightningkite.kiteui.views.direct

import com.lightningkite.kiteui.models.PopoverPreferredDirection
import com.lightningkite.kiteui.models.TextFormat
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.lightningkite.kiteui.views.AiDriver
import com.lightningkite.kiteui.views.ElementContext
import com.lightningkite.kiteui.views.NativeElementWithAction
import com.lightningkite.kiteui.views.hintColor
import com.lightningkite.kiteui.views.toCompose
import com.lightningkite.kiteui.views.toTextStyle
import com.lightningkite.kiteui.views.cased
import com.lightningkite.kiteui.views.casing
import com.lightningkite.reactive.context.invoke
import com.lightningkite.reactive.context.reactive
import com.lightningkite.reactive.core.MutableReactiveValue
import com.lightningkite.reactive.core.Signal
import kotlinx.datetime.LocalDate

// Typed as yyyy-mm-dd, or picked from a calendar opened by the icon at the field's end; like the web's date input,
// content stays null until the text is a whole, valid date.
// TODO: Compose backend: arrow keys moving the calendar's day, as in the web's picker.
public actual class LocalDateField actual constructor(context: ElementContext) : NativeElementWithAction(context) {
    override val driverValue: String? get() = localDateDriverValue()
    override val driverActions: AiDriver.Actions get() = super.driverActions + localDateDriverActions()

    public actual val content: MutableReactiveValue<LocalDate?> = Signal(null)
    // As on the web, typed dates aren't held to the range.
    public actual var range: ClosedRange<LocalDate>? = null

    private var field by mutableStateOf(TextFieldValue(""))
    private val picker = AnchoredPopover(source = this, anchor = this)

    private fun openPicker() {
        // The popover's builder is a DSL scope of its own, so it can't reach this element's members.
        val content = this.content
        val range = this.range
        picker.open(PopoverPreferredDirection.belowLeft) {
            calendar(content, range) { this@LocalDateField.picker.close() }
        }
        picker.block()
    }

    private fun parse(text: String): LocalDate? =
        if (text.length == 10) try { LocalDate.parse(text) } catch (e: IllegalArgumentException) { null } else null

    init {
        reactive {
            val date = content()
            // Partly typed text parses to null too; leave it alone while that null comes back around.
            if (date != parse(field.text)) field = (date?.toString() ?: "").let { TextFieldValue(it, TextRange(it.length)) }
        }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val theme = currentTheme.theme
        val color = theme.foreground.closestColor()
        val style = theme.font.toTextStyle(color.toCompose()).forSingleLineField()
        BasicTextField(
            value = field,
            onValueChange = { typed ->
                field = if (typed.text == field.text) typed else typed.reformatted(dateFormat)
                content.value = parse(field.text)
            },
            modifier = modifier,
            enabled = enabled && takesInput,
            singleLine = true,
            textStyle = style,
            visualTransformation = theme.font.casing,
            cursorBrush = SolidColor(color.toCompose()),
            interactionSource = interactions.source,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = if (action != null) ImeAction.Done else ImeAction.Default),
            keyboardActions = KeyboardActions(onDone = { action?.startAction(this@LocalDateField) }),
            decorationBox = { inner ->
                PickerDecoration(theme, enabled && takesInput, ::openPicker) {
                    if (field.text.isEmpty()) BasicText(theme.font.cased("yyyy-mm-dd"), style = style.copy(color = theme.hintColor))
                    inner()
                }
            },
        )
    }
}

private val dateFormat = TextFormat(Char::isDigit) { digits ->
    buildString {
        digits.take(8).forEachIndexed { i, digit ->
            if (i == 4 || i == 6) append('-')
            append(digit)
        }
    }
}
