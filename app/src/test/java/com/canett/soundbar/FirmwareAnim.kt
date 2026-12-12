package com.canett.soundbar

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Relit un fichier .anim comme le firmware de la barre (lib/anim_file) : mêmes contrôles
 * d'en-tête, de sections et de longueurs, mêmes décodeurs de masque et de pixels.
 * Rend les images telles qu'elles s'afficheraient, en 0xFFRRGGBB.
 */
object FirmwareAnim {
    class Decoded(val width: Int, val height: Int, val fps: Int, val frames: List<IntArray>)

    fun decode(bytes: ByteArray): Decoded {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val signature = ByteArray(8).also { b.get(it) }
        check(String(signature, Charsets.US_ASCII) == "bicycle1") { "signature" }
        val flags = b.get().toInt() and 0xFF
        check(flags < 1) { "drapeaux" }
        val width = b.get().toInt() and 0xFF
        val height = b.get().toInt() and 0xFF
        val color = b.get().toInt() and 0xFF
        check(color == 0) { "couleurs BGR888 attendues" }
        val maxMask = b.short.toInt() and 0xFFFF
        val maxPixels = b.short.toInt() and 0xFFFF
        val fps = b.get().toInt() and 0xFF
        b.get()
        val sectionsLength = b.int
        val framesLength = b.int
        val sectionCount = b.int
        val frameCount = b.int
        check(sectionCount >= 1 && frameCount >= 1) { "comptes" }
        check(bytes.size == 34 + sectionsLength + framesLength) { "taille" }
        check(bytes[34 + sectionsLength - 1].toInt() == 0) { "fin des sections" }
        check(b.int == 0 && b.int == frameCount - 1) { "section 0" }
        check(b.int == 34 + sectionsLength) { "position de la section 0" }
        val name = StringBuilder()
        while (true) {
            val c = b.get().toInt()
            if (c == 0) break
            name.append(c.toChar())
        }
        check(name.toString() == "default") { "nom de la section 0" }
        b.position(34 + sectionsLength)

        // Tampon de pixels du firmware : (largeur + marge) x (hauteur + marge), 4 octets par pixel.
        val bufferBytes = (width + 2) * (height + 2) * 4
        val screen = IntArray(width * height) { -0x1000000 }
        val frames = ArrayList<IntArray>()
        repeat(frameCount) { index ->
            val joint = b.get().toInt() and 0xFF
            val maskBits = b.short.toInt() and 0xFFFF
            val pixelLength = b.short.toInt() and 0xFFFF
            val maskEncoding = joint shr 4
            val pixelEncoding = joint and 0x0F
            check(maskBits <= maxMask) { "image $index : masque plus long que l'en-tête" }
            check(maskEncoding > 1 || maskBits == 0) { "image $index : masque inattendu" }
            check(pixelLength <= maxPixels) { "image $index : pixels plus longs que l'en-tête" }
            check(pixelLength <= bufferBytes) { "image $index : pixels plus longs que le tampon" }
            val mask = ByteArray((maskBits + 7) / 8).also { b.get(it) }
            val data = ByteArray(pixelLength).also { b.get(it) }
            val positions = maskPositions(maskEncoding, mask, maskBits, width, height)
            val pixels = when (pixelEncoding) {
                0 -> IntArray(pixelLength / 3) { i ->
                    val bl = data[i * 3].toInt() and 0xFF
                    val g = data[i * 3 + 1].toInt() and 0xFF
                    val r = data[i * 3 + 2].toInt() and 0xFF
                    -0x1000000 or (r shl 16) or (g shl 8) or bl
                }
                2 -> qoi(data, bufferBytes / 4)
                else -> error("image $index : encodage $pixelEncoding")
            }
            check(pixels.size == positions.size) { "image $index : ${pixels.size} pixels pour ${positions.size} places" }
            check(index > 0 || positions.size == width * height) { "la première image doit être complète" }
            positions.forEachIndexed { k, p -> screen[p] = pixels[k] }
            frames += screen.copyOf()
        }
        check(b.position() == bytes.size) { "octets en trop" }
        return Decoded(width, height, fps, frames)
    }

