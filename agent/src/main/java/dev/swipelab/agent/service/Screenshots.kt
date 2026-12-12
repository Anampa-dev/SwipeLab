package dev.swipelab.agent.service

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream

/** Prepara las capturas para la IA: sin barras del sistema, más pequeñas y en JPEG. */
internal object Screenshots {

    /** Ancho con el que la IA ve cada captura. Suficiente para fotos y texto, y rápido. */
    private const val AI_WIDTH = 576
    private const val THUMB_WIDTH = 160

    fun forAi(full: Bitmap): ByteArray = jpeg(scaled(cropBars(full), AI_WIDTH), 82)

    fun thumbnail(full: Bitmap): ByteArray {
        val c = cropBars(full)
        // Miniatura cuadrada del centro-arriba, donde suele estar la foto.
        val side = minOf(c.width, c.height)
        val square = Bitmap.createBitmap(c, 0, (c.height * 0.12f).toInt().coerceAtMost(c.height - side), side, side)
        return jpeg(scaled(square, THUMB_WIDTH), 75)
    }

    private fun cropBars(b: Bitmap): Bitmap {
        val top = (b.height * 0.035f).toInt()
        val bottom = (b.height * 0.03f).toInt()
        return Bitmap.createBitmap(b, 0, top, b.width, b.height - top - bottom)
    }

    private fun scaled(b: Bitmap, width: Int): Bitmap {
        if (b.width <= width) return b
        val h = (b.height * width.toFloat() / b.width).toInt()
        return Bitmap.createScaledBitmap(b, width, h, true)
    }

    private fun jpeg(b: Bitmap, quality: Int): ByteArray =
        ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
}
