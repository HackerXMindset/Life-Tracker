package com.lifetracker.app.food

import com.lifetracker.app.data.PhotoAiException
import java.awt.Color
import java.awt.FileDialog
import java.awt.Frame
import java.awt.RenderingHints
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
        val source = runCatching { ImageIO.read(file) }.getOrNull()
            ?: throw PhotoAiException("Kairos can read JPG and PNG photos. That file is neither, or it is damaged.")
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
}
