package com.lightningkite.kiteui.views.direct

import android.content.Context
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import com.lightningkite.kiteui.models.ThemeAndBack
import com.lightningkite.kiteui.views.*
import kotlin.math.roundToInt

public actual class SplitHandle actual constructor(context: ElementContext) : NativeElement(context) {
    override val native: NSplitHandle = NSplitHandle(context.activity).apply { contentDescription = "Resize" }

    public actual var onDrag: (Float) -> Unit
        get() = native.onDrag
        set(value) { native.onDrag = value }

    public actual val containerWidth: Float
        get() {
            // A handle given a size sits in a DesiredSizeView, inside the row.
            val holder = native.parent.let { if (it is DesiredSizeView) it.parent else it } as? View
            return (holder?.width ?: 0) / native.resources.displayMetrics.density
        }

    override fun nativeApplyTheme(theme: ThemeAndBack) {
        super.nativeApplyTheme(theme)
        // Above any theme's elevation, so it's in front of the later neighbor, for drawing and for touches.
        // The theme just reset it, which is why it's set here. With no outline, it casts no shadow.
        native.elevation = 1000f
        native.line.color = theme.theme.separator.colorInt()
        native.invalidate()
    }
}

public class NSplitHandle(context: Context) : View(context) {
    internal var onDrag: (Float) -> Unit = {}
    internal val line = Paint()
    private var lastX: Float? = null
    private val density get() = resources.displayMetrics.density

    init {
        outlineProvider = null
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(widthMeasureSpec) else density.roundToInt().coerceAtLeast(1),
            MeasureSpec.getSize(heightMeasureSpec),
        )
    }

    // Takes 1dp of layout, like a separator, but its bounds reach over both neighbors,
    // as Android only gives a view the touches inside its bounds.
    override fun layout(l: Int, t: Int, r: Int, b: Int) {
        val grab = (SPLIT_HANDLE_REACH * density).roundToInt()
        super.layout(l - grab, t, r + grab, b)
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        val middle = width / 2f
        canvas.drawRect(middle - density / 2, 0f, middle + density / 2, height.toFloat(), line)
    }

    // rawX, on the screen, as the handle itself moves while the panes resize.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                lastX = event.rawX
                animationsEnabled = false
            }
            MotionEvent.ACTION_MOVE -> {
                val from = lastX ?: return true
                lastX = event.rawX
                onDrag((event.rawX - from) / density)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                lastX = null
                animationsEnabled = true
            }
        }
        return true
    }
}
