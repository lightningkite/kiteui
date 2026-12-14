package com.lightningkite.kiteui.views.direct

import com.lightningkite.kiteui.models.PopoverPreferredDirection
import com.lightningkite.kiteui.models.TextFormat
import com.lightningkite.kiteui.views.fieldTheme
import com.lightningkite.reactive.lensing.lens
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock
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
import kotlinx.datetime.LocalDateTime

// Typed as yyyy-mm-dd hh:mm (24-hour), or picked from a calendar and time field opened by the icon at the field's end;
// like the web's datetime-local input, content stays null until the text is a whole, valid date and time.
// TODO: Compose backend: hour and minute columns in the picker, as in the web's, rather than a typed time.
public actual class LocalDateTimeField actual constructor(context: ElementContext) : NativeElementWithAction(context) {
    override val driverValue: String? get() = localDateTimeDriverValue()
    override val driverActions: AiDriver.Actions get() = super.driverActions + localDateTimeDriverActions()

    public actual val content: MutableReactiveValue<LocalDateTime?> = Signal(null)
    // As on the web, typed values aren't held to the range.
    public actual var range: ClosedRange<LocalDateTime>? = null

    private var field by mutableStateOf(TextFieldValue(""))
    private val picker = AnchoredPopover(source = this, anchor = this)

    // The picker stays open while the time is typed, so picking a day doesn't close it.
    private fun openPicker() {
        // The popover's builder is a DSL scope of its own, so it can't reach this element's members.
        val content = this.content
        val range = this.range
        picker.open(PopoverPreferredDirection.belowLeft) {
            col {
                val days = range?.let { it.start.date..it.endInclusive.date }
                val date = content.lens(
                    get = { it?.date },
                    modify = { old, day -> if (day == null) old else LocalDateTime(day, old?.time ?: LocalTime(0, 0)) },
                )
                calendar(date, days) {}
                fieldTheme.localTimeField {
                    this.content bind content.lens(
                        get = { it?.time },
                        // A partly typed time is null, which leaves the value as it was.
                        modify = { old, time -> if (time == null) old else LocalDateTime(old?.date ?: today(), time) },
                    )
                }
            }
        }
        picker.block()
    }

    private fun parse(text: String): LocalDateTime? =
        if (text.length == 16) try { LocalDateTime.parse(text.replace(' ', 'T')) } catch (e: IllegalArgumentException) { null } else null

    init {
        reactive {
            val dateTime = content()
            // Partly typed text parses to null too; leave it alone while that null comes back around.
            // Seconds are dropped, as the web's datetime-local input does.
            if (dateTime != parse(field.text)) field = (dateTime?.toString()?.take(16)?.replace('T', ' ') ?: "").let { TextFieldValue(it, TextRange(it.length)) }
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
                field = if (typed.text == field.text) typed else typed.reformatted(dateTimeFormat)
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
            keyboardActions = KeyboardActions(onDone = { action?.startAction(this@LocalDateTimeField) }),
            decorationBox = { inner ->
                PickerDecoration(theme, enabled && takesInput, ::openPicker) {
                    if (field.text.isEmpty()) BasicText(theme.font.cased("yyyy-mm-dd hh:mm"), style = style.copy(color = theme.hintColor))
                    inner()
                }
            },
        )
    }
}

private val dateTimeFormat = TextFormat(Char::isDigit) { digits ->
    buildString {
        digits.take(12).forEachIndexed { i, digit ->
            when (i) {
                4, 6 -> append('-')
                8 -> append(' ')
                10 -> append(':')
            }
            append(digit)
        }
    }
}

private fun today() = Clock.System.todayIn(TimeZone.currentSystemDefault())
