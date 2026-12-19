// by Claude
package com.lightningkite.kiteui

import com.lightningkite.kiteui.models.ImageLocal
import com.lightningkite.kiteui.models.ImageRaw

/**
 * Output encodings supported by [compressed].
 *
 * Not every platform can encode every format; see each entry for availability.
 */
public enum class ImageFormat(public val mimeType: String) {
    /** Supported on all platforms. Has no alpha channel; transparent pixels are flattened. */
    Jpeg("image/jpeg"),

    /**
     * Lossy WebP; keeps transparency.
     *
     * - Android, Chrome/Edge, Firefox: supported.
     * - Safari: unsupported (its canvas cannot encode WebP).
     * - iOS: supported only when the app sets `webpEncoder` (iOS has no system WebP encoder).
     * - JVM: supported only when an ImageIO WebP writer plugin is on the classpath.
     *
     * Setup for iOS and the JVM: "Encode WebP on iOS and the JVM" in docs/platform-notes.md.
     */
    Webp("image/webp"),
}

/**
 * Compresses and resizes this image to fit within the given dimensions, preserving aspect ratio.
 * Returns an ImageRaw containing data encoded as [format], suitable for display or upload.
 *
 * If the image already fits within the bounds and is already encoded as [format], the original
 * bytes are returned unchanged and [quality] is not applied.
 *
 * @param maxWidth Maximum width in pixels. Image will be scaled down if wider.
 * @param maxHeight Maximum height in pixels. Image will be scaled down if taller.
 * @param quality Compression quality, 0.0 (smallest) to 1.0 (highest).
 * @param format Output encoding. Defaults to [ImageFormat.Jpeg].
 * @throws IllegalArgumentException if the file is not a decodable image.
 * @throws UnsupportedOperationException if this platform cannot encode [format].
 */
public expect suspend fun ImageLocal.compressed(
    maxWidth: Int = 2048,
    maxHeight: Int = 2048,
    quality: Float = 0.8f,
    format: ImageFormat = ImageFormat.Jpeg,
): ImageRaw

/** Kept so code compiled against the previous signature still links. */
@Deprecated("Use the overload with a format parameter", level = DeprecationLevel.HIDDEN)
public suspend fun ImageLocal.compressed(
    maxWidth: Int,
    maxHeight: Int,
    quality: Float,
): ImageRaw = compressed(maxWidth, maxHeight, quality, ImageFormat.Jpeg)

/**
 * Calculates target dimensions that fit within maxWidth x maxHeight while preserving aspect ratio.
 * Returns the original dimensions unchanged if the image is already within bounds.
 */
internal fun calculateScaledSize(
    originalWidth: Int,
    originalHeight: Int,
    maxWidth: Int,
    maxHeight: Int
): Pair<Int, Int> {
    // by Claude - guard against zero/negative dimensions
    require(originalWidth > 0 && originalHeight > 0) { "Original dimensions must be positive, got ${originalWidth}x${originalHeight}" }
    require(maxWidth > 0 && maxHeight > 0) { "Max dimensions must be positive, got ${maxWidth}x${maxHeight}" }
    if (originalWidth <= maxWidth && originalHeight <= maxHeight) {
        return originalWidth to originalHeight
    }
    val scale = minOf(
        maxWidth.toFloat() / originalWidth,
        maxHeight.toFloat() / originalHeight
    )
    return maxOf(1, (originalWidth * scale).toInt()) to maxOf(1, (originalHeight * scale).toInt())
}
