package com.lightningkite.kiteui.views

import com.lightningkite.kiteui.debugMode
import com.lightningkite.kiteui.dom.DOMElement
import com.lightningkite.kiteui.dom.Event
import com.lightningkite.kiteui.models.Align
import com.lightningkite.kiteui.models.DragData
import com.lightningkite.kiteui.models.DropTargetDelegate
import com.lightningkite.kiteui.models.Rect
import com.lightningkite.kiteui.models.px
import com.lightningkite.kiteui.ssr.HydrationContext
import kotlinx.browser.document
import kotlinx.dom.addClass
import kotlinx.dom.hasClass
import kotlinx.dom.removeClass
import org.w3c.dom.CENTER
import org.w3c.dom.DragEvent
import org.w3c.dom.END
import org.w3c.dom.HTMLElement
import org.w3c.dom.INSTANT
import org.w3c.dom.NEAREST
import org.w3c.dom.SMOOTH
import org.w3c.dom.START
import org.w3c.dom.ScrollBehavior
import org.w3c.dom.ScrollIntoViewOptions
import org.w3c.dom.ScrollLogicalPosition
import org.w3c.dom.svg.SVGElement
import kotlin.js.Json
import kotlin.js.json
import kotlin.math.roundToInt
import kotlin.random.Random

@Suppress("NOTHING_TO_INLINE")
internal inline fun objectAssign(target: dynamic, source: dynamic): dynamic = js("Object.assign(target, source)")


