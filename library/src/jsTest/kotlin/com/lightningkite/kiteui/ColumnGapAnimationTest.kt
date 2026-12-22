@file:OptIn(DelicateCoroutinesApi::class)

package com.lightningkite.kiteui

import com.lightningkite.kiteui.models.Theme
import com.lightningkite.kiteui.models.rem
import com.lightningkite.kiteui.views.direct.RowOrCol
import com.lightningkite.kiteui.views.direct.col
import com.lightningkite.kiteui.views.direct.colOf
import com.lightningkite.kiteui.views.direct.shownWhen
import com.lightningkite.kiteui.views.direct.text
import com.lightningkite.kiteui.views.hidden
import com.lightningkite.kiteui.views.marginBottom
import com.lightningkite.kiteui.views.native
import com.lightningkite.reactive.context.invoke
import com.lightningkite.reactive.core.Signal
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.promise
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds

// Showing, hiding, adding and removing children while earlier ones still animate must end with the margins of a column
// built in its final state.
class ColumnGapAnimationTest {
    private val theme = Theme(id = "unitTest", gap = 1.rem, transitionDuration = 80.milliseconds)

    private fun RowOrCol.margins() =
        children.map { (if (it.native.attributes.hidden == true) "hidden " else "shown ") + it.native.style.marginBottom }

    @Test
    fun shownWhen() = GlobalScope.promise {
        val columns = List(12) { seed ->
            val random = Random(seed)
            val shown = List(6) { Signal(random.nextBoolean()) }
            lateinit var column: RowOrCol
            root(theme) {
                column = col { for (one in shown) shownWhen { one() }.text("child") }
            }
            GlobalScope.launch {
                repeat(30) {
                    delay(random.nextLong(60))
                    repeat(random.nextInt(1, 4)) { shown.random(random).let { it.value = !it.value } }
                }
            }
            shown to column
        }
        delay(3000)
        for ((seed, pair) in columns.withIndex()) {
            val (shown, column) = pair
            val last = shown.indexOfLast { it.value }
            val expected = shown.mapIndexed { index, one ->
                (if (one.value) "shown " else "hidden ") + if (index == last) "0px" else "1rem"
            }
            assertEquals(expected, column.margins(), "Seed $seed")
        }
    }

    @Test
    fun keyedList() = GlobalScope.promise {
        val columns = List(12) { seed ->
            val random = Random(seed)
            val items = Signal(List(4) { it })
            lateinit var column: RowOrCol
            root(theme) {
                column = colOf(items, id = { it }) { item -> text { ::content { "item ${item()}" } } }
            }
            GlobalScope.launch {
                repeat(30) {
                    delay(random.nextLong(60))
                    items.value = when (random.nextInt(4)) {
                        0 -> items.value.shuffled(random)
                        1 -> items.value.filter { random.nextInt(3) > 0 }
                        else -> (items.value + random.nextInt(100)).distinct().sortedBy { it * 7 % 10 }
                    }
                }
            }
            items to column
        }
        delay(3000)
        for ((seed, pair) in columns.withIndex()) {
            val (items, column) = pair
            val expected = List(items.value.size) { index -> if (index == items.value.lastIndex) "shown 0px" else "shown 1rem" }
            assertEquals(expected, column.margins(), "Seed $seed")
        }
    }
}
