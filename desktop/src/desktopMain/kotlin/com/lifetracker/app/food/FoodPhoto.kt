package com.lifetracker.app.food

import com.lifetracker.app.data.PhotoAiException
import java.awt.Color
import java.awt.FileDialog
import java.awt.Frame
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO

/** A food photo from this PC, made small enough to send. */
object FoodPhoto {
    /** The same longest side as the phone sends. */
    const val MAX_SIDE = 1600

    /** Windows' own "open file" window; null when it is closed without a choice. */
    fun pick(): File? {
        val dialog = FileDialog(null as Frame?, "Choose a food photo", FileDialog.LOAD)
        dialog.isVisible = true
        return dialog.files.firstOrNull()
    }

    /** The photo in [file] as a JPEG no longer than [MAX_SIDE] on either side. */
    fun jpeg(file: File): ByteArray {
        val bytes = runCatching { file.readBytes() }.getOrNull()
        val read = bytes?.let { runCatching { ImageIO.read(it.inputStream()) }.getOrNull() }
            ?: throw PhotoAiException("Kairos can read JPG and PNG photos. That file is neither, or it is damaged.")
        val source = upright(read, orientation(bytes))
        val scale = minOf(1.0, MAX_SIDE.toDouble() / maxOf(source.width, source.height))
        val small = BufferedImage(maxOf(1, (source.width * scale).toInt()), maxOf(1, (source.height * scale).toInt()), BufferedImage.TYPE_INT_RGB)
        val g = small.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.color = Color.WHITE
        g.fillRect(0, 0, small.width, small.height)
        g.drawImage(source, 0, 0, small.width, small.height, null)
        g.dispose()
        val out = ByteArrayOutputStream()
        ImageIO.write(small, "jpg", out)
        return out.toByteArray()
    }

    /** How a camera says it was held (the EXIF "orientation", 1 to 8), or 1 when the file does not say or cannot be followed. */
    fun orientation(jpeg: ByteArray): Int {
        fun byte(at: Int): Int = jpeg[at].toInt() and 0xFF
        return runCatching {
            if (byte(0) != 0xFF || byte(1) != 0xD8) return 1
            var at = 2
            while (byte(at) == 0xFF && byte(at + 1) != 0xDA) {
                val length = (byte(at + 2) shl 8) + byte(at + 3)
                if (byte(at + 1) == 0xE1 && String(jpeg, at + 4, 4) == "Exif") return turnIn(jpeg, at + 10)
                at += 2 + length
            }
            1
        }.getOrDefault(1)
    }

    private fun turnIn(bytes: ByteArray, tiff: Int): Int {
        val little = bytes[tiff].toInt() == 'I'.code
        fun two(at: Int): Int {
            val a = bytes[at].toInt() and 0xFF
            val b = bytes[at + 1].toInt() and 0xFF
            return if (little) a + (b shl 8) else (a shl 8) + b
        }
        fun four(at: Int): Int = if (little) two(at) + (two(at + 2) shl 16) else (two(at) shl 16) + two(at + 2)
        val table = tiff + four(tiff + 4)
        for (i in 0 until two(table)) {
            val entry = table + 2 + i * 12
            if (two(entry) == 0x0112) return two(entry + 8).takeIf { it in 1..8 } ?: 1
        }
        return 1
    }

    /** [image] the way up it was seen. */
    private fun upright(image: BufferedImage, orientation: Int): BufferedImage {
        if (orientation == 1) return image
        val w = image.width
        val h = image.height
        val swaps = orientation >= 5
        val out = BufferedImage(if (swaps) h else w, if (swaps) w else h, BufferedImage.TYPE_INT_RGB)
        // Where the pixel (x, y) of the file goes, as x' = a*x + c*y + e and y' = b*x + d*y + f.
        val turn = when (orientation) {
            2 -> AffineTransform(-1.0, 0.0, 0.0, 1.0, w.toDouble(), 0.0)
            3 -> AffineTransform(-1.0, 0.0, 0.0, -1.0, w.toDouble(), h.toDouble())
            4 -> AffineTransform(1.0, 0.0, 0.0, -1.0, 0.0, h.toDouble())
            5 -> AffineTransform(0.0, 1.0, 1.0, 0.0, 0.0, 0.0)
            6 -> AffineTransform(0.0, 1.0, -1.0, 0.0, h.toDouble(), 0.0)
            7 -> AffineTransform(0.0, -1.0, -1.0, 0.0, h.toDouble(), w.toDouble())
            else -> AffineTransform(0.0, -1.0, 1.0, 0.0, 0.0, w.toDouble())
        }
        val g = out.createGraphics()
        g.color = Color.WHITE
        g.fillRect(0, 0, out.width, out.height)
        g.drawImage(image, turn, null)
        g.dispose()
        return out
    }
}
