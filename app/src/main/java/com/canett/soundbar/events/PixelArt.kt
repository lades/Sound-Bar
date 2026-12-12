package com.canett.soundbar.events

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Une image de 16x16 LED, dessinée en code. Fond noir : une LED éteinte. */
class Pix(val w: Int = 16, val h: Int = 16) {
    val p = IntArray(w * h) { BLACK }

    fun dot(x: Int, y: Int, c: Int) {
        if (x in 0 until w && y in 0 until h) p[y * w + x] = c
    }

    fun dot(x: Int, y: Int, ch: Char) = dot(x, y, color(ch))

    fun rect(x: Int, y: Int, rw: Int, rh: Int, ch: Char) {
        val c = color(ch)
        for (j in y until y + rh) for (i in x until x + rw) dot(i, j, c)
    }

    /** Un dessin en caractères ; « . » laisse voir ce qu'il y a dessous. */
    fun sprite(x: Int, y: Int, rows: Array<String>) {
        rows.forEachIndexed { j, row ->
            row.forEachIndexed { i, ch -> if (ch != '.') dot(x + i, y + j, color(ch)) }
        }
    }

    fun line(x0: Int, y0: Int, x1: Int, y1: Int, ch: Char) {
        val c = color(ch)
        val steps = maxOf(kotlin.math.abs(x1 - x0), kotlin.math.abs(y1 - y0), 1)
        for (s in 0..steps) {
            val x = x0 + ((x1 - x0) * s.toFloat() / steps).roundToInt()
            val y = y0 + ((y1 - y0) * s.toFloat() / steps).roundToInt()
            dot(x, y, c)
        }
    }

    fun ring(cx: Float, cy: Float, r: Float, ch: Char) {
        for (y in 0 until h) for (x in 0 until w) {
            val d = sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy))
            if (d >= r - 0.5f && d < r + 0.5f) dot(x, y, ch)
        }
    }

    fun disc(cx: Float, cy: Float, r: Float, ch: Char) {
        for (y in 0 until h) for (x in 0 until w) {
            val d = sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy))
            if (d < r) dot(x, y, ch)
        }
    }

    companion object {
        const val BLACK = -0x1000000 // 0xFF000000

        /** Palette un peu adoucie : une LED pleine puissance éblouit. */
        fun color(ch: Char): Int = when (ch) {
            'W' -> 0xFFE0E0E0
            'w' -> 0xFF8A8A8A
            'd' -> 0xFF404040
            'K' -> 0xFF000000
            'R' -> 0xFFFF2A2A
            'r' -> 0xFF8A0E0E
            'O' -> 0xFFFF7A10
            'Y' -> 0xFFFFD020
            'y' -> 0xFFA07800
            'G' -> 0xFF2ED84A
            'g' -> 0xFF0E7A24
            'B' -> 0xFF3A70FF
            'b' -> 0xFF12308A
            'C' -> 0xFF30C8FF
            'c' -> 0xFF0A6A8A
            'P' -> 0xFFFF5AB0
            'p' -> 0xFF9A40FF
            'N' -> 0xFFA86A30
            'n' -> 0xFF5A3412
            'S' -> 0xFFFFB888
            else -> 0xFF000000
        }.toInt()
    }
}

/** [n] images à [fps] images par seconde, chacune dessinée par [draw] (qui reçoit son numéro). */
fun frames(n: Int, fps: Int, draw: Pix.(Int) -> Unit): Anim =
    Anim(16, 16, fps, List(n) { f -> Pix().apply { draw(f) }.p })

/** Les animations des messages, une par événement. */
object Art {
    private val plate = arrayOf(
        "WWWWWWWWWWWWWW",
        ".wWWWWWWWWWWw.",
        "...wwwwwwww...",
    )

