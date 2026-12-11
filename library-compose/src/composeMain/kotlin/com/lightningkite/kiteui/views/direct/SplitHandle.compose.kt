package com.lightningkite.kiteui.views.direct

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lightningkite.kiteui.views.ElementContext
import com.lightningkite.kiteui.views.NativeElement
import com.lightningkite.kiteui.views.animationsEnabled
import com.lightningkite.kiteui.views.toBrush
import java.awt.Cursor

public actual class SplitHandle actual constructor(context: ElementContext) : NativeElement(context) {
    public actual var onDrag: (Float) -> Unit = {}
    private var measuredWidth = 0f
    public actual val containerWidth: Float get() = measuredWidth

    @Composable
    override fun Content(modifier: Modifier) {
        val density = LocalDensity.current.density
        Box(
            modifier
                // Takes 1dp of layout, like a separator, with the grab area spread over both neighbors;
                // Compose still hit-tests it there. zIndex keeps it above the later neighbor, for drawing and pointers.
                .zIndex(10f)
                .layout { measurable, constraints ->
                    val line = 1.dp.roundToPx()
                    val grab = (1 + 2 * SPLIT_HANDLE_REACH).dp.roundToPx()
                    val placeable = measurable.measure(constraints.copy(minWidth = grab, maxWidth = grab))
                    layout(line, placeable.height) { placeable.place((line - grab) / 2, 0) }
                }
                .fillMaxHeight()
                .semantics { contentDescription = "Resize" }
                .onGloballyPositioned { coordinates ->
                    coordinates.parentLayoutCoordinates?.let { measuredWidth = it.size.width / density }
                }
                .pointerHoverIcon(resizeIcon)
                .draggable(
                    rememberDraggableState { pixels -> onDrag(pixels / density) },
                    Orientation.Horizontal,
                    onDragStarted = { animationsEnabled = false },
                    onDragStopped = { animationsEnabled = true },
                ),
        ) {
            Box(Modifier.align(Alignment.Center).width(1.dp).fillMaxHeight().background(currentTheme.theme.separator.toBrush()))
        }
    }
}

private val resizeIcon = PointerIcon(Cursor(Cursor.E_RESIZE_CURSOR))
