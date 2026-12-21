// by Claude
package com.lightningkite.kiteui

import com.lightningkite.kiteui.models.ImageLocal
import com.lightningkite.kiteui.models.ImageRaw
import kotlinx.browser.document
import kotlinx.coroutines.suspendCancellableCoroutine
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.js.Promise

public actual suspend fun ImageLocal.compressed(
    maxWidth: Int,
    maxHeight: Int,
    quality: Float,
    format: ImageFormat,
): ImageRaw {
    // createImageBitmap handles EXIF orientation automatically in modern browsers
    val bitmap = createImageBitmapAwait(file)
    // finally closes the bitmap on every exit: the early return, an exception, or once it's drawn
    val canvas = try {
        val originalWidth: Int = bitmap.width as Int
        val originalHeight: Int = bitmap.height as Int

        // Short circuit, no need to compress because the size and type already match expectations
        if (maxWidth >= originalWidth && maxHeight >= originalHeight && this.file.mimeType() == format.mimeType) {
            return ImageRaw(this.file)  // A File is already a Blob of the right type
        }

        val (targetW, targetH) = calculateScaledSize(originalWidth, originalHeight, maxWidth, maxHeight)

        // Draw onto canvas at target size
        (document.createElement("canvas") as HTMLCanvasElement).also { canvas ->
            canvas.width = targetW
            canvas.height = targetH
            (canvas.getContext("2d") as CanvasRenderingContext2D)
                .drawImage(bitmap, 0.0, 0.0, targetW.toDouble(), targetH.toDouble())
        }
    } finally {
        bitmap.close()
    }

    val blob = canvasToBlobAwait(canvas, format.mimeType, quality.toDouble())

    // Browsers that cannot encode the requested type silently fall back to PNG (e.g. Safari for WebP)
    if (blob.type != format.mimeType) {
        throw UnsupportedOperationException("This browser cannot encode ${format.mimeType} (got ${blob.type})")
    }

    return ImageRaw(blob)
}

private suspend fun createImageBitmapAwait(file: org.w3c.files.File): dynamic {
    return suspendCancellableCoroutine<dynamic> { cont ->
        val promise: Promise<dynamic> = js("createImageBitmap(file)") as Promise<dynamic>
        promise.then<dynamic>(
            onFulfilled = { bitmap: dynamic -> cont.resume(bitmap); bitmap },
            onRejected = { error: dynamic -> cont.resumeWithException(Exception("Failed to decode image: $error")); null }
        )
    }
}

private suspend fun canvasToBlobAwait(
    canvas: HTMLCanvasElement,
    type: String,
    quality: Double
): org.w3c.files.Blob {
    return suspendCancellableCoroutine { cont ->
        canvas.asDynamic().toBlob(
            { blob: org.w3c.files.Blob? ->
                if (blob != null) cont.resume(blob)
                else cont.resumeWithException(Exception("canvas.toBlob returned null"))
            },
            type,
            quality
        )
    }
}
