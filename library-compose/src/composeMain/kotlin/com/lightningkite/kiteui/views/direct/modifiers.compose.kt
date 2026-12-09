@file:OptIn(InternalKiteUi::class)
@file:MustUseReturnValues

package com.lightningkite.kiteui.views.direct

import com.lightningkite.kiteui.InternalKiteUi
import com.lightningkite.kiteui.models.*
import com.lightningkite.kiteui.reactive.Action
import com.lightningkite.kiteui.reactive.AppState
import com.lightningkite.kiteui.views.*
import com.lightningkite.reactive.context.ReactiveContext
import com.lightningkite.reactive.context.invoke
import com.lightningkite.reactive.context.reactive
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.time.Duration

// Layout modifiers just record the request on the element; its parent's layout reads it.

public actual fun ElementWriter.CanAddWeight.weight(amount: Float): ElementWriter.CanAddListElementModifier =
    beforeSetup { underlyingNativeElement.weight = amount }

public actual fun ElementWriter.CanAddWeight.dynamicWeight(amount: ReactiveContext.() -> Float): ElementWriter.CanAddListElementModifier =
    beforeSetup { reactive { underlyingNativeElement.changeWeight(amount()) } }

public actual fun ElementWriter.CanAddAlignment.align(horizontal: Align, vertical: Align): ElementWriter.CanAddWeight =
    beforeSetup {
        underlyingNativeElement.horizontalAlign = horizontal
        underlyingNativeElement.verticalAlign = vertical
    }

public actual fun ElementWriter.CanAddSizing.sizedBox(constraints: SizeConstraints): ElementWriter.CanAddTheme =
    beforeSetup { underlyingNativeElement.sizeConstraints = constraints }

public actual fun ElementWriter.CanAddSizing.dynamicSizeConstraints(constraints: ReactiveContext.() -> SizeConstraints): ElementWriter.CanAddTheme =
    beforeSetup { reactive { underlyingNativeElement.sizeConstraints = constraints() } }

// As on the web, changes after setup animate (except inside withoutAnimation), and in a row or column the
// element also collapses so the others close up smoothly.
public actual fun ElementWriter.CanAddShownWhen.shownWhen(default: Boolean, transition: ScreenTransition, condition: ReactiveContext.() -> Boolean): ElementWriter.CanAddSizing =
    beforeSetup {
        underlyingNativeElement.collapsible = true
        shown = default
        var goal = default
        reactive {
            val value = condition()
            if (value == goal) return@reactive
            goal = value
            val native = underlyingNativeElement
            val animate = areAnimationsEnabled && native.fullyStarted
            val collapses = animate && parent is NativeLinearLayoutElement
            val t = if (animate) transition else ScreenTransition.None
            if (value) {
                shown = true
                native.animateScreenTransition(t, entering = true, collapses = collapses, done = null)
            } else {
                native.animateScreenTransition(t, entering = false, collapses = collapses) { shown = false }
            }
        }
    }

private val desktopDeviceTraits = MediaQueryDeviceTraits(
    pointer = MediaQuery.Pointer.Option.Fine,
    hover = MediaQuery.Hover.Option.Hover,
    update = MediaQuery.Update.Option.Fast,
    displayMode = MediaQuery.DisplayMode.Option.Standalone,
)

// Instant, as the web's CSS media queries are.
public actual fun ElementWriter.CanAddShownWhen.shownForQuery(query: MediaQuery): ElementWriter.CanAddSizing =
    beforeSetup { reactive { shown = query.matches(AppState.windowInfo(), desktopDeviceTraits) } }

public actual inline fun ElementWriter.CanAddScrolling.__scrollsUncontracted(
    vertical: Boolean,
    horizontal: Boolean,
    crossinline setup: ScrollingBehaviors.() -> Unit,
): ElementWriter = beforeSetup { setup(enableScrolling(this, vertical, horizontal)) }

// Pull-to-refresh is a touch gesture; desktop has no equivalent, so this scrolls like a plain scroll view.
public actual inline fun ElementWriter.CanAddScrolling.__scrollsWithRefreshUncontracted(
    vertical: Boolean,
    horizontal: Boolean,
    refreshAction: Action,
    crossinline setup: ScrollingBehaviors.() -> Unit,
): ElementWriter = beforeSetup { setup(enableScrolling(this, vertical, horizontal)) }

@PublishedApi
internal fun enableScrolling(element: Element, vertical: Boolean, horizontal: Boolean): ScrollingBehaviors {
    val native = element.underlyingNativeElement
    return ScrollingBehaviorImpl(native, horizontal = horizontal, vertical = vertical).also { native.scrolling = it }
}

// The hint opened last. Opening a popover closes the open one, so a hint opens only over another hint: a
// hover is seen a moment after the click it came with, by when that click may have opened this element's menu.
private var lastHint: Popover? = null

// The web also opens these on contextmenu (a right click or long press); hovering covers that on a desktop.
public actual fun ElementWriter.hintPopover(
    preferredDirection: PopoverPreferredDirection,
    delay: Duration,
    setup: ViewWriter.() -> Unit,
): ElementWriter = beforeSetup {
    val popover = AnchoredPopover(source = this, anchor = this)
    var waiting: Job? = null
    reactive {
        waiting?.cancel()
        if (!underlyingNativeElement.hovered()) return@reactive
        // Waits as a native tooltip does, so passing over an element doesn't flash its hint.
        waiting = launch {
            kotlinx.coroutines.delay(delay)
            val open = context.currentPopover
            if (open != null && open !== lastHint) return@launch
            popover.open(preferredDirection) {
                animateIn(ScreenTransition.Fade)
                setup()
            }
            lastHint = popover.opened
        }
    }
}

// Claude: not themed(PopoverSemantic), as the popover already is; a second one draws a border inside it.
public actual fun ElementWriter.textPopover(message: String): ElementWriter = hintPopover {
    text(message)
}

// TODO: accessibility semantics for landmarks and headings.
public actual fun ElementWriter.CanAddTheme.asHeading(level: Int): ElementWriter.CanAddTheme = this
public actual val ElementWriter.CanAddTheme.asMain: ElementWriter.CanAddTheme get() = this
public actual val ElementWriter.CanAddTheme.asNavigation: ElementWriter.CanAddTheme get() = this
public actual val ElementWriter.CanAddTheme.asBanner: ElementWriter.CanAddTheme get() = this
public actual val ElementWriter.CanAddTheme.asContentInfo: ElementWriter.CanAddTheme get() = this
public actual val ElementWriter.CanAddTheme.asComplementary: ElementWriter.CanAddTheme get() = this
public actual val ElementWriter.CanAddTheme.asSearch: ElementWriter.CanAddTheme get() = this
public actual val ElementWriter.CanAddTheme.asPresentation: ElementWriter.CanAddTheme get() = this
public actual val ElementWriter.CanAddTheme.asList: ElementWriter.CanAddTheme get() = this
public actual val ElementWriter.CanAddListElementModifier.asListItem: ElementWriter.CanAddListElementModifier get() = this

internal actual fun ContainerElement.setupAsListContainer() {}