    /** Volutes de vapeur : une ligne qui ondule et monte, avec un trou qui grimpe avec elle. */
    private fun Pix.steam(f: Int, xs: IntArray, baseY: Int, height: Int) {
        val wave = intArrayOf(0, 1, 1, 0, -1, -1)
        xs.forEachIndexed { k, x0 ->
            for (j in 0 until height) {
                if ((j + f + k * 2) % 6 == 5) continue
                val y = baseY - j
                dot(x0 + wave[(y + f + k * 3 + 60) % 6], y, if (j < height / 2) 'w' else 'd')
            }
        }
    }

    val trash = frames(8, 6) { f ->
        sprite(3, 7, arrayOf(
            "GGGGGGGGGG",
            "GgGGgGGgGG",
            "GgGGgGGgGG",
            ".GgGGgGgG.",
            ".GgGGgGgG.",
            ".GgGGgGgG.",
            ".GgGGgGgG.",
            ".GGGGGGGG.",
            "..d....d..",
        ))
        val lidY = intArrayOf(5, 5, 5, 4, 2, 2, 4, 5)[f]
        sprite(2, lidY, arrayOf("....gggg....", "GGGGGGGGGGGG"))
        // La mouche, fidèle au poste.
        val fx = intArrayOf(13, 14, 13, 12, 11, 12, 13, 14)[f]
        val fy = intArrayOf(1, 2, 3, 2, 1, 0, 1, 2)[f]
        dot(fx, fy, 'W')
        dot(fx + if (f % 2 == 0) -1 else 1, fy, 'w')
    }

    val recycling = frames(8, 6) { f ->
        val by = intArrayOf(-5, -3, -1, 1, 3, 20, 20, 20)[f]
        sprite(6, by, arrayOf(".G.", ".G.", "GGG", "GCG", "GGG"))
        val lidY = intArrayOf(5, 5, 5, 5, 3, 3, 5, 5)[f]
        sprite(2, lidY, arrayOf("....yyyy....", "YYYYYYYYYYYY"))
        sprite(3, 7, arrayOf(
            "YYYYYYYYYY",
            "YyYYyYYyYY",
            "YyYYyYYyYY",
            ".YyYYyYyY.",
            ".YyYGGyyY.",
            ".YyYGyGyY.",
            ".YyYYGGyY.",
            ".YYYYYYYY.",
            "..d....d..",
        ))
        if (f == 6) {
            dot(1, 2, 'W'); dot(14, 1, 'W'); dot(13, 4, 'w')
        }
    }

    val dinner = frames(8, 5) { f ->
        sprite(1, 11, plate)
        sprite(3, 8, arrayOf("...OOOO...", "..OOGOOO..", ".OOOOOGOO."))
        steam(f, intArrayOf(5, 8, 11), 7, 7)
    }

    val dishes = frames(8, 6) { f ->
        sprite(1, 11, plate)
        val sx = intArrayOf(2, 4, 6, 8, 10, 8, 6, 4)[f]
        sprite(sx, 9, arrayOf("GGGG", "YYYY"))
        val bubbles = intArrayOf(3, 7, 10, 13)
        bubbles.forEachIndexed { k, x ->
            val y = 8 - ((f + k * 3) % 8)
            dot(x, y, if ((f + k) % 3 == 0) 'W' else 'C')
        }
    }

    val laundry = frames(8, 8) { f ->
        rect(2, 1, 12, 15, 'w')
        rect(3, 2, 10, 2, 'd')
        dot(4, 2, 'Y')
        dot(10, 2, if (f % 4 < 2) 'G' else 'd')
        dot(12, 2, 'R')
        disc(8f, 9.5f, 4.6f, 'd')
        disc(8f, 9.5f, 3.4f, 'b')
        ring(8f, 9.5f, 4.2f, 'W')
        val a = f * PI / 4
        dot(8 + (2 * cos(a)).roundToInt(), 9 + (2 * sin(a)).roundToInt(), 'R')
        dot(8 - (2 * cos(a)).roundToInt(), 9 - (2 * sin(a)).roundToInt(), 'Y')
    }

