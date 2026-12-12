package com.canett.soundbar

import com.canett.soundbar.backdrops.Backdrops
import com.canett.soundbar.backdrops.CompactAnim
import com.canett.soundbar.bar.StatusStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Les fonds animés : chaque fichier relu comme le firmware rend exactement les images voulues,
 * reste assez petit pour partir vite en Wi-Fi, et la planche des fonds est dessinée
 * (build/preview/backdrops.png, publiée avec l'APK).
 */
class BackdropTest {

    @Test
    fun everyBackdropRoundTripsThroughTheFirmwareReader() {
        val report = StringBuilder()
        for (b in Backdrops.all) for (v in 0 until b.variants) {
            val anim = b.anim(v)
            val name = "${b.id}/$v"
            assertEquals(name, 72, anim.width)
            assertEquals(name, 16, anim.height)
            val bytes = CompactAnim.encode(anim)
            val decoded = FirmwareAnim.decode(bytes)
            assertEquals(name, anim.frames.size, decoded.frames.size)
            assertEquals(name, Backdrops.FPS, decoded.fps)
            anim.frames.forEachIndexed { i, frame ->
                for (p in frame.indices) {
                    if ((frame[p] or -0x1000000) != decoded.frames[i][p]) {
                        throw AssertionError("$name : image $i, pixel $p différent")
                    }
                }
            }
            // Au-delà, l'envoi en Wi-Fi ferait attendre le fond plusieurs secondes.
            assertTrue("$name pèse ${bytes.size} octets", bytes.size < 160_000)
            report.append("$name : ${anim.frames.size} images, ${bytes.size / 1024} Ko\n")
        }
        File("build/preview").apply { mkdirs() }.resolve("backdrops.txt").writeText(report.toString())
    }

    @Test
    fun loopsHaveNoJump() {
        // La dernière image ne doit pas trancher plus sur la première que deux images voisines entre elles.
        for (b in Backdrops.all) {
            val f = b.anim(b.defaultVariant).frames
            fun distance(a: IntArray, c: IntArray): Long {
                var d = 0L
                for (i in a.indices) for (s in intArrayOf(16, 8, 0)) d += kotlin.math.abs(((a[i] shr s) and 0xFF) - ((c[i] shr s) and 0xFF))
                return d
            }
            val steps = (1 until f.size).map { distance(f[it - 1], f[it]) }
            val wrap = distance(f.last(), f.first())
            assertTrue("${b.id} : saut de boucle $wrap pour au plus ${steps.max()}", wrap <= steps.max() * 1.5 + 1000)
        }
    }

    @Test
    fun statusStreamGivesWheelButtonsAndVolume() {
        fun varint(out: ByteArrayOutputStream, v: Long) {
            var x = v
            while (x >= 0x80) {
                out.write(((x and 0x7F) or 0x80).toInt())
                x = x ushr 7
            }
            out.write(x.toInt())
        }
        fun message(field: Int, body: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            varint(out, (field shl 3 or 2).toLong())
            varint(out, body.size.toLong())
            out.write(body)
            return out.toByteArray()
        }
        fun number(field: Int, v: Long): ByteArray {
            val out = ByteArrayOutputStream()
            varint(out, (field shl 3).toLong())
            varint(out, v)
            return out.toByteArray()
        }
        val wheelDown = message(2, message(11, message(3, number(1, 1)))) // zigzag 1 = -1
        val wheelUp = message(2, message(11, message(3, number(1, 2)))) // zigzag 2 = +1
        val okPress = message(2, message(11, message(1, ByteArray(0)))) // tout à zéro : OK, appui
        val backRelease = message(2, message(11, message(1, number(1, 1) + number(2, 1))))
        val slider = message(2, message(11, message(2, number(1, 3))))
        val volume = message(2, message(4, number(1, 42)))
        val screen = message(2, message(10, ByteArray(300) { 7 })) // image d'écran : ignorée
        val timestamp = byteArrayOf(0x09) + ByteArray(8)
        val signals = StatusStream.parse(timestamp + screen + wheelDown + wheelUp + okPress + backRelease + slider + volume)
        assertEquals(
            listOf(
                StatusStream.Signal.Wheel(-1),
                StatusStream.Signal.Wheel(1),
                StatusStream.Signal.Button(StatusStream.OK, true),
                StatusStream.Signal.Button(StatusStream.BACK, false),
                StatusStream.Signal.Slider(3),
                StatusStream.Signal.Volume(42),
            ),
            signals,
        )
        // Un message tronqué ne fait rien planter.
        assertTrue(StatusStream.parse(wheelUp.copyOf(wheelUp.size - 1)).isEmpty())
    }

    @Test
    fun drawContactSheet() {
        val scale = 5
        val columns = 6
        val cw = 72 * scale + 6
        val ch = 16 * scale + 6
        val rows = Backdrops.all.sumOf { it.variants }
        val width = columns * cw + 6
        val height = rows * ch + 6
        val image = IntArray(width * height)
        var row = 0
        for (b in Backdrops.all) for (v in 0 until b.variants) {
            val frames = b.anim(v).frames
            for (c in 0 until columns) {
                val frame = frames[c * frames.size / columns]
                for (y in 0 until 16) for (x in 0 until 72) {
                    val px = frame[y * 72 + x] and 0xFFFFFF
                    val rgb = if (px == 0) 0x0C0C0C else px
                    for (dy in 0 until scale - 1) for (dx in 0 until scale - 1) {
                        image[(6 + row * ch + y * scale + dy) * width + 6 + c * cw + x * scale + dx] = rgb
                    }
                }
            }
            row++
        }
        File("build/preview").apply { mkdirs() }.resolve("backdrops.png").writeBytes(TestPng.encode(image, width, height))
    }
}
