package com.lightningkite.kiteui

import com.lightningkite.kiteui.testing.uiTest
import com.lightningkite.kiteui.views.direct.*
import com.lightningkite.kiteui.views.l2.field
import com.lightningkite.kiteui.views.l2.submitAttempted
import com.lightningkite.reactive.core.Signal
import com.lightningkite.reactive.lensing.validation.validate
import kotlin.test.Test
import kotlin.test.assertFalse

class FieldValidationTest {
    private val name = Signal("Much too long")
    private val validatedName = name.validate { if (it.length > 5) "Too long" else null }

    @Test
    fun issuesShowAfterASubmitAttemptAndGoWhenFixed() {
        lateinit var submitAttempted: Signal<Boolean>
        uiTest(content = {
            col {
                submitAttempted = context.submitAttempted
                field("Name", validate = validatedName) { textInput { content bind validatedName } }
            }
        }) {
            waitForText("Much too long")
            assertFalse(snapshot().contains("Too long"), snapshot())
            submitAttempted.value = true
            waitForText("Too long")
            name.value = "Ann"
            waitFor(description = "the issue to go") { !snapshot().contains("Too long") }
        }
    }

    @Test
    fun theUnlabeledFieldShowsIssuesTheSameWay() {
        lateinit var submitAttempted: Signal<Boolean>
        uiTest(content = {
            col {
                submitAttempted = context.submitAttempted
                field(validate = validatedName) { textInput { content bind validatedName } }
            }
        }) {
            waitForText("Much too long")
            assertFalse(snapshot().contains("Too long"), snapshot())
            submitAttempted.value = true
            waitForText("Too long")
        }
    }

    @Test
    fun aSubmitAttemptOnOneFormDoesNotShowAnothersIssues() {
        val other = Signal("Also much too long")
        val validatedOther = other.validate { if (it.length > 5) "Other too long" else null }
        lateinit var submitAttempted: Signal<Boolean>
        uiTest(content = {
            col {
                col {
                    submitAttempted = context.submitAttempted
                    field("Name", validate = validatedName) { textInput { content bind validatedName } }
                }
                col {
                    field("Other", validate = validatedOther) { textInput { content bind validatedOther } }
                }
            }
        }) {
            waitForText("Also much too long")
            submitAttempted.value = true
            waitForText("Too long")
            assertFalse(snapshot().contains("Other too long"), snapshot())
        }
    }
}
