package com.canett.soundbar

import com.canett.soundbar.events.AnimFile
import com.canett.soundbar.events.Events
import com.canett.soundbar.events.Jingles
import com.canett.soundbar.events.Pix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.ImageIO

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
        val image = BufferedImage(columns * cell + 4, events.size * cell + 4, BufferedImage.TYPE_INT_RGB)
        events.forEachIndexed { row, event ->
            event.anim.frames.forEachIndexed { col, frame ->
                for (y in 0 until 16) for (x in 0 until 16) {
                    val c = frame[y * 16 + x]
                    val rgb = if (c == Pix.BLACK) 0x101010 else c and 0xFFFFFF
                    for (dy in 0 until scale - 1) for (dx in 0 until scale - 1) {
                        image.setRGB(4 + col * cell + x * scale + dx, 4 + row * cell + y * scale + dy, rgb)
                    }
                }
            }
        }
        val dir = File("build/preview").apply { mkdirs() }
        ImageIO.write(image, "png", File(dir, "animations.png"))
        File(dir, "animations.txt").writeText(events.joinToString("\n") { "${it.id}: ${it.anim.frames.size} images, ${it.anim.fps} i/s" })
    }
}
