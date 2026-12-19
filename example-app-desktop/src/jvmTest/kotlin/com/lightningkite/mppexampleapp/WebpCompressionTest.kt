package com.lightningkite.mppexampleapp

import com.lightningkite.kiteui.FileReference
import com.lightningkite.kiteui.ImageFormat
import com.lightningkite.kiteui.compressed
import com.lightningkite.kiteui.models.ImageLocal
import kotlinx.coroutines.runBlocking
import java.awt.AlphaComposite
import java.awt.Color
import java.awt.GradientPaint
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * WebP output of ImageLocal.compressed on the JVM. Stock ImageIO has no WebP writer; this module's webp-imageio
 * dependency supplies one, so these tests also check that the plugin is found.
 */
class WebpCompressionTest {
    private val dir: File = Files.createTempDirectory("webp-compression").toFile().apply { deleteOnExit() }

    /** A gradient PNG whose top-right quarter is fully transparent. */
    private fun transparentPng(width: Int, height: Int): FileReference {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        g.paint = GradientPaint(0f, 0f, Color.RED, width.toFloat(), height.toFloat(), Color.BLUE)
        g.fillRect(0, 0, width, height)
        g.composite = AlphaComposite.Clear
        g.fillRect(width / 2, 0, width / 2, height / 2)
        g.dispose()
        val file = File(dir, "source-${width}x$height.png").apply { deleteOnExit() }
        ImageIO.write(image, "png", file)
        return FileReference(file)
    }

    private fun compress(ref: FileReference, max: Int, quality: Float): Pair<String, ByteArray> = runBlocking {
        val blob = ImageLocal(ref).compressed(max, max, quality, ImageFormat.Webp).data
        blob.type to blob.data
    }

    @Test
    fun encodesResizedWebpKeepingTransparency() {
        val (type, bytes) = compress(transparentPng(4000, 3000), max = 1024, quality = 0.8f)

        assertEquals("image/webp", type)
        assertEquals("RIFF", bytes.copyOfRange(0, 4).decodeToString())
        assertEquals("WEBP", bytes.copyOfRange(8, 12).decodeToString())

        val decoded = ImageIO.read(bytes.inputStream())
        assertEquals(1024, decoded.width)
        assertEquals(768, decoded.height)
        // Middle of the transparent quarter, and of the opaque bottom-left quarter
        assertEquals(0, decoded.getRGB(768, 192) ushr 24, "Transparent area should stay transparent")
        assertEquals(255, decoded.getRGB(256, 576) ushr 24, "Opaque area should stay opaque")
    }

    @Test
    fun lowerQualityGivesSmallerFile() {
        val source = transparentPng(1600, 1200)
        val (_, low) = compress(source, max = 2048, quality = 0.1f)
        val (_, high) = compress(source, max = 2048, quality = 0.95f)

        assertTrue(low.size < high.size, "Quality 0.1 (${low.size} bytes) should be smaller than 0.95 (${high.size} bytes)")
    }
}
