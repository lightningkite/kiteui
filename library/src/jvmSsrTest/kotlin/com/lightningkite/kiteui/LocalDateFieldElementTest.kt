package com.lightningkite.kiteui

import com.lightningkite.kiteui.testing.uiTest
import com.lightningkite.kiteui.views.*
import com.lightningkite.kiteui.views.direct.*
import com.lightningkite.reactive.core.Signal
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

class LocalDateFieldElementTest {

    @Test
    fun dateSetValueUpdatesBinding() = uiTest(
        content = {
            col {
                val model = Signal<LocalDate?>(null)
                localDateField {
                    debugName = "field"
                    content bind model
                }
                text {
                    debugName = "echo"
                    ::content { "echo:${model()}" }
                }
            }
        }
    ) {
        setValue("field", "2024-06-01")
        assertValue("echo", "echo:2024-06-01")
    }

    @Test
    fun timeSetValueUpdatesBinding() = uiTest(
        content = {
            col {
                val model = Signal<LocalTime?>(null)
                localTimeField {
                    debugName = "field"
                    content bind model
                }
                text {
                    debugName = "echo"
                    ::content { "echo:${model()}" }
                }
            }
        }
    ) {
        setValue("field", "08:30")
        assertValue("echo", "echo:08:30")
    }

    @Test
    fun dateTimeSetValueUpdatesBinding() = uiTest(
        content = {
            col {
                val model = Signal<LocalDateTime?>(null)
                localDateTimeField {
                    debugName = "field"
                    content bind model
                }
                text {
                    debugName = "echo"
                    ::content { "echo:${model()}" }
                }
            }
        }
    ) {
        setValue("field", "2024-06-01T08:30")
        assertValue("echo", "echo:2024-06-01T08:30")
    }

    @Test
    fun dateTimeRangeSetsMinAndMax() {
        lateinit var field: LocalDateTimeField
        uiTest(
            content = {
                localDateTimeField {
                    field = this
                    range = LocalDateTime.parse("2024-06-01T08:30")..LocalDateTime.parse("2024-06-30T17:00")
                }
            }
        ) {
            assertEquals("2024-06-01T08:30", field.native.attributes.minString)
            assertEquals("2024-06-30T17:00", field.native.attributes.maxString)
        }
    }
}
