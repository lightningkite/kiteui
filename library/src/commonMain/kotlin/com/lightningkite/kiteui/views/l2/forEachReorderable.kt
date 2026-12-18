package com.lightningkite.kiteui.views.l2

import com.lightningkite.kiteui.ExperimentalKiteUi
import com.lightningkite.kiteui.Log
import com.lightningkite.kiteui.exceptions.ExceptionHandler
import com.lightningkite.kiteui.models.*
import com.lightningkite.kiteui.models.DropTargetDelegate
import com.lightningkite.kiteui.views.*
import com.lightningkite.kiteui.views.direct.LinearLayoutElement
import com.lightningkite.kiteui.views.direct.col
import com.lightningkite.kiteui.views.direct.separator
import com.lightningkite.reactive.context.invoke
import com.lightningkite.reactive.context.reactive
import com.lightningkite.reactive.core.Reactive
import com.lightningkite.reactive.core.Signal
import com.lightningkite.reactive.core.remember
import com.lightningkite.reactive.lensing.lens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch


public class DragDropReordering(
    private val scope: CoroutineScope,
    public val mimeType: String = "application/kiteui-index",
    public val reorder: suspend (Move) -> Unit
) {
    public object HalfGap : Semantic("halfgap") {
        override fun default(theme: Theme): ThemeAndBack = theme.withoutBack(
            cascading = false,
            gap = theme.gap / 2,
        )
    }

    // The index is in the type, not only the value: browsers hide a drag's values until the drop, but not its
    //  types, and dragging over a row needs the index to show where the row would land.
    public fun encode(index: Int): DragData = DragData("Source Index", "$mimeType;index=$index", index.toString())
    public fun decode(data: DragData): Int? =
        data.typeToData.keys.firstNotNullOfOrNull { it.removePrefix("$mimeType;index=").takeIf { i -> i != it }?.toIntOrNull() }

    public data class Move(val start: Int, val end: Int) {
        public fun <T> reorder(list: List<T>): List<T> =
            if (start == end) list
            else list
                .toMutableList()
                .apply { add(end, removeAt(start)) }
                .toList()
    }

    public val willMove: Signal<Move?> = Signal<Move?>(null)

    // The row the pointer is over: on the web, the next row's enter comes before this one's exit.
    private var aimedBy: Delegate? = null

    public inner class Delegate(public val index: Reactive<Int>) : DropTargetDelegate {
        /** Returns the move a drop at [event] makes: to the gap above or below this row, whichever is closer. */
        private fun moveFor(event: DragEvent): Move? {
            val source = decode(event.data) ?: return null
            val target = index.state.handle(
                success = { it },
                exception = { Log.warn("forEachReorderable: exception reading drop target index"); null },
                notReady = { Log.warn("forEachReorderable: drop target index not ready"); null }
            ) ?: return null
            val gap = if (event.yInView > event.viewHeight / 2) target + 1 else target
            // The gaps on either side of the dragged row are where it already is.
            return Move(source, if (gap > source) gap - 1 else gap)
        }

        override fun enter(event: DragEvent): Boolean = over(event)

        override fun over(event: DragEvent): Boolean {
            willMove.value = moveFor(event) ?: return false
            aimedBy = this
            return true
        }

        // Off the rows, a drop goes nowhere, so the line shouldn't say otherwise.
        override fun exit(event: DragEvent): Boolean {
            if (aimedBy === this) {
                willMove.value = null
                aimedBy = null
            }
            return true
        }

        override fun end(event: DragEvent): Boolean {
            willMove.value = null
            return true
        }

        override fun drop(event: DragEvent): Boolean {
            val move = moveFor(event) ?: return false
            willMove.value = null
            scope.launch { reorder(move) }
            return true
        }
    }
}

@PublishedApi
internal fun <T> ContainerElement.renderReorderableList(
    items: Reactive<List<T>>,
    reorder: suspend (DragDropReordering.Move) -> Unit,
    separator: ViewWriter.(Reactive<T>) -> Unit = { separator() },
    dataTransform: (DragData) -> DragData = { it },
    render: ViewWriter.(Reactive<T>) -> Unit
) {
    val handler = DragDropReordering(this, reorder = reorder)

    (this@renderReorderableList as? LinearLayoutElement)?.gap = 0.px

    renderList(
        remember { items().mapIndexed { idx, it -> IndexedValue(idx, it) } },
        placeholders = 5,
        beforeModifier = { this }
    ) { indexed ->
        val item = indexed.lens { it.value }
        val idx = indexed.lens { it.index }
        col {
            @OptIn(ExperimentalKiteUi::class)
            themeBase = NativeElementCommonCode.GetBaseTheme.fromParentNonCascading

            themeChoice += DragDropReordering.HalfGap
            dropTargetDelegate = handler.Delegate(idx)

            // Drop indicators use `visible`, not `shown`, on purpose: `visible` keeps the
            // separator's space reserved at all times, so revealing an indicator mid-drag only
            // repaints. Using `shown` would insert and remove the separator from layout, shifting
            // every following item each time the hovered drop target changes - the list would
            // jitter under the pointer during the drag, which is exactly when stability matters.
            beforeSetup {
                ::visible shown@{
                    val move = handler.willMove() ?: return@shown false
                    val i = idx()
                    move.end == i && move.start > i
                }
            }.separator(item)

            beforeSetup {
                ::dragData { dataTransform(handler.encode(idx())) }
            }.render(item)

            beforeSetup {
                ::visible shown@{
                    val move = handler.willMove() ?: return@shown false
                    val i = idx()
                    move.end == i && move.start < i
                }
            }.separator(item)
        }
    }
}