public actual class FutureElement actual constructor() {
    public actual val actualElementForLeakTracking: Any? get() = element
    public val elementToDo: MutableList<(DOMElement) -> Unit> = ArrayList<(DOMElement) -> Unit>()
    public var element: DOMElement? = null
        private set(value) {
            field = value
            style.native = (value as? HTMLElement)?.style ?: (value as? SVGElement)?.style
            attributes.native = value
        }

    /**
     * Hydrate this FutureElement with an existing DOM element.
     * Attaches event listeners and syncs state without recreating the element.
     * @return true if hydration succeeded, false if tag mismatch occurred
     *
     * Updated by Claude to record hydration statistics.
     */
    internal fun hydrate(existingElement: DOMElement): Boolean {
        // Validate tag match
        if (tag.lowercase() != existingElement.tagName.lowercase()) {
            console.warn("Hydration mismatch: expected <$tag>, found <${existingElement.tagName}>")
            console.warn("  Parent: ${existingElement.parentElement?.tagName}, classes: ${existingElement.parentElement?.className}")
            HydrationContext.recordMismatch()
            return false
        }

        // Capture pending classes before linking element (ClassSet switches to DOM after element is set)
        val pendingClasses = classes.toList()

        // Link to existing element
        this.element = existingElement
        id = existingElement.id.takeIf { it.isNotBlank() }

        // Apply pending event listeners
        forEach(eventsBack) { name, handler ->
            existingElement.asDynamic()[name] = handler
        }

        // Apply pending styles (sync differences)
        (existingElement as? HTMLElement)?.style?.let { style ->
            objectAssign(style, styleBack)
            forEach(futureStyles) { k, v -> style.setProperty(k, v) }
        } ?: (existingElement as? SVGElement)?.style?.let { style ->
            objectAssign(style, styleBack)
            forEach(futureStyles) { k, v -> style.setProperty(k, v) }
        }

        // Not every property as create() does: that would discard typed text and reload media.
        (attributesBack["hidden"] as? Boolean)?.let { (existingElement as? HTMLElement)?.hidden = it }

        // Apply pending attributes
        forEach(futureAttributes) { k, v -> existingElement.setAttribute(k, v) }

        // Sync classes - add any missing, but don't remove SSR classes
        pendingClasses.forEach { cls ->
            if (!existingElement.classList.contains(cls)) {
                existingElement.classList.add(cls)
            }
        }

        // Execute pending operations
        elementToDo.forEach { it(existingElement) }
        elementToDo.clear()

        // Record successful hydration - by Claude
        HydrationContext.recordHydrated()

        // Debug visualization: add subtle green outline to hydrated elements - by Claude
        if (debugMode) {
            (existingElement as? HTMLElement)?.style?.outline = "1px solid rgba(0, 200, 0, 0.3)"
        }

        return true
    }

    /**
     * Recursively hydrate this element and all children.
     * @return true if hydration succeeded, false if tag mismatch occurred
     *
     * Updated by Claude to record hydration statistics and handle mismatches gracefully.
     */
    internal fun hydrateRecursive(existingElement: DOMElement): Boolean {
        if (!hydrate(existingElement)) return false

        // Hydrate children by position
        val existingChildren = existingElement.children
        lastChildren.forEachIndexed { index, childFuture ->
            val existingChild = existingChildren.item(index)
            if (existingChild != null) {
                if (!childFuture.hydrateRecursive(existingChild)) {
                    // Child hydration failed - replace SSR element with fresh JS element
                    // This ensures the JS FutureElement is properly linked to DOM
                    // by Claude
                    val newElement = childFuture.create()
                    existingChild.parentElement?.replaceChild(newElement, existingChild)
                    HydrationContext.recordCreated()
                    // Debug visualization: add red outline to newly created elements - by Claude
                    if (debugMode) {
                        (newElement as? HTMLElement)?.style?.outline = "1px solid rgba(255, 0, 0, 0.5)"
                    }
                }
            } else {
                // More RView children than DOM children - append new ones
                if (debugMode) {
                    console.warn("Hydration: Element has more children than DOM at index $index")
                }
                HydrationContext.recordCreated()
                val newElement = childFuture.create()
                existingElement.appendChild(newElement)
                // Debug visualization: add orange outline for newly appended elements - by Claude
                if (debugMode) {
                    (newElement as? HTMLElement)?.style?.outline = "1px solid rgba(255, 165, 0, 0.5)"
                }
            }
        }

        // Remove extra DOM children that don't have corresponding RView children
        // This prevents duplicate content from SSR elements that don't exist in JS render
        // Optimized to calculate count upfront and avoid repeated length checks - by Claude
        val extraCount = existingElement.children.length - lastChildren.size
        if (extraCount > 0) {
            if (debugMode) {
                console.warn("Hydration: Removing $extraCount extra DOM children from <${existingElement.tagName}>")
            }
            repeat(extraCount) {
                existingElement.lastElementChild?.let { extra ->
                    existingElement.removeChild(extra)
                }
            }
        }

        return true
    }

    public inline fun onElement(crossinline action: (DOMElement) -> Unit) {
        element?.let(action) ?: elementToDo.add { action(it) }
    }

    public fun create(): DOMElement {
        element?.let { return it }
        val e = xmlns?.let { document.createElementNS(it, tag) } ?: document.createElement(tag)
        id?.let { e.id = it }
        objectAssign(e, attributesBack)
        (e as? HTMLElement)?.style?.let {
            objectAssign(it, styleBack)
            forEach(futureStyles) { k, v -> it.setProperty(k, v) }
        } ?: (e as? SVGElement)?.style?.let {
            objectAssign(it, styleBack)
            forEach(futureStyles) { k, v -> it.setProperty(k, v) }
        }
        forEach(futureAttributes) { k, v ->
            e.setAttribute(k, v)
        }
        content?.let { (e as? HTMLElement)?.innerText = it }
        innerHtmlUnsafe?.let { (e as? HTMLElement)?.innerHTML = it }
        children.forEach {
            e.appendChild(it.create())
        }
        (e as? HTMLElement)?.let {
            e.className = classes.joinToString(" ")
        } ?: run {
            e.classList.add(*classes.toTypedArray())
        }
        objectAssign(e, eventsBack)
        element = e
        elementToDo.forEach { it(e) }
        return e
    }

    public actual fun click() {
        onElement { (it as HTMLElement).click() }
    }

    public actual fun focus() {
        onElement { (it as HTMLElement).focus() }
    }

    public actual fun blur() {
        onElement { (it as HTMLElement).blur() }
    }

    public actual fun screenRectangle(): Rect? {
        return element?.getBoundingClientRect()?.let {
            Rect(
                left = it.left,
                right = it.right,
                top = it.top,
                bottom = it.bottom,
            )
        }
    }
    public actual fun parentRectangle(): Rect? {
        return element?.let {
            it as HTMLElement
            Rect(left = it.offsetLeft.toDouble(), top = it.offsetTop.toDouble(), right = it.offsetLeft.toDouble() + it.scrollWidth.toDouble(), bottom = it.offsetTop.toDouble() + it.scrollHeight.toDouble())
        }
    }

    public actual var xmlns: String? = null
    public actual var tag: String = "tag"
    internal val attributesBack: Json = json()
    public actual val attributes: FutureElementAttributes = FutureElementAttributes(attributesBack)
    internal val styleBack: Json = json()
    public actual val style: FutureElementStyle = FutureElementStyle(styleBack)
    public actual var desiredVerticalGravity: Align? = null
    public actual var desiredHorizontalGravity: Align? = null
    public val eventsBack: Json = json()
    public actual inline fun addEventListener(
        name: String,
        crossinline listener: (Event) -> Unit
    ) {
        element?.addEventListener(name, { it: Event -> listener(it) }) ?: run {
            @Suppress("UNCHECKED_CAST") val old = eventsBack["on$name"] as? (Event) -> Unit
            eventsBack["on$name"] = { it: Event -> old?.invoke(it); listener(it) }
        }
    }

    public actual inline fun replaceEventListener(
        name: String,
        crossinline listener: (Event) -> Unit
    ) {
        element?.let { it.asDynamic()["on$name"] = { it: Event -> listener(it) } } ?: run {
            eventsBack["on$name"] = { it: Event -> listener(it) }
        }
    }

    internal val futureStyles: Json = json()
    public actual fun setStyleProperty(key: String, value: String?) {
        val element = element
        if (element == null) {
            if (value == null) {
                remove(futureStyles, key)
//                futureStyles.set(key, null)
            } else {
                futureStyles.set(key, value)
            }
        } else {
            val style = (element as? HTMLElement)?.style ?: (element as? SVGElement)?.style ?: return
            if (value == null) {
                style.removeProperty(key)
            } else {
                style.setProperty(key, value)
            }
        }
    }

    internal val futureAttributes: Json = json()
    public actual fun setAttribute(key: String, value: String?) {
        val element = element
        if (element == null) {
            if (value == null) {
                remove(futureAttributes, key)
//                futureAttributes.set(key, null)
            } else {
                futureAttributes.set(key, value)
            }
        } else {
            if (value == null) {
                element.removeAttribute(key)
            } else {
                element.setAttribute(key, value)
            }
        }
    }


    public actual var classes: MutableSet<String> = ClassSet()
    public actual fun flushClasses() {}
    public actual var id: String? = null
        set(value) {
            field = value
            element?.id = value ?: Random.nextInt().toString()
        }
    public actual var content: String? = null
        set(value) {
            field = value
            value?.let {
                (element as? HTMLElement)?.innerText = value
            }
        }
    public actual var innerHtmlUnsafe: String? = null
        set(value) {
            field = value
            value?.let {
                (element as? HTMLElement)?.innerHTML = value
            }
        }
    private val lastChildren = ArrayList<FutureElement>()
    public actual val children: List<FutureElement>
        get() {
            return element?.let {
                it.children.let {
                    (0..<it.length).map { i ->
                        val item = it.item(i)
                        lastChildren.find { it.element === item }
                            ?: FutureElement().apply { element = it.item(i) }
                    }
                }.also { lastChildren.clear(); lastChildren.addAll(it) }
            } ?: lastChildren
        }

    public actual fun appendChild(element: FutureElement) {
        assertSizeMatch()
        lastChildren.add(element)
        this.element?.let {
            it.appendChild(element.create())
        }
        assertSizeMatch()
    }

    public actual fun appendChild(index: Int, element: FutureElement) {
        assertSizeMatch()
        if (index > lastChildren.size) throw IllegalStateException()
        lastChildren.add(index, element)
        this.element?.let {
            it.children.item(index)?.let { before ->
                it.insertBefore(element.create(), before)
            } ?: it.appendChild(element.create())
        }
        assertSizeMatch()
    }

    public actual fun removeChild(index: Int) {
        assertSizeMatch()
        lastChildren.removeAt(index)
        element?.let {
            it.children.item(index)?.let { v -> it.removeChild(v) }
        }
        assertSizeMatch()
    }

    public fun moveChild(from: Int, to: Int) {
        assertSizeMatch()
        val child = lastChildren.removeAt(from)
        lastChildren.add(to, child)
        this.element?.insertBefore(child.create(), lastChildren.getOrNull(to + 1)?.element)
        assertSizeMatch()
    }

    public actual fun clearChildren() {
        assertSizeMatch()
        lastChildren.clear()
        this.element?.innerHTML = ""
        assertSizeMatch()
    }

    private fun assertSizeMatch() {
        this.element?.let {
            if (it.childElementCount != lastChildren.size) throw IllegalStateException("Size mismatch - ${it.childElementCount} vs ${lastChildren.size}")
            // Debug only: it reads every child, twice for each one added, so it makes filling a long list quadratic.
            if (debugMode) lastChildren.forEachIndexed { index, child ->
                if (child.element != it.children.item(index)) console.warn(
                    "WARNING: Child order inconsistency at index $index",
                    it
                )
            }
        }
        // assert order
    }

    internal inner class ClassSet : MutableSet<String> {
        internal val map: MutableSet<String> = HashSet<String>()
        override fun add(element: String): Boolean = this@FutureElement.element?.addClass(element) ?: map.add(element)
        override fun addAll(elements: Collection<String>): Boolean =
            this@FutureElement.element?.addClass(*elements.toTypedArray()) ?: map.addAll(elements)

        override val size: Int get() = this@FutureElement.element?.classList?.length ?: map.size
        override fun clear(): Unit = element?.let { it.className = "" } ?: map.clear()
        override fun isEmpty(): Boolean = element?.className?.isBlank() ?: map.isEmpty()
        override fun containsAll(elements: Collection<String>): Boolean = elements.all { contains(it) }
        override fun contains(element: String): Boolean =
            this@FutureElement.element?.let { it.hasClass(element) } ?: map.contains(element)

        override fun iterator(): MutableIterator<String> = this@FutureElement.element?.let {
            var index = 0
            val list = it.classList
            object : MutableIterator<String> {
                override fun hasNext(): Boolean = index < list.length
                lateinit var last: String
                override fun next(): String {
                    last = list.item(index) ?: ""
                    index++
                    return last
                }

                override fun remove() {
                    list.remove(last)
                    index--
                }
            }
        } ?: map.iterator()

        override fun retainAll(elements: Collection<String>): Boolean = throw NotImplementedError()
        override fun remove(element: String): Boolean =
            this@FutureElement.element?.removeClass(element) ?: map.remove(element)

        override fun removeAll(elements: Collection<String>): Boolean =
            this@FutureElement.element?.removeClass(*elements.toTypedArray()) ?: map.removeAll(elements)
    }
}

