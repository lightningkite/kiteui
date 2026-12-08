@file:OptIn(ExperimentalKiteUi::class)

package com.lightningkite.mppexampleapp.internal

import com.lightningkite.kiteui.ExperimentalKiteUi
import com.lightningkite.kiteui.Routable
import com.lightningkite.kiteui.models.*
import com.lightningkite.kiteui.navigation.Page
import com.lightningkite.kiteui.views.*
import com.lightningkite.kiteui.views.direct.*
import com.lightningkite.kiteui.views.l2.*
import com.lightningkite.reactive.context.invoke
import com.lightningkite.reactive.core.Constant

private data class Employee(val id: Int, val name: String, val email: String, val role: String, val hours: List<Int>)

private val employees = List(200) { index ->
    Employee(
        id = index,
        name = "Employee ${index + 1}",
        email = "employee${index + 1}@example.com",
        role = listOf("Engineer", "Designer", "Manager")[index % 3],
        hours = List(7) { day -> (index + day) % 9 },
    )
}

private val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

@Routable("table")
object TablePage : Page {
    override fun ElementWriter.CanAddTheme.render(): Unit = run {
        scrolling.col {
            h1 { content = "Table" }

            h2 { content = "table" }
            table(
                Constant(employees.take(4)),
                TableColumn.text({ "Name" }, footer = { "Total" }) { it.name },
                TableColumn.text({ "Email" }, weight = 1.5f) { it.email },
                TableColumn.text({ "Role" }, 8.rem) { it.role },
                TableColumn.text({ "Hours" }, 6.rem, align = Align.End, footer = { employees.take(4).sumOf { it.hours.sum() }.toString() }) {
                    it.hours.sum().toString()
                },
                TableColumn.custom({ "" }, 6.rem) {
                    button {
                        text("Edit")
                        onClick {}
                    }
                },
                rowTheme = { if (it.role == "Manager") ImportantSemantic else ThemeDerivation.None },
            )

            h2 { content = "tableWindowed, fixed columns wider than the screen" }
            sizeConstraints(height = 20.rem).tableWindowed(
                Constant(employees),
                id = { it.id },
                TableColumn.text({ "Name" }, 14.rem, footer = { "Total" }) { it.name },
                TableColumn.text({ "Email" }, 20.rem) { it.email },
                TableColumn.text({ "Role" }, 14.rem) { it.role },
                TableColumn.text({ "Id" }, 14.rem, align = Align.End) { it.id.toString() },
                TableColumn.text({ "Weekly hours" }, 14.rem, align = Align.End, footer = { employees.sumOf { it.hours.sum() }.toString() }) {
                    it.hours.sum().toString()
                },
            )

            h2 { content = "tableWithSticky" }
            tableWithSticky(
                Constant(employees.take(4)),
                stickyColumns = Constant(listOf(TableColumn.text({ "Name" }, 12.rem, footer = { "Total" }) { it.name })),
                columns = Constant(days.mapIndexed { day, label ->
                    TableColumn.text<Employee>({ label }, 6.rem, align = Align.End, footer = { employees.take(4).sumOf { it.hours[day] }.toString() }) {
                        it.hours[day].toString()
                    }
                }),
                rowHeight = 3.rem,
            )
        }
    }
}