    private class BitQ(val data: ByteArray, val bits: Int) {
        var pos = 0
        fun end() = pos >= bits
        fun read(n: Int): Int {
            var v = 0
            repeat(n) {
                val byte = data[pos / 8].toInt() and 0xFF
                v = (v shl 1) or ((byte shr (7 - pos % 8)) and 1)
                pos++
            }
            return v
        }
    }

    private fun maskPositions(encoding: Int, mask: ByteArray, bits: Int, width: Int, height: Int): List<Int> {
        val total = width * height
        return when (encoding) {
            0 -> emptyList()
            1 -> List(total) { it }
            2, 3 -> {
                val out = ArrayList<Int>()
                val q = BitQ(mask, bits)
                var index = 0
                var on = encoding == 3
                while (!q.end()) {
                    var run = q.read(3)
                    if (run == 7) run = q.read(8)
                    if (on) for (i in 0 until run) if (index + i < total) out += index + i
                    index += run
                    on = !on
                }
                out
            }
            4 -> {
                val out = ArrayList<Int>()
                val q = BitQ(mask, bits)
                var index = 0
                while (!q.end()) {
                    if (q.read(1) == 1 && index < total) out += index
                    index++
                }
                out
            }
            else -> error("masque $encoding")
        }
    }

    /** Recopie de anim_file_img_step_decode_qoi. */
    private fun qoi(src: ByteArray, maxPixels: Int): IntArray {
        val table = IntArray(64)
        var last = -0x1000000
        val out = ArrayList<Int>()
        fun hash(p: Int): Int {
            val a = (p ushr 24) and 0xFF
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            return (r * 3 + g * 5 + b * 7 + a * 11) % 64
        }
        fun emit(p: Int) {
            table[hash(p)] = p
            last = p
            out += p
        }
        fun add(old: Int, d: Int) = (old + d) and 0xFF
        var i = 0
        while (i < src.size) {
            val tag = src[i].toInt() and 0xFF
            val short = tag and 0xC0
            val payload = tag and 0x3F
            when {
                tag == 0xFE -> {
                    check(src.size - i >= 4) { "QOI_OP_RGB" }
                    emit((last and -0x1000000) or ((src[i + 1].toInt() and 0xFF) shl 16) or
                        ((src[i + 2].toInt() and 0xFF) shl 8) or (src[i + 3].toInt() and 0xFF))
                    i += 3
                }
                tag == 0xFF -> error("QOI_OP_RGBA inattendu")
                short == 0x00 -> emit(table[payload])
                short == 0x40 -> {
                    val dr = ((payload shr 4) and 3) - 2
                    val dg = ((payload shr 2) and 3) - 2
                    val db = (payload and 3) - 2
                    emit((last and -0x1000000) or (add(last shr 16 and 0xFF, dr) shl 16) or
                        (add(last shr 8 and 0xFF, dg) shl 8) or add(last and 0xFF, db))
                }
                short == 0x80 -> {
                    check(src.size - i >= 2) { "QOI_OP_LUMA" }
                    val dg = payload - 32
                    val next = src[i + 1].toInt() and 0xFF
                    val dr = ((next shr 4) and 0xF) - 8 + dg
                    val db = (next and 0xF) - 8 + dg
                    emit((last and -0x1000000) or (add(last shr 16 and 0xFF, dr) shl 16) or
                        (add(last shr 8 and 0xFF, dg) shl 8) or add(last and 0xFF, db))
                    i += 1
                }
                else -> repeat(payload + 1) { emit(last) }
            }
            i++
        }
        check(out.size <= maxPixels) { "QOI : trop de pixels" }
        return out.toIntArray()
    }
}
