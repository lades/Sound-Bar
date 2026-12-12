package com.canett.soundbar

import com.canett.soundbar.events.AnimFile
import com.canett.soundbar.events.Events
import com.canett.soundbar.events.Jingles
import com.canett.soundbar.events.Pix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream

/**
 * Vérifie les animations des messages et dessine leur planche (build/preview/animations.png),
 * publiée avec l'APK pour qu'on les voie sans téléphone.
 */
class ArtTest {

    /** Relit un fichier .anim avec les mêmes contrôles que le chargeur du firmware (anim_file_load.c). */
    @Test
    fun animFilesFollowTheFirmwareFormat() {
        for (event in Events.all) {
            val anim = event.anim
            val bytes = AnimFile.encode(anim)
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val signature = ByteArray(8).also { b.get(it) }
            assertEquals(event.id, "bicycle1", String(signature, Charsets.US_ASCII))
            assertEquals(event.id, 0, b.get().toInt()) // drapeaux
            assertEquals(event.id, 16, b.get().toInt() and 0xFF)
            assertEquals(event.id, 16, b.get().toInt() and 0xFF)
            assertEquals(event.id, 0, b.get().toInt()) // BGR888
            assertEquals(event.id, 0, b.short.toInt())
            val pixelLength = b.short.toInt() and 0xFFFF
            assertEquals(event.id, 16 * 16 * 3, pixelLength)
            val fps = b.get().toInt()
            assertTrue(event.id, fps in 1..60)
            b.get()
            val sectionsLength = b.int
            val framesLength = b.int
            assertEquals(event.id, 1, b.int)
            val frameCount = b.int
            assertEquals(event.id, anim.frames.size, frameCount)
            assertEquals(event.id, 34, b.position())
            assertEquals(event.id, bytes.size, 34 + sectionsLength + framesLength)
            assertEquals(event.id, 0, bytes[34 + sectionsLength - 1].toInt()) // fin de section
            assertEquals(event.id, 0, b.int)
            assertEquals(event.id, frameCount - 1, b.int)
            assertEquals(event.id, 34 + sectionsLength, b.int)
            val name = ByteArray(7).also { b.get(it) }
            assertEquals(event.id, "default", String(name, Charsets.US_ASCII))
            assertEquals(event.id, 0, b.get().toInt())
            repeat(frameCount) {
                assertEquals(event.id, 0x10, b.get().toInt() and 0xFF) // masque plein, pixels bruts
                assertEquals(event.id, 0, b.short.toInt())
                assertEquals(event.id, pixelLength, b.short.toInt() and 0xFFFF)
                b.position(b.position() + pixelLength)
            }
            assertEquals(event.id, bytes.size, b.position())
        }
    }

    @Test
    fun jinglesDoNotClip() {
        for (event in Events.all) {
            val notes = event.jingle ?: continue
            val pcm = Jingles.render(notes)
            assertTrue(event.id, pcm.isNotEmpty())
            assertTrue(event.id, pcm.maxOf { kotlin.math.abs(it.toInt()) } < 32767)
        }
    }

    @Test
    fun drawContactSheet() {
        val scale = 6
        val cell = 16 * scale + 4
        val events = Events.all
        val columns = events.maxOf { it.anim.frames.size }
        val width = columns * cell + 4
        val height = events.size * cell + 4
        val image = IntArray(width * height) { 0x000000 }
        events.forEachIndexed { row, event ->
            event.anim.frames.forEachIndexed { col, frame ->
                for (y in 0 until 16) for (x in 0 until 16) {
                    val c = frame[y * 16 + x]
                    val rgb = if (c == Pix.BLACK) 0x101010 else c and 0xFFFFFF
                    for (dy in 0 until scale - 1) for (dx in 0 until scale - 1) {
                        image[(4 + row * cell + y * scale + dy) * width + 4 + col * cell + x * scale + dx] = rgb
                    }
                }
            }
        }
        val dir = File("build/preview").apply { mkdirs() }
        File(dir, "animations.png").writeBytes(png(image, width, height))
        File(dir, "animations.txt").writeText(events.joinToString("\n") { "${it.id}: ${it.anim.frames.size} images, ${it.anim.fps} i/s" })
    }

    /** PNG minimal (RGB, sans filtre) : la JVM des tests n'a pas java.awt à côté d'android.jar. */
    private fun png(rgb: IntArray, width: Int, height: Int): ByteArray {
        fun chunk(out: DataOutputStream, type: String, data: ByteArray) {
            val typeBytes = type.toByteArray(Charsets.US_ASCII)
            out.writeInt(data.size)
            out.write(typeBytes)
            out.write(data)
            val crc = CRC32()
            crc.update(typeBytes)
            crc.update(data)
            out.writeInt(crc.value.toInt())
        }
        val header = ByteArrayOutputStream()
        DataOutputStream(header).apply {
            writeInt(width)
            writeInt(height)
            writeByte(8) // 8 bits par canal
            writeByte(2) // RGB
            writeByte(0)
            writeByte(0)
            writeByte(0)
        }
        val raw = ByteArrayOutputStream()
        DeflaterOutputStream(raw).use { z ->
            for (y in 0 until height) {
                z.write(0)
                for (x in 0 until width) {
                    val c = rgb[y * width + x]
                    z.write((c shr 16) and 0xFF)
                    z.write((c shr 8) and 0xFF)
                    z.write(c and 0xFF)
                }
            }
        }
        val file = ByteArrayOutputStream()
        val out = DataOutputStream(file)
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        chunk(out, "IHDR", header.toByteArray())
        chunk(out, "IDAT", raw.toByteArray())
        chunk(out, "IEND", ByteArray(0))
        return file.toByteArray()
    }
}