    val bedtime = frames(8, 4) { f ->
        sprite(1, 4, arrayOf(
            "..YYYY..",
            ".YYY....",
            "YYY.....",
            "YY......",
            "YY......",
            "YYY.....",
            ".YYY....",
            "..YYYY..",
        ))
        if (f % 4 != 0) dot(6, 1, 'W')
        if (f % 3 != 1) dot(2, 14, 'w')
        if (f % 2 == 0) dot(14, 14, 'w')
        val y = 10 - f
        val bright = if (f < 5) 'W' else 'w'
        sprite(8, y, arrayOf("WWWW", "..W.", ".W..", "WWWW").map { it.replace('W', bright) }.toTypedArray())
        if (y - 5 >= -2) sprite(13, y - 5, arrayOf("ww", ".w", "ww"))
    }

    val homework = frames(8, 5) { f ->
        rect(2, 1, 10, 15, 'W')
        for (y in intArrayOf(4, 8, 12)) for (x in 3..10) dot(x, y, 'w')
        val written = f * 3 + 3
        var left = written
        var tipX = 3
        var tipY = 4
        for (y in intArrayOf(4, 8, 12)) {
            val n = minOf(left, 8)
            for (x in 3 until 3 + n) dot(x, y, 'b')
            if (n > 0) {
                tipX = 3 + n - 1
                tipY = y
            }
            left -= n
            if (left <= 0) break
        }
        sprite(tipX, tipY - 5, arrayOf(
            "....PP",
            "...YYP",
            "..YYY.",
            ".YYY..",
            "NYY...",
            "d.....",
        ))
    }

    val quiet = frames(6, 3) { f ->
        sprite(1, 4, arrayOf(
            "....ww",
            "...www",
            "wwwwww",
            "wwwwww",
            "wwwwww",
            "wwwwww",
            "...www",
            "....ww",
        ))
        if (f < 2) {
            for (k in 0..2) {
                val x = 9 + 2 * k
                for (y in (7 - k)..(8 + k)) dot(x, y, 'C')
            }
        } else {
            sprite(9, 6, arrayOf("R...R", ".R.R.", "..R..", ".R.R.", "R...R"))
        }
    }

    val telework = frames(12, 6) { f ->
        rect(2, 3, 12, 9, 'w')
        rect(3, 4, 10, 7, 'b')
        dot(7, 3, if (f % 6 < 3) 'G' else 'g')
        rect(1, 12, 14, 1, 'w')
        rect(0, 13, 16, 1, 'd')
        val typed = f * 2
        var left = typed
        var cx = 4
        var cy = 5
        for (y in intArrayOf(5, 7, 9)) {
            val n = minOf(left, 8)
            for (x in 4 until 4 + n) dot(x, y, 'C')
            cx = 4 + n
            cy = y
            left -= n
            if (left <= 0) break
        }
        if (f % 2 == 0) dot(minOf(cx, 11), cy, 'W')
    }

    val away = frames(14, 8) { f ->
        sprite(16 - f, 12, arrayOf("..ww....", ".wwww.ww", "wwwwwwww"))
        sprite(24 - (f * 2) % 32, 1, arrayOf(".dd.", "dddd"))
        sprite(-12 + f * 2, 4, arrayOf(
            "W...........",
            "WW....WW....",
            "WWWWWWWWWWW.",
            "WbWbWbWbWWWW",
            ".WWWWWWWWWW.",
            "....WW......",
        ))
    }

    val birthday = frames(8, 6) { f ->
        for (k in 0 until 6) {
            val x = (k * 5 + 3) % 16
            val y = (f * 2 + k * 3) % 10
            dot(x, y, "RYGCPB"[(k + f) % 6])
        }
        sprite(2, 10, arrayOf(
            "WWWWWWWWWWWW",
            "PWPPWPPWPPWP",
            "PPPPPPPPPPPP",
            "PRPPRPPRPPRP",
            "PPPPPPPPPPPP",
        ))
        rect(1, 15, 14, 1, 'w')
        val candles = intArrayOf(4, 7, 10)
        val colors = charArrayOf('C', 'Y', 'G')
        candles.forEachIndexed { k, x ->
            rect(x, 6, 1, 4, colors[k])
            val flicker = (f + k) % 3
            dot(x, 5, 'Y')
            dot(if (flicker == 1) x + 1 else if (flicker == 2) x - 1 else x, 4, 'O')
        }
    }