private fun forEach(receiver: Json, action: (key: String, value: dynamic) -> Unit) {
    for (key in js("Object.keys(receiver)")) {
        action(key, receiver[key])
    }
}

private fun remove(receiver: Json, key: String) {
    js("delete receiver[key]")
}

public actual class FutureElementStyle(public var native: dynamic)
public actual class FutureElementAttributes(public var native: dynamic)


internal fun Align?.logicalPosition(): ScrollLogicalPosition = when (this) {
    Align.Start -> ScrollLogicalPosition.START
    Align.Center -> ScrollLogicalPosition.CENTER
    Align.End -> ScrollLogicalPosition.END

    Align.Stretch -> ScrollLogicalPosition.START
    null -> ScrollLogicalPosition.NEAREST
}

public actual fun NativeElement.nativeScrollIntoView(
    horizontal: Align?,
    vertical: Align?,
    animate: Boolean
) {
    native.element?.scrollIntoView(
        ScrollIntoViewOptions(
            block = vertical.logicalPosition(),
            inline = horizontal.logicalPosition(),
            behavior = if (animate) ScrollBehavior.SMOOTH else ScrollBehavior.INSTANT
        )
    )
}

public actual fun NativeElement.nativeSetDragData(data: DragData?) {
    native.onElement { element ->
        if (data != null) {
            (element as HTMLElement).ondragstart = { event ->
                event.stopPropagation()
                for ((type, value) in data.typeToData) {
                    event.dataTransfer!!.setData(type, value)
                    data.dragShadow?.let { shadow ->
                        shadow.view.native.onElement {
                            event.dataTransfer!!.setDragImage(
                                it,
                                x = when (shadow.xAlign) {
                                    Align.Start -> 0
                                    Align.Center, Align.Stretch -> (it.getBoundingClientRect().width / 2).roundToInt()
                                    Align.End -> it.getBoundingClientRect().width.roundToInt()
                                } + (shadow.xOffset?.px?.roundToInt() ?: 0),
                                y = when (shadow.yAlign) {
                                    Align.Start -> 0
                                    Align.Center, Align.Stretch -> (it.getBoundingClientRect().height / 2).roundToInt()
                                    Align.End -> it.getBoundingClientRect().height.roundToInt()
                                } + (shadow.yOffset?.px?.roundToInt() ?: 0)
                            )
                        }
                    }
                }
            }
        } else {
            (element as HTMLElement).ondragstart = null
            element.ondragend = null
        }
    }
}

