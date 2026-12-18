package com.lightningkite.kiteui.models

import com.lightningkite.kiteui.views.Element

public data class DragData(
    val label: String,
    val typeToData: Map<String, String>,
    val dragShadow: DragShadow? = null
) {
    public constructor(
        label: String,
        mimeType: String,
        data: String,
        dragShadow: DragShadow? = null
    ) : this(label, mapOf(mimeType to data), dragShadow)

    val mimeType: String get() = typeToData.keys.firstOrNull() ?: ""
    val data: String get() = typeToData.values.firstOrNull() ?: ""

    public operator fun get(mimeType: String): String? = typeToData[mimeType]
}

public data class DragShadow(
    val view: Element,
    val xAlign: Align = Align.Center,
    val yAlign: Align = Align.Center,
    val xOffset: Dimension? = null,
    val yOffset: Dimension? = null
)

/**
 * A drag over a view: what's dragged, and where the pointer is, measured from the view's top left corner.
 *
 * [viewHeight] is the view's height in the same units as [yInView], so the two can be compared on any platform.
 */
public data class DragEvent(
    val data: DragData,
    val xInView: Double,
    val yInView: Double,
    val viewHeight: Double,
) {
    val types: Set<String> get() = data.typeToData.keys
}
