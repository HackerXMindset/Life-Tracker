package com.lifetracker.app.food

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FoodPhotoTest {
    /** A wide picture, red on the left and blue on the right, with a camera's note saying how it was held. */
    private fun sideways(orientation: Int, littleEndian: Boolean): File {
        val image = BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color.RED
        g.fillRect(0, 0, 20, 20)
        g.color = Color.BLUE
        g.fillRect(20, 0, 20, 20)
        g.dispose()
        val plain = ByteArrayOutputStream().also { ImageIO.write(image, "jpg", it) }.toByteArray()
        fun two(v: Int) = if (littleEndian) byteArrayOf(v.toByte(), (v shr 8).toByte()) else byteArrayOf((v shr 8).toByte(), v.toByte())
        fun four(v: Int) = if (littleEndian) two(v and 0xFFFF) + two(v shr 16) else two(v shr 16) + two(v and 0xFFFF)
        val mark = if (littleEndian) "II" else "MM"
        // One entry: tag 0x0112 (orientation), a short, one of them.
        val tiff = mark.toByteArray() + two(42) + four(8) + two(1) + two(0x0112) + two(3) + four(1) + two(orientation) + two(0) + four(0)
        val exif = "Exif".toByteArray() + byteArrayOf(0, 0) + tiff
        val length = exif.size + 2
        val segment = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (length shr 8).toByte(), length.toByte()) + exif
        return File.createTempFile("photo", ".jpg").apply {
            deleteOnExit()
            writeBytes(plain.copyOfRange(0, 2) + segment + plain.copyOfRange(2, plain.size))
        }
    }

    private fun read(file: File): BufferedImage = ImageIO.read(FoodPhoto.jpeg(file).inputStream())

    private fun isRed(rgb: Int) = Color(rgb).let { it.red > 180 && it.blue < 80 }

    @Test
    fun aPhotoHeldSidewaysIsTurnedUpright() {
        for (little in listOf(true, false)) {
            // 6: turn a quarter clockwise, so the left (red) side ends up on top.
            val six = read(sideways(6, little))
            assertEquals(20 to 40, six.width to six.height)
            assertTrue(isRed(six.getRGB(10, 5)))
            // 8: the other way, red at the bottom.
            val eight = read(sideways(8, little))
            assertTrue(isRed(eight.getRGB(10, 35)))
            // 3: upside down, red on the right.
            val three = read(sideways(3, little))
            assertEquals(40 to 20, three.width to three.height)
            assertTrue(isRed(three.getRGB(35, 10)))
        }
    }

    @Test
    fun anOrdinaryOrBrokenNoteChangesNothing() {
        assertEquals(1, FoodPhoto.orientation(sideways(1, true).readBytes()))
        assertEquals(1, FoodPhoto.orientation(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE1.toByte(), 0, 40)))
        assertEquals(1, FoodPhoto.orientation(ByteArray(0)))
        assertTrue(isRed(read(sideways(1, true)).getRGB(5, 10)))
    }
}
