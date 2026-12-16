package com.lightningkite.kiteui.views.direct

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.lightningkite.kiteui.models.*
import com.lightningkite.kiteui.views.ElementWriter
import com.lightningkite.kiteui.views.centered
import com.lightningkite.kiteui.views.compact
import com.lightningkite.kiteui.views.expanding
import com.lightningkite.kiteui.views.dynamicThemed
import com.lightningkite.kiteui.views.toCompose
import com.lightningkite.reactive.context.invoke
import com.lightningkite.reactive.core.MutableReactive
import com.lightningkite.reactive.core.Signal
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlinx.datetime.yearMonth
import kotlin.time.Clock

/**
 * Lays out a date field's text ([content]) with a calendar icon at its end, which runs [onPick] when clicked.
 * Like [SingleLineDecoration], it centers the text vertically, and keeps the icon at the end when the field is stretched.
 */
@Composable
internal fun PickerDecoration(theme: Theme, enabled: Boolean, onPick: () -> Unit, content: @Composable () -> Unit) {
    // Min constraints pass through so that, when the field is stretched, the icon sits at its end.
    Box(propagateMinConstraints = true) {
        Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f, fill = false)) { SingleLineDecoration(theme.font, content) }
            val path = remember { PathParser().parsePathString(calendarPath).toPath() }
            val color = theme.icon.closestColor().toCompose()
            val side = (theme.font.size * theme.font.lineSpacingMultiplier.toFloat()).toDp()
            Spacer(
                Modifier
                    .padding(start = theme.gap.toDp())
                    .size(side)
                    .semantics { contentDescription = "Pick a date" }
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(enabled = enabled, onClick = onPick)
                    .drawBehind {
                        withTransform({
                            scale(size.width / 960f, size.height / 960f, pivot = Offset.Zero)
                            translate(0f, 960f)
                        }) { drawPath(path, color) }
                    }
            )
        }
    }
}

// Material's calendar_today, in a 960-unit box from y = -960.
private const val calendarPath =
    "M200-80q-33 0-56.5-23.5T120-160v-560q0-33 23.5-56.5T200-800h40v-80h80v80h320v-80h80v80h40q33 0 56.5 23.5T840-720v560q0 33-23.5 56.5T760-80H200Zm0-80h560v-400H200v400Zm0-480h560v-80H200v80Zm0 0v-80 80Z"

/**
 * Adds a month of days, starting at [selected]'s month or this month, with buttons to the months before and after.
 * Clicking a day sets [selected] to it and then calls [picked]; days outside [range] are disabled.
 */
internal fun ElementWriter.calendar(selected: MutableReactive<LocalDate?>, range: ClosedRange<LocalDate>?, picked: () -> Unit) = col {
    val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
    val start = selected.state.raw ?: range?.let { today.coerceIn(it.start, it.endInclusive) } ?: today
    val month = Signal(LocalDate(start.year, start.month, 1))
    row {
        compact.button {
            icon(Icon.chevronLeft, "Previous month")
            onClick(frequencyCap = null) { month.value = month.value.minus(DatePeriod(months = 1)) }
        }
        centered.expanding.text {
            align = Align.Center
            ::content { month().let { "${monthNames[it.month.ordinal]} ${it.year}" } }
        }
        compact.button {
            icon(Icon.chevronRight, "Next month")
            onClick(frequencyCap = null) { month.value = month.value.plus(DatePeriod(months = 1)) }
        }
    }
    row {
        for (name in dayNames) centered.sizeConstraints(width = cellWidth).subtext(name, align = Align.Center)
    }
    swapping(transition = { ScreenTransition.None }, current = { month() }) { first ->
        col {
            // Weeks start on Sunday, as the web's date input does in the US.
            val blanks = List(first.dayOfWeek.isoDayNumber % 7) { null }
            val days = List(first.yearMonth.numberOfDays) { first.plus(DatePeriod(days = it)) }
            for (week in (blanks + days).chunked(7)) row {
                for (day in week) {
                    if (day == null) sizeConstraints(width = cellWidth).space()
                    else sizeConstraints(width = cellWidth).dayButton(day, selected, range, picked)
                }
            }
        }
    }
}

private fun ElementWriter.CanAddTheme.dayButton(day: LocalDate, selected: MutableReactive<LocalDate?>, range: ClosedRange<LocalDate>?, picked: () -> Unit) {
    dynamicThemed { if (selected() == day) ImportantSemantic else null }.compact.button {
        enabled = range == null || day in range
        centered.text(day.day.toString())
        onClick(frequencyCap = null) {
            selected.set(day)
            picked()
        }
    }
}

private val cellWidth = 2.25.rem

private val dayNames = listOf("Su", "Mo", "Tu", "We", "Th", "Fr", "Sa")

private val monthNames = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)
