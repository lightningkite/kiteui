package com.lightningkite.kiteui.views.direct

import com.lightningkite.kiteui.models.ThemeAndBack
import com.lightningkite.kiteui.views.*
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGPoint
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectContainsPoint
import platform.CoreGraphics.CGRectInset
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGRectZero
import platform.CoreGraphics.CGSize
import platform.CoreGraphics.CGSizeMake
import platform.QuartzCore.CALayer
import platform.UIKit.UIEvent
import platform.UIKit.UIGestureRecognizerStateBegan
import platform.UIKit.UIGestureRecognizerStateChanged
import platform.UIKit.UIPanGestureRecognizer
import platform.UIKit.UIView
import platform.UIKit.accessibilityLabel
import platform.darwin.NSObject
import platform.darwin.sel_registerName

public actual class SplitHandle actual constructor(context: ElementContext) : NativeElement(context) {
    override val native: NSplitHandle = NSplitHandle()

    public actual var onDrag: (Float) -> Unit
        get() = native.onDrag
        set(value) { native.onDrag = value }

    public actual val containerWidth: Float
        get() = native.superview?.bounds?.useContents { size.width.toFloat() } ?: 0f

    override fun nativeApplyTheme(theme: ThemeAndBack) {
        super.nativeApplyTheme(theme)
        native.line.backgroundColor = theme.theme.separator.closestColor().toUiColor().CGColor
    }
}

public class NSplitHandle : UIView(CGRectZero.readValue()) {
    internal var onDrag: (Float) -> Unit = {}
    internal val line = CALayer()

    // points are already dp. The translation is taken in the superview, as the handle itself moves while
    // the panes resize, and reset after each move so each call gets only the change.
    private val panTarget = object : NSObject() {
        @ObjCAction
        fun pan(recognizer: UIPanGestureRecognizer) {
            when (recognizer.state) {
                UIGestureRecognizerStateBegan -> animationsEnabled = false
                UIGestureRecognizerStateChanged -> {
                    val dx = recognizer.translationInView(superview).useContents { x }
                    recognizer.setTranslation(CGPointMake(0.0, 0.0), superview)
                    onDrag(dx.toFloat())
                }
                else -> animationsEnabled = true
            }
        }
    }

    init {
        layer.addSublayer(line)
        accessibilityLabel = "Resize"
        addGestureRecognizer(UIPanGestureRecognizer(panTarget, sel_registerName("pan:")))
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        bounds.useContents { line.frame = CGRectMake(size.width / 2 - 0.5, 0.0, 1.0, size.height) }
        // Hit tests go front to back, so the later neighbor would take touches on its side of the line.
        // LinearLayout lays out by arrangedSubviews, not subviews, so this changes only what's in front.
        superview?.let { if (it.subviews.lastOrNull() != this) it.bringSubviewToFront(this) }
    }

    // Takes 1pt of layout, like a separator, but answers touches either side of it.
    override fun pointInside(point: CValue<CGPoint>, withEvent: UIEvent?): Boolean =
        CGRectContainsPoint(CGRectInset(bounds, -SPLIT_HANDLE_REACH.toDouble(), 0.0), point)

    override fun sizeThatFits(size: CValue<CGSize>): CValue<CGSize> =
        CGSizeMake(1.0, size.useContents { height })
}