    val leaving = frames(8, 6) { f ->
        val shake = if (f % 2 == 0) 0 else 1
        dot(3 + shake, 1, 'Y'); dot(4 + shake, 1, 'Y'); dot(3 + shake, 2, 'Y')
        dot(11 + shake, 1, 'Y'); dot(12 + shake, 1, 'Y'); dot(12 + shake, 2, 'Y')
        ring(7.5f + shake, 8.5f, 6f, 'W')
        dot(7 + shake, 3, 'w'); dot(13 + shake, 8, 'w'); dot(7 + shake, 14, 'w'); dot(2 + shake, 8, 'w')
        line(7 + shake, 8, 7 + shake, 5, 'w')
        val a = f * PI / 4 - PI / 2
        line(7 + shake, 8, 7 + shake + (4 * cos(a)).roundToInt(), 8 + (4 * sin(a)).roundToInt(), 'O')
        dot(7 + shake, 8, 'R')
    }

    val shower = frames(8, 8) { f ->
        rect(1, 0, 1, 3, 'w')
        rect(1, 2, 7, 1, 'w')
        sprite(4, 3, arrayOf("..wwwww..", ".wwwwwww.", ".d.d.d.d."))
        intArrayOf(5, 7, 9, 11).forEachIndexed { k, x ->
            val y = 6 + ((f * 2 + k * 3) % 9)
            dot(x, y, 'C')
            dot(x, y - 1, 'c')
        }
        rect(2, 15, 12, 1, 'w')
    }

    val dog = frames(4, 6) { f ->
        rect(0, 15, 16, 1, 'g')
        val legs = if (f % 2 == 0) {
            arrayOf("..N.N....N.N..", "..N.N....N.N..")
        } else {
            arrayOf("...N.N..N.N...", "..N...N..N..N.")
        }
        sprite(1, 4, arrayOf(
            "..........nn..",
            ".........NNNN.",
            ".........NNKNN",
            ".........NNNNd",
            "..NNNNNNNNNN..",
            "..NNNNNNNNNN..",
            "..NNNNNNNNN...",
        ) + legs)
        if (f % 2 == 0) {
            dot(1, 6, 'N'); dot(0, 5, 'N')
        } else {
            dot(1, 8, 'N'); dot(0, 9, 'N')
        }
        if (f >= 2) dot(14, 8, 'R')
    }

    val plants = frames(10, 5) { f ->
        sprite(0, 1, arrayOf(
            "..BBB...",
            ".B...B..",
            "BBBBBB.b",
            "BBBBBBb.",
            "BBBBBB..",
            ".BBBB...",
        ))
        for (k in 0 until 3) {
            val s = (f + k * 3) % 9
            dot(8 + s / 2, 2 + s, 'C')
        }
        sprite(8, 12, arrayOf("OOOOOOO", ".OOOOO.", ".OOOOO.", "..OOO.."))
        rect(8, 12, 7, 1, 'n')
        val height = 1 + minOf(f / 2, 4)
        for (j in 1..height) dot(11, 12 - j, 'G')
        dot(10, 12 - height, 'G')
        dot(12, 12 - height, 'G')
        if (height >= 3) dot(12, 10, 'g')
    }

    val windows = frames(8, 5) { f ->
        rect(3, 1, 10, 11, 'w')
        rect(4, 2, 3, 4, 'b'); rect(9, 2, 3, 4, 'b')
        rect(4, 7, 3, 4, 'b'); rect(9, 7, 3, 4, 'b')
        rect(7, 2, 2, 9, 'w')
        for ((k, x) in intArrayOf(5, 10, 6, 11).withIndex()) {
            val y = 2 + ((f + k * 2) % 9)
            if (y in 2..10 && y != 6) dot(x, y, 'W')
        }
        for (x in 2..13) dot(x, 13, if (x % 2 == 0) 'R' else 'r')
        for (x in 2..13) dot(x, 14, 'R')
        if (f % 2 == 0) { dot(4, 12, 'O'); dot(9, 12, 'O') } else { dot(6, 12, 'O'); dot(11, 12, 'O') }
    }