public actual fun NativeElement.nativeOnDrop(listener: DropTargetDelegate?) {
    fun DragEvent.toDragEvent() = com.lightningkite.kiteui.models.DragEvent(
        data = DragData("", typeToData = dataTransfer!!.types.associate { it to dataTransfer!!.getData(it) }),
        xInView = x,
        yInView = y
    )

    native.onElement {
        if (listener != null) {
            it as HTMLElement
            it.ondragover = { e ->
                if (listener.over(e.toDragEvent())) {
                    e.preventDefault()
                    e.stopPropagation()
                }
            }
            it.ondragenter = { e ->
                // dragenter/dragleave bubble from descendants, so moving onto a child
                // re-fires this handler even though the drag never left `it`. Only tell the
                // delegate about it if we're actually arriving from outside
                val relatedTarget = e.relatedTarget
                val fromOutside = relatedTarget == null || !it.contains(relatedTarget as? org.w3c.dom.Node)
                val shouldPreventDefault = if (fromOutside) listener.enter(e.toDragEvent()) else true
                if (shouldPreventDefault) {
                    e.preventDefault()
                    e.stopPropagation()
                }
            }
            it.ondragleave = { e ->
                val relatedTarget = e.relatedTarget
                val toOutside = relatedTarget == null || !it.contains(relatedTarget as? org.w3c.dom.Node)
                val shouldPreventDefault = if (toOutside) listener.exit(e.toDragEvent()) else true
                if (shouldPreventDefault) {
                    e.preventDefault()
                    e.stopPropagation()
                }
            }
            it.ondragend = { e ->
                if (listener.end(e.toDragEvent())) {
                    e.preventDefault()
                    e.stopPropagation()
                }
            }
            it.ondrop = { e ->
                if (listener.drop(e.toDragEvent())) {
                    e.preventDefault()
                    e.stopPropagation()
                }
            }
        } else {
            (it as HTMLElement).ondragover = null
            it.ondragenter = null
            it.ondragleave = null
            it.ondragexit = null
            it.ondrop = null
        }
    }
}