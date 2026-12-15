package com.lightningkite.kiteui.views

import com.lightningkite.kiteui.Log
import platform.UIKit.UIApplication
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIViewController
import platform.UIKit.transitionCoordinator

/** Controllers whose [ElementContext.dismissSelf] ran before [ElementContext.present] showed them. */
private val dismissedBeforePresented = mutableSetOf<UIViewController>()

/** Controllers that [ElementContext.present] dismissed to make room, so their own [ElementContext.dismissSelf] must not dismiss again. */
private val dismissedByPresent = mutableSetOf<UIViewController>()

public actual class ElementContext(public val controller: UIViewController, parent: ElementContext? = null) : ElementContextCommonCode(parent) {
    public actual fun child(): ElementContext = ElementContext(controller, parent = this)
    /**
     * Returns a child context for a new view controller, such as a presented modal.
     */
    public fun child(controller: UIViewController): ElementContext = ElementContext(controller, parent = this)
    @Deprecated("Renamed", ReplaceWith("child(controller)"))
    public fun split(controller: UIViewController): ElementContext = child(controller)

    public actual val root: ElementContext = parent?.root ?: this

    public actual val darkMode: Boolean?
        get() = when (controller.traitCollection.userInterfaceStyle) {
            UIUserInterfaceStyle.UIUserInterfaceStyleDark -> true
            UIUserInterfaceStyle.UIUserInterfaceStyleLight -> false
            else -> null
        }

    /**
     * Set to `true` to hide the system status bar.
     *
     * Set "View controller-based status bar appearance" to YES in Info.plist. Then make your view controller's
     * `prefersStatusBarHidden` return `context.immersiveMode`.
     */
    public actual var immersiveMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                controller.setNeedsStatusBarAppearanceUpdate()
            }
        }

    public val controllerForPresenting: UIViewController? get() = generateSequence(controller) { it.parentViewController }.firstOrNull { it.definesPresentationContext } as? UIViewController?
    private var dismissing: Boolean = false
    public fun dismissSelf() {
        dismissing = true
        Log.info("Dismissing myself $controller through ${parent?.controller}")
        val presenting = controller.presentingViewController
        // present() can still be waiting to show it (an overlay waits, and so does anything presented while
        // another controller is leaving), so a dismissal now must stop that instead.
        if (presenting == null) dismissedBeforePresented += controller
        // Claude: A second dismiss would wait for present()'s and then dismiss what present() showed instead.
        else if (!dismissedByPresent.remove(controller)) presenting.dismissViewControllerAnimated(true) {}
    }
    public fun present(vc: UIViewController) {
        // 1. Try to find a valid controller in the ElementContext hierarchy
        val contextToUse = generateSequence(this) { it.parent }.firstOrNull {
            !it.dismissing && it.controller.view.window != null
        }

        val host = contextToUse?.controllerForPresenting ?: run {
            // 2. FALLBACK: Get the actual active root view controller from the window
            Log.info("ElementContext chain stale, falling back to Window Root")
            UIApplication.sharedApplication.keyWindow?.rootViewController?.let {
                generateSequence(it) { current -> current.presentedViewController }.last()
            }
        }

        if (host == null) {
            Log.error("Dismissing myself $controller through ${parent?.controller}")
            return
        }

        // 3. Perform the presentation on the host
        fun show() {
            if (dismissedBeforePresented.remove(vc)) return
            host.presentViewController(vc, animated = true, completion = null)
        }
        val presented = host.presentedViewController
        when {
            presented == null -> show()
            // Claude: UIKit ignores a dismiss while one is animating and never calls its completion, so wait it out instead.
            presented.isBeingDismissed() -> host.transitionCoordinator?.animateAlongsideTransition(null) { show() } ?: show()
            else -> {
                dismissedByPresent += presented
                host.dismissViewControllerAnimated(true) {
                    dismissedByPresent -= presented
                    show()
                }
            }
        }
    }

    public actual companion object : kotlin.coroutines.CoroutineContext.Key<ElementContext>
}