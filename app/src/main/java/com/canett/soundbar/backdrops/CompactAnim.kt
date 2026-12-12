package com.canett.soundbar.backdrops

import com.canett.soundbar.events.Anim
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Fichiers .anim « bicycle1 » compacts, pour les fonds plein écran.
 *
 * Même conteneur que les messages, mais chaque image ne porte que les pixels qui ont changé
 * depuis la précédente (un masque), et ces pixels sont compressés « façon QOI ». C'est ce que lit
 * le firmware dans lib/anim_file/components/anim_file_mask.c et anim_file_img.c, et ce qu'écrit
 * son outil scripts/seq2anim.py. Pour chaque image, la forme la plus courte est gardée.
 * La première image est complète : la boucle repart d'elle.
 */
object CompactAnim {
    const val HEADER_LENGTH = 34
    const val FRAME_HEADER_LENGTH = 5

    const val PIXELS_RAW = 0
    const val PIXELS_QOI = 2

    const val MASK_NONE = 0
    const val MASK_ALL = 1
    const val MASK_RUNS_FIRST_OFF = 2
    const val MASK_RUNS_FIRST_ON = 3
    const val MASK_BITMAP = 4

    private const val COLOR_BGR888 = 0
    private const val OPAQUE = -0x1000000 // 0xFF000000

    private class Coded(val joint: Int, val maskBits: Int, val mask: ByteArray, val pixels: ByteArray) {
        val size get() = FRAME_HEADER_LENGTH + mask.size + pixels.size
    }

    fun encode(anim: Anim): ByteArray {
        val count = anim.width * anim.height
        val coded = ArrayList<Coded>(anim.frames.size)
        var previous: IntArray? = null
        for (raw in anim.frames) {
            val frame = IntArray(count) { raw[it] or OPAQUE }
            coded += encodeFrame(frame, previous)
            previous = frame
        }

        val name = "default".toByteArray(Charsets.US_ASCII)
        val sectionsLength = 12 + name.size + 1
        val framesLength = coded.sumOf { it.size }
        val b = ByteBuffer.allocate(HEADER_LENGTH + sectionsLength + framesLength).order(ByteOrder.LITTLE_ENDIAN)
        b.put("bicycle1".toByteArray(Charsets.US_ASCII))
        b.put(0)
        b.put(anim.width.toByte())
        b.put(anim.height.toByte())
        b.put(COLOR_BGR888.toByte())
        b.putShort(coded.maxOf { it.maskBits }.toShort())
        b.putShort(coded.maxOf { it.pixels.size }.toShort())
        b.put(anim.fps.coerceIn(1, 60).toByte())
        b.put(0)
        b.putInt(sectionsLength)
        b.putInt(framesLength)
        b.putInt(1)
        b.putInt(coded.size)
        b.putInt(0)
        b.putInt(coded.size - 1)
        b.putInt(HEADER_LENGTH + sectionsLength)
        b.put(name)
        b.put(0)
        for (c in coded) {
            b.put(c.joint.toByte())
            b.putShort(c.maskBits.toShort())
            b.putShort(c.pixels.size.toShort())
            b.put(c.mask)
            b.put(c.pixels)
        }
        return b.array()
    }

    /** La plus courte des formes possibles : image entière, ou seulement les pixels changés. */
    private fun encodeFrame(frame: IntArray, previous: IntArray?): Coded {
        val (allEncoding, allPixels) = bestPixels(frame)
        val whole = Coded((MASK_ALL shl 4) or allEncoding, 0, ByteArray(0), allPixels)
        if (previous == null) return whole
        val changed = BooleanArray(frame.size) { frame[it] != previous[it] }
        val n = changed.count { it }
        if (n == 0) return Coded(MASK_NONE shl 4 or PIXELS_RAW, 0, ByteArray(0), ByteArray(0))
        if (n == frame.size) return whole
        val kept = IntArray(n)
        var k = 0
        for (i in frame.indices) if (changed[i]) kept[k++] = frame[i]
        val (pixelEncoding, pixels) = bestPixels(kept)
        val (maskEncoding, bits, mask) = bestMask(changed)
        val delta = Coded((maskEncoding shl 4) or pixelEncoding, bits, mask, pixels)
        return if (delta.size < whole.size) delta else whole
    }

    private fun bestPixels(px: IntArray): Pair<Int, ByteArray> {
        val qoi = qoi(px)
        return if (qoi.size < px.size * 3) PIXELS_QOI to qoi else PIXELS_RAW to bgr(px)
    }

    private fun bgr(px: IntArray): ByteArray {
        val out = ByteArray(px.size * 3)
        for (i in px.indices) {
            out[i * 3] = (px[i] and 0xFF).toByte()
            out[i * 3 + 1] = ((px[i] shr 8) and 0xFF).toByte()
            out[i * 3 + 2] = ((px[i] shr 16) and 0xFF).toByte()
        }
        return out
    }

    fun hash(px: Int): Int {
        val a = (px ushr 24) and 0xFF
        val r = (px shr 16) and 0xFF
        val g = (px shr 8) and 0xFF
        val b = px and 0xFF
        return (r * 3 + g * 5 + b * 7 + a * 11) % 64
    }

    /** Écart signé sur 8 bits, comme les additions « qui débordent » du décodeur. */
    private fun diff(a: Int, b: Int): Int = ((a - b) and 0xFF).toByte().toInt()

    /**
     * Compression QOI sans en-tête : table de 64 couleurs récentes, écarts courts, répétitions.
     * L'état suit exactement celui du décodeur du firmware, qui note chaque pixel sorti dans la table.
     */
    fun qoi(px: IntArray): ByteArray {
        val out = ByteArrayOutputStream(px.size * 2)
        val table = IntArray(64)
        var last = OPAQUE
        var run = 0
        fun flush() {
            if (run > 0) {
                out.write(0xC0 or (run - 1))
                table[hash(last)] = last
                run = 0
            }
        }
        for (p in px) {
            if (p == last) {
                run++
                if (run == 62) flush()
                continue
            }
            flush()
            val h = hash(p)
            if (table[h] == p) {
                out.write(h)
            } else {
                val dr = diff((p shr 16) and 0xFF, (last shr 16) and 0xFF)
                val dg = diff((p shr 8) and 0xFF, (last shr 8) and 0xFF)
                val db = diff(p and 0xFF, last and 0xFF)
                val drg = dr - dg
                val dbg = db - dg
                when {
                    dr in -2..1 && dg in -2..1 && db in -2..1 ->
                        out.write(0x40 or ((dr + 2) shl 4) or ((dg + 2) shl 2) or (db + 2))
                    dg in -32..31 && drg in -8..7 && dbg in -8..7 -> {
                        out.write(0x80 or (dg + 32))
                        out.write(((drg + 8) shl 4) or (dbg + 8))
                    }
                    else -> {
                        out.write(0xFE)
                        out.write((p shr 16) and 0xFF)
                        out.write((p shr 8) and 0xFF)
                        out.write(p and 0xFF)
                    }
                }
                table[h] = p
            }
            last = p
        }
        flush()
        return out.toByteArray()
    }

    /** Bits écrits du plus fort au plus faible, comme les lit la file de bits du firmware. */
    private class Bits {
        val bytes = ByteArrayOutputStream()
        var count = 0
        private var acc = 0
        private var pending = 0

        fun put(value: Int, n: Int) {
            for (i in n - 1 downTo 0) {
                acc = (acc shl 1) or ((value shr i) and 1)
                pending++
                count++
                if (pending == 8) {
                    bytes.write(acc)
                    acc = 0
                    pending = 0
                }
            }
        }

        fun toByteArray(): ByteArray {
            if (pending > 0) {
                bytes.write(acc shl (8 - pending))
                acc = 0
                pending = 0
            }
            return bytes.toByteArray()
        }
    }

    private fun bestMask(mask: BooleanArray): Triple<Int, Int, ByteArray> {
        // Plages alternées : 3 bits, ou 7 suivi de 8 bits ; au-delà de 254, une plage vide entre deux.
        val runs = Bits()
        var value = mask[0]
        var length = 0
        fun putRun(n: Int) {
            var left = n
            if (left < 7) {
                runs.put(left, 3)
                return
            }
            while (left >= 255) {
                runs.put(7, 3)
                runs.put(255, 8)
                left -= 255
                runs.put(0, 3)
            }
            if (left < 7) {
                runs.put(left, 3)
            } else {
                runs.put(7, 3)
                runs.put(left, 8)
            }
        }
        for (m in mask) {
            if (m == value) {
                length++
            } else {
                putRun(length)
                value = m
                length = 1
            }
        }
        putRun(length)
        val runBits = runs.count
        val runBytes = runs.toByteArray()

        val bitmap = Bits()
        for (m in mask) bitmap.put(if (m) 1 else 0, 1)
        val bitmapBits = bitmap.count
        val bitmapBytes = bitmap.toByteArray()

        return if (runBytes.size <= bitmapBytes.size) {
            Triple(if (mask[0]) MASK_RUNS_FIRST_ON else MASK_RUNS_FIRST_OFF, runBits, runBytes)
        } else {
            Triple(MASK_BITMAP, bitmapBits, bitmapBytes)
        }
    }
}
