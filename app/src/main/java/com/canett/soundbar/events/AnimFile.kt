package com.canett.soundbar.events

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Une petite animation : images ARGB de [width] x [height], jouées à [fps] images par seconde. */
class Anim(val width: Int, val height: Int, val fps: Int, val frames: List<IntArray>)

/**
 * Fichiers d'image pour la BUSY Bar.
 *
 * Le conteneur .anim « bicycle1 » est celui que lisent les firmwares 1.3 et suivants
 * (API 27.14+), d'après lib/anim_file/anim_file_format.h et scripts/seq2anim.py du firmware :
 * en-tête de 34 octets, une section « default », puis chaque image en clé complète
 * (masque « tout blanc », pixels bruts BGR888). Petit et sans compression : 16x16 suffit.
 */
object AnimFile {
    private const val HEADER_LENGTH = 34
    private const val FRAME_HEADER_LENGTH = 5
    private const val MASK_FULLY_WHITE = 1
    private const val PIXELS_RAW = 0
    private const val COLOR_BGR888 = 0

    fun encode(anim: Anim): ByteArray {
        val pixelLength = anim.width * anim.height * 3
        val name = "default".toByteArray(Charsets.US_ASCII)
        val sectionsLength = 12 + name.size + 1
        val frameLength = FRAME_HEADER_LENGTH + pixelLength
        val framesLength = frameLength * anim.frames.size
        val b = ByteBuffer.allocate(HEADER_LENGTH + sectionsLength + framesLength).order(ByteOrder.LITTLE_ENDIAN)

        // En-tête : "<8s BBBB HHBB II II"
        b.put("bicycle1".toByteArray(Charsets.US_ASCII))
        b.put(0) // drapeaux
        b.put(anim.width.toByte())
        b.put(anim.height.toByte())
        b.put(COLOR_BGR888.toByte())
        b.putShort(0) // longueur maximale d'un masque (en bits)
        b.putShort(pixelLength.toShort())
        b.put(anim.fps.coerceIn(1, 60).toByte())
        b.put(0)
        b.putInt(sectionsLength)
        b.putInt(framesLength)
        b.putInt(1) // une section
        b.putInt(anim.frames.size)

        // Section « default » : toute l'animation. "<III" + nom terminé par zéro
        b.putInt(0)
        b.putInt(anim.frames.size - 1)
        b.putInt(HEADER_LENGTH + sectionsLength)
        b.put(name)
        b.put(0)

        // Images : "<BHH" puis les pixels, bleu-vert-rouge
        for (frame in anim.frames) {
            b.put(((MASK_FULLY_WHITE shl 4) or PIXELS_RAW).toByte())
            b.putShort(0)
            b.putShort(pixelLength.toShort())
            for (argb in frame) {
                b.put((argb and 0xFF).toByte())
                b.put(((argb shr 8) and 0xFF).toByte())
                b.put(((argb shr 16) and 0xFF).toByte())
            }
        }
        return b.array()
    }

    /** Première image en PNG, pour les firmwares qui ne lisent pas encore ce format. */
    fun png(anim: Anim): ByteArray {
        val bitmap = Bitmap.createBitmap(anim.frames[0], anim.width, anim.height, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    /** Vrai si la barre lit les animations bicycle1 (API 27.14 et suivantes). */
    fun supportsAnimations(apiVersion: String): Boolean {
        val parts = apiVersion.trim().split('.')
        val major = parts.getOrNull(0)?.toIntOrNull() ?: return true
        val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return major > 27 || (major == 27 && minor >= 14)
    }
}