public inline fun <T, C : ContainerElement> ElementWriter.renderReorderableListIn(
    container: ElementWriter.(C.() -> Unit) -> C,
    items: Reactive<List<T>>,
    noinline reorder: suspend (DragDropReordering.Move) -> Unit,
    noinline separator: ViewWriter.(Reactive<T>) -> Unit = { separator() },
    noinline dataTransform: (DragData) -> DragData = { it },
    noinline render: ViewWriter.(Reactive<T>) -> Unit
): C {
    var setupCalled = false
    val result = container {
        setupCalled = true
        renderReorderableList(items, reorder, separator, dataTransform, render)
    }
    if (!setupCalled) context.handleException(
        Exception("renderListIn: container lambda did not call the setup lambda. Use a DSL function reference like ElementWriter::col or ElementWriter::row, or ensure your custom lambda invokes the passed setup function, e.g., { setup -> col { setup() } }"),
        ExceptionHandler.Metadata(
            source = result,
            process = null,
            foregroundProcess = null,
            context = mapOf(
                "container type" to result::class.toString(),
                "items" to (items.state.getOrNull()?.toString() ?: "NotReady"),
            )
        )
    )
    return result
}

@Deprecated("Use renderReorderableListIn")
public fun <T> ContainerElement.forEachReorderable(
    items: Reactive<List<T>>,
    reorder: suspend (DragDropReordering.Move) -> Unit,
    separator: ViewWriter.(Reactive<T>) -> Unit = { separator() },
    dataTransform: (DragData) -> DragData = { it },
    render: ViewWriter.(Reactive<T>) -> Unit
): Unit = renderReorderableList(items, reorder, separator, dataTransform, render)

public class RecyclerReorderable<T, ID>(
    public val wraps: RecyclerViewRendererSet<T, ID>,
    public val view: Recycler2,
    public val separator: ViewWriter.(Reactive<T>) -> Unit = { separator() },
    reorder: suspend (DragDropReordering.Move) -> Unit
) : RecyclerViewRendererSet<T, ID> {
    public val handler: DragDropReordering = DragDropReordering(view, reorder = reorder)

    override fun id(item: T): ID = wraps.id(item)

    init {
        view.gap = 0.px
    }

    public inner class ReorderWrapper(
        public val renderer: RecyclerViewRenderer<T>
    ) : RecyclerViewRenderer<T> {
        @OptIn(ExperimentalKiteUi::class)
        override fun render(viewWriter: ViewWriter, data: Reactive<T>, index: Reactive<Int>): Unit = with(viewWriter) {
            col {
                themeBase = NativeElementCommonCode.GetBaseTheme.fromParentNonCascading

                themeChoice += DragDropReordering.HalfGap

                dropTargetDelegate = handler.Delegate(index)

                // Drop indicators use `visible`, not `shown`, on purpose - see the matching note in
                // renderReorderableList. Reserving the separator's space at all times means
                // revealing an indicator repaints instead of reflowing every following item, so
                // the list does not jitter under the pointer mid-drag.
                beforeSetup {
                    ::visible shown@{
                        val move = handler.willMove() ?: return@shown false
                        val i = index()
                        move.end == i && move.start > i
                    }
                }.separator(data)

                renderer.render(beforeSetup {
                    ::dragData { handler.encode(index()) }
                }, data, index)

                beforeSetup {
                    ::visible shown@{
                        val move = handler.willMove() ?: return@shown false
                        val i = index()
                        move.end == i && move.start < i
                    }
                }.separator(data)
            }
        }
    }

    override fun renderer(item: T): RecyclerViewRenderer<T> = ReorderWrapper(wraps.renderer(item))
}

public fun <T, ID> Recycler2.childrenReorderable(
    items: Reactive<List<T>>,
    id: (T) -> ID,
    reorder: suspend (DragDropReordering.Move) -> Unit,
    separator: ViewWriter.(Reactive<T>) -> Unit = { separator() },
    render: ViewWriter.(Reactive<T>) -> Unit
) {
    rendererSet = RecyclerReorderable(
        RecyclerViewRendererSet.single(id, render),
        this,
        separator,
        reorder
    )

    reactive {
        data = RecyclerViewData.fromList(items())
    }
}