// by Claude
package com.lightningkite.kiteui

import com.lightningkite.kiteui.models.ImageLocal
import com.lightningkite.kiteui.models.ImageRaw
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.UIKit.*
import platform.UniformTypeIdentifiers.*
import kotlin.coroutines.*

/**
 * Encodes images to WebP for [compressed]. iOS has no WebP encoder of its own, so apps that want
 * [ImageFormat.Webp] supply one (e.g. backed by SDWebImageWebPCoder) by setting [webpEncoder].
 */
public fun interface WebpEncoder {
    /**
     * @param image The already-resized image; it may have an alpha channel.
     * @param quality Compression quality, 0.0 (smallest) to 1.0 (highest).
     * @return The WebP-encoded data, or null if encoding failed.
     */
    public fun encode(image: UIImage, quality: Double): NSData?
}

/** The encoder [compressed] uses for [ImageFormat.Webp]. While null, requesting WebP throws [UnsupportedOperationException]. */
public var webpEncoder: WebpEncoder? = null

public actual suspend fun ImageLocal.compressed(
    maxWidth: Int,
    maxHeight: Int,
    quality: Float,
    format: ImageFormat,
): ImageRaw {
    // ImageIO/UIKit can decode WebP but have no WebP encoder, so WebP needs one supplied by the app
    val webp = when (format) {
        ImageFormat.Jpeg -> null
        ImageFormat.Webp -> webpEncoder
            ?: throw UnsupportedOperationException("iOS cannot encode ${format.mimeType} unless webpEncoder is set")
    }

    // Load raw data from NSItemProvider
    val type = file.suggestedType
        ?: (file.provider.registeredContentTypes.firstOrNull() as? UTType)
        ?: UTTypeImage

    val imageData: NSData = suspendCoroutine { continuation ->
        file.provider.loadDataRepresentationForContentType(type) { data, error ->
            if (error != null) {
                if (type != UTTypeData) {
                    file.provider.loadDataRepresentationForContentType(UTTypeData) { data2, error2 ->
                        if (error2 != null) {
                            continuation.resumeWithException(Exception(error2.description))
                        } else {
                            continuation.resume(data2 ?: throw Exception("Image data is null"))
                        }
                    }
                } else {
                    continuation.resumeWithException(Exception(error.description))
                }
            } else {
                continuation.resume(data ?: throw Exception("Image data is null"))
            }
        }
    }

    // UIImage automatically handles EXIF orientation
    val originalImage = UIImage(data = imageData)

    val originalWidth = originalImage.size.useContents { width }.toInt()
    val originalHeight = originalImage.size.useContents { height }.toInt()

    // Short circuit, no need to compress because the size and type already match expectations
    if (maxWidth >= originalWidth && maxHeight >= originalHeight && type.preferredMIMEType == format.mimeType)
        return ImageRaw(imageData.toByteArray().toBlob(format.mimeType))

    val (targetW, targetH) = calculateScaledSize(originalWidth, originalHeight, maxWidth, maxHeight)

    // Resize using Core Graphics
    val resizedImage = if (targetW == originalWidth && targetH == originalHeight) {
        originalImage
    } else {
        val targetSize = CGSizeMake(targetW.toDouble(), targetH.toDouble())
        // JPEG has no alpha channel; other formats keep transparency
        UIGraphicsBeginImageContextWithOptions(targetSize, format == ImageFormat.Jpeg, 1.0)
        originalImage.drawInRect(CGRectMake(0.0, 0.0, targetW.toDouble(), targetH.toDouble()))
        val result = UIGraphicsGetImageFromCurrentImageContext()
        UIGraphicsEndImageContext()
        result ?: throw IllegalStateException("Failed to resize image")
    }

    val encoded = when (format) {
        ImageFormat.Jpeg -> UIImageJPEGRepresentation(resizedImage, quality.toDouble())
        ImageFormat.Webp -> webp!!.encode(resizedImage, quality.toDouble())
    } ?: throw IllegalStateException("Failed to compress image to ${format.mimeType}")

    return ImageRaw(Blob(encoded, format.mimeType))
}
