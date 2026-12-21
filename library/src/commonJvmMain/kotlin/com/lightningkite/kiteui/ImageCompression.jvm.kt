// by Claude
package com.lightningkite.kiteui

import com.lightningkite.kiteui.models.ImageLocal
import com.lightningkite.kiteui.models.ImageRaw
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import javax.imageio.stream.MemoryCacheImageOutputStream

public actual suspend fun ImageLocal.compressed(
    maxWidth: Int,
    maxHeight: Int,
    quality: Float,
    format: ImageFormat,
): ImageRaw = withContext(Dispatchers.IO) {
    // Stock ImageIO only writes JPEG here; WebP needs a writer plugin on the classpath
    val writers = ImageIO.getImageWritersByMIMEType(format.mimeType)
    if (!writers.hasNext()) {
        throw UnsupportedOperationException("No ImageIO writer available for ${format.mimeType}")
    }

    // Note: JVM ImageIO does not automatically handle EXIF orientation.
    // This is acceptable for server-side use where EXIF rotation is uncommon.
    val originalImage = ImageIO.read(file.file)
        ?: throw IllegalArgumentException("Could not decode image: ${file.file}")

    // Short circuit, no need to compress because the size and type already match expectations
    if (maxWidth >= originalImage.width && maxHeight >= originalImage.height && this@compressed.file.mimeType() == format.mimeType) {
        return@withContext ImageRaw(Blob(file.file.readBytes(), format.mimeType))
    }

    val (targetW, targetH) = calculateScaledSize(
        originalImage.width, originalImage.height, maxWidth, maxHeight
    )

    // JPEG has no alpha channel; other formats keep it
    val outputType = when (format) {
        ImageFormat.Jpeg -> BufferedImage.TYPE_INT_RGB
        ImageFormat.Webp -> BufferedImage.TYPE_INT_ARGB
    }

    // Resize with high-quality bilinear interpolation (also converts to outputType)
    val scaledImage = if (targetW == originalImage.width && targetH == originalImage.height && originalImage.type == outputType) {
        originalImage
    } else {
        val scaled = BufferedImage(targetW, targetH, outputType)
        val g2d = scaled.createGraphics()
        g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g2d.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g2d.drawImage(originalImage, 0, 0, targetW, targetH, null)
        g2d.dispose()
        scaled
    }

    val outputStream = ByteArrayOutputStream()
    val writer = writers.next()
    try {
        val writeParam = writer.defaultWriteParam.apply {
            if (canWriteCompressed()) {
                compressionMode = ImageWriteParam.MODE_EXPLICIT
                // Some writers (e.g. WebP plugins) require a compression type before quality can be set
                if (compressionType == null) {
                    compressionTypes?.let { types ->
                        compressionType = types.firstOrNull { it.contains("lossy", ignoreCase = true) && !it.contains("lossless", ignoreCase = true) }
                            ?: types.first()
                    }
                }
                compressionQuality = quality.coerceIn(0f, 1f)
            }
        }
        MemoryCacheImageOutputStream(outputStream).use { imageOut ->
            writer.output = imageOut
            writer.write(null, IIOImage(scaledImage, null, null), writeParam)
        }
    } finally {
        writer.dispose()
    }

    ImageRaw(Blob(outputStream.toByteArray(), format.mimeType))
}