    val parcel = frames(6, 6) { f ->
        val dy = intArrayOf(0, -1, -2, -1, 0, 0)[f]
        if (f % 3 != 2) sprite(6, 0, arrayOf("GGGG", ".GG."))
        rect(4 + if (dy < -1) 1 else 0, 15, if (dy < -1) 8 else 10, 1, 'd')
        sprite(3, 7 + dy, arrayOf(
            "nnnnYYnnnn",
            "NNNNYYNNNN",
            "NNNNYYNNNN",
            "NNNNYYNNNN",
            "NWWNYYNNNN",
            "NNNNYYNNNN",
            "NNNNYYNNNN",
            "NNNNYYNNNN",
        ))
    }

    val coffee = frames(8, 5) { f ->
        rect(1, 14, 14, 1, 'w')
        rect(3, 7, 8, 7, 'W')
        rect(4, 7, 6, 1, 'n')
        sprite(11, 8, arrayOf("WW.", "..W", "..W", "WW."))
        steam(f, intArrayOf(5, 8), 6, 6)
    }

    private val bigHeart = arrayOf(
        ".RRR...RRR.",
        "RPRRR.RRRRR",
        "RRRRRRRRRRR",
        "RRRRRRRRRRR",
        ".RRRRRRRRR.",
        "..RRRRRRR..",
        "...RRRRR...",
        "....RRR....",
        ".....R.....",
    )
    private val smallHeart = arrayOf(
        ".RR...RR.",
        "RPRR.RRRR",
        "RRRRRRRRR",
        ".RRRRRRR.",
        "..RRRRR..",
        "...RRR...",
        "....R....",
    )

    val love = frames(6, 6) { f ->
        if (f == 0 || f == 2) sprite(2, 3, bigHeart) else sprite(3, 5, smallHeart)
        if (f >= 3) dot(14, 9 - f, 'P')
    }

    val bravo = frames(8, 6) { f ->
        sprite(2, 3, arrayOf(
            "..YYYYYYYY..",
            "Y.YWYYYYYY.Y",
            "Y.YWYYYYYY.Y",
            ".YYYYYYYYYY.",
            "...YYYYYY...",
            "....YYYY....",
            ".....yy.....",
            ".....yy.....",
            "....yyyy....",
            "...yyyyyy...",
        ))
        val spots = arrayOf(intArrayOf(1, 1), intArrayOf(14, 2), intArrayOf(13, 11), intArrayOf(1, 10))
        val s = spots[f % 4]
        dot(s[0], s[1], 'W')
        dot(s[0] - 1, s[1], 'w'); dot(s[0] + 1, s[1], 'w')
        dot(s[0], s[1] - 1, 'w'); dot(s[0], s[1] + 1, 'w')
    }

    val rain = frames(8, 8) { f ->
        sprite(1, 1, arrayOf(
            ".....www......",
            "...wwwwwww....",
            ".wwwwwwwwwwww.",
            "wwwwwwwwwwwwww",
            ".wwwwwwwwwwww.",
        ))
        intArrayOf(3, 6, 9, 12).forEachIndexed { k, x ->
            val y = 7 + ((f + k * 2) % 8)
            dot(x, y, 'C')
            dot(x, y + 1, 'c')
        }
    }

    val custom = frames(8, 4) { f ->
        sprite(1, 2, arrayOf(
            ".WWWWWWWWWWWW.",
            "W............W",
            "W............W",
            "W............W",
            "W............W",
            "W............W",
            ".WWWWWWWWWWWW.",
            "...WW.........",
            "...W..........",
        ))
        val shown = f % 4
        for (k in 0 until shown) rect(4 + k * 3, 5, 2, 2, 'O')
    }
}
