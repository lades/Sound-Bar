package com.canett.soundbar.backdrops

import com.canett.soundbar.events.Anim
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Ce que la molette change, en mode réglage, sur un fond donné. */
enum class Tune { LEVEL, COLOR, SPEED }

/**
 * Un fond animé plein écran (72 x 16), en boucle sans à-coup, décliné en [variants] variantes :
 * intensité du feu, couleurs de la lave, vitesse des étoiles…
 */
class Backdrop(
    val id: String,
    val tune: Tune,
    val variants: Int,
    val defaultVariant: Int,
    private val draw: (Int) -> Anim,
) {
    fun anim(variant: Int): Anim = Backdrops.cached(this, variant.coerceIn(0, variants - 1), draw)

    fun file(variant: Int): String = "bg_${id}_${variant.coerceIn(0, variants - 1)}.anim"
}

/**
 * Les fonds, dessinés en code et calculés à l'avance image par image, comme le font les applis
 * de la boutique BUSY qui les ont inspirés (Fireplace, Lava Lamp, Chaosbox) ; la barre les rejoue.
 */
object Backdrops {
    const val W = 72
    const val H = 16
    const val FPS = 12
    const val NONE = "none"

    val all: List<Backdrop> by lazy {
        listOf(
            Backdrop("fire", Tune.LEVEL, 5, 2) { fire(it) },
            Backdrop("lava", Tune.COLOR, 5, 0) { lava(it) },
            Backdrop("eq", Tune.COLOR, 5, 0) { equalizer(it) },
            Backdrop("waves", Tune.COLOR, 5, 0) { waves(it) },
            Backdrop("aurora", Tune.COLOR, 5, 0) { aurora(it) },
            Backdrop("plasma", Tune.COLOR, 5, 0) { plasma(it) },
            Backdrop("vinyl", Tune.COLOR, 5, 0) { vinyl(it) },
            Backdrop("stars", Tune.SPEED, 5, 1) { stars(it) },
        )
    }

    fun byId(id: String): Backdrop? = all.firstOrNull { it.id == id }

    // Une dizaine d'animations gardées en mémoire (chacune pèse quelques centaines de Ko).
    private val cache = object : LinkedHashMap<String, Anim>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Anim>?) = size > 10
    }

    internal fun cached(b: Backdrop, v: Int, draw: (Int) -> Anim): Anim {
        val key = "${b.id}/$v"
        synchronized(cache) { cache[key]?.let { return it } }
        val anim = draw(v)
        synchronized(cache) { cache[key] = anim }
        return anim
    }

    // ---------------------------------------------------------------- outils

    /** Image en virgule flottante, canaux 0..255, qu'on additionne puis qu'on borne. */
    private class Img {
        val r = FloatArray(W * H)
        val g = FloatArray(W * H)
        val b = FloatArray(W * H)

        fun add(x: Int, y: Int, c: Int, k: Float = 1f) {
            if (x !in 0 until W || y !in 0 until H || k <= 0f) return
            val i = y * W + x
            r[i] += ((c shr 16) and 0xFF) * k
            g[i] += ((c shr 8) and 0xFF) * k
            b[i] += (c and 0xFF) * k
        }

        fun set(x: Int, y: Int, c: Int) {
            if (x !in 0 until W || y !in 0 until H) return
            val i = y * W + x
            r[i] = ((c shr 16) and 0xFF).toFloat()
            g[i] = ((c shr 8) and 0xFF).toFloat()
            b[i] = (c and 0xFF).toFloat()
        }

        /** Mélange vers [c] dans la proportion [k]. */
        fun over(x: Int, y: Int, c: Int, k: Float) {
            if (x !in 0 until W || y !in 0 until H) return
            val a = k.coerceIn(0f, 1f)
            val i = y * W + x
            r[i] += (((c shr 16) and 0xFF) - r[i]) * a
            g[i] += (((c shr 8) and 0xFF) - g[i]) * a
            b[i] += ((c and 0xFF) - b[i]) * a
        }

        /**
         * Pixels finis. Une LED pleine puissance éblouit : tout est ramené sous [CEILING].
         * Les valeurs très faibles sont éteintes (une LED à peine allumée scintille) et les autres
         * arrondies par pas de 2, ce qui raccourcit nettement les fichiers sans se voir.
         */
        fun pixels(): IntArray = IntArray(W * H) { i ->
            -0x1000000 or (level(r[i]) shl 16) or (level(g[i]) shl 8) or level(b[i])
        }

        /** Pixels ramenés aux couleurs d'une palette (après le même plafond de luminosité). */
        fun pixels(palette: Indexed): IntArray = IntArray(W * H) { i ->
            palette.nearest(min(r[i], 255f) * CEILING / 255f, min(g[i], 255f) * CEILING / 255f, min(b[i], 255f) * CEILING / 255f)
        }

        private fun level(v: Float): Int {
            val c = min(v, 255f) * CEILING / 255f
            return if (c < 3f) 0 else (c.roundToInt() and 0xFE)
        }
    }

    private const val CEILING = 225f

    /** Le même traitement que [Img.pixels], pour une couleur seule. */
    private fun finish(c: Int): Int {
        fun ch(s: Int): Int {
            val v = ((c shr s) and 0xFF) * CEILING / 255f
            return if (v < 3f) 0 else (v.roundToInt() and 0xFE)
        }
        return -0x1000000 or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /**
     * Palette d'au plus 48 couleurs, chacune retouchée d'un cheveu pour tomber dans sa propre case
     * de la table des 64 couleurs récentes du décodeur QOI : une fois vue dans l'image, une couleur
     * ne coûte plus qu'un octet. Les fonds riches (feu, lave, plasma) y gagnent des deux tiers.
     */
    private class Indexed(source: IntArray, finished: Boolean = false) {
        val colors: IntArray

        init {
            val used = HashSet<Int>()
            val out = ArrayList<Int>()
            for (c in source) {
                val f = if (finished) c else finish(c)
                var picked = f
                search@ for (dg in intArrayOf(0, 2, -2, 4, -4, 6, -6)) {
                    for (db in intArrayOf(0, 2, -2, 4, -4, 6, -6, 8, -8, 10, -10)) {
                        val g = ((f shr 8) and 0xFF) + dg
                        val b = (f and 0xFF) + db
                        if (g !in 0..254 || b !in 0..254) continue
                        val cand = (f and 0xFFFF0000.toInt()) or (g shl 8) or b
                        if (f == -0x1000000 && cand != f) continue // le noir reste noir
                        if (CompactAnim.hash(cand) !in used && cand !in out) {
                            picked = cand
                            break@search
                        }
                    }
                }
                used += CompactAnim.hash(picked)
                out += picked
            }
            colors = out.toIntArray()
        }

        val size get() = colors.size

        fun at(t: Float): Int = colors[(t.coerceIn(0f, 1f) * (size - 1)).roundToInt()]

        fun cyclic(t: Float): Int = colors[Math.floorMod(floor(t * size).toInt(), size)]

        /** La couleur de la palette la plus proche (distance pondérée comme l'œil). */
        fun nearest(r: Float, g: Float, b: Float): Int {
            var best = colors[0]
            var bestD = Float.MAX_VALUE
            for (c in colors) {
                val dr = ((c shr 16) and 0xFF) - r
                val dg = ((c shr 8) and 0xFF) - g
                val db = (c and 0xFF) - b
                val d = 3 * dr * dr + 4 * dg * dg + 2 * db * db
                if (d < bestD) {
                    bestD = d
                    best = c
                }
            }
            return best
        }
    }

    /** [n] couleurs prises le long d'un dégradé. */
    private fun samples(ramp: Ramp, n: Int, cyclic: Boolean = false): IntArray =
        IntArray(n) { ramp.at(if (cyclic) it / n.toFloat() else it / (n - 1f)) }

    private fun rgb(r: Int, g: Int, b: Int): Int = -0x1000000 or (r shl 16) or (g shl 8) or b

    private fun mix(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        fun ch(s: Int) = ((((a shr s) and 0xFF) * (1 - k)) + (((b shr s) and 0xFF) * k)).roundToInt()
        return rgb(ch(16), ch(8), ch(0))
    }

    private fun scale(c: Int, k: Float): Int {
        fun ch(s: Int) = (((c shr s) and 0xFF) * k).roundToInt().coerceIn(0, 255)
        return rgb(ch(16), ch(8), ch(0))
    }

    /** Teinte (0..1, cyclique) en couleur vive. */
    private fun hue(h: Float, s: Float = 1f, v: Float = 1f): Int {
        val x = ((h % 1f) + 1f) % 1f * 6f
        val i = floor(x).toInt()
        val f = x - i
        val p = v * (1 - s)
        val q = v * (1 - s * f)
        val t = v * (1 - s * (1 - f))
        val (r, g, b) = when (i) {
            0 -> Triple(v, t, p)
            1 -> Triple(q, v, p)
            2 -> Triple(p, v, t)
            3 -> Triple(p, q, v)
            4 -> Triple(t, p, v)
            else -> Triple(v, p, q)
        }
        return rgb((r * 255).roundToInt(), (g * 255).roundToInt(), (b * 255).roundToInt())
    }

    /** Dégradé par paliers ; [cyclic] : la fin rejoint le début. */
    private class Ramp(private val colors: IntArray, private val cyclic: Boolean = false) {
        fun at(t: Float): Int {
            val n = colors.size
            if (cyclic) {
                val x = (((t % 1f) + 1f) % 1f) * n
                val i = floor(x).toInt() % n
                return mix(colors[i], colors[(i + 1) % n], x - floor(x))
            }
            val x = t.coerceIn(0f, 1f) * (n - 1)
            val i = min(floor(x).toInt(), n - 2)
            return mix(colors[i], colors[i + 1], x - i)
        }
    }

    private fun ramp(vararg c: Int) = Ramp(c)
    private fun cycle(vararg c: Int) = Ramp(c, cyclic = true)

    /** Hasard reproductible : toujours le même nombre pour les mêmes arguments (0..1). */
    private fun hash(a: Int, b: Int = 0, c: Int = 0): Float {
        var h = a * 374761393 + b * 668265263 + c * 1274126177 + 0x5bd1e995
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        h *= 0x27d4eb2d
        h = h xor (h ushr 15)
        return (h and 0xFFFFFF) / 16777215f
    }

    /** Bruit lisse en une dimension, périodique de [period] (en pas du réseau). */
    private fun loopNoise(seed: Int, x: Float, period: Int): Float {
        val i = floor(x).toInt()
        val f = x - i
        val s = f * f * (3 - 2 * f)
        val a = hash(seed, Math.floorMod(i, period))
        val b = hash(seed, Math.floorMod(i + 1, period))
        return a + (b - a) * s
    }

    private fun wave(cycles: Float, t: Int, period: Int, phase: Float = 0f): Float =
        sin(2 * PI.toFloat() * (cycles * t / period + phase))

    private fun frac(x: Float) = x - floor(x)

    private fun loop(frames: Int, draw: Img.(Int) -> Unit): Anim =
        Anim(W, H, FPS, List(frames) { t -> Img().apply { draw(t) }.pixels() })

    /**
     * Comme [loop], puis toutes les images sont ramenées à une palette commune de [n] couleurs,
     * choisie par découpe médiane sur les couleurs réellement employées : les pixels qui ne
     * bougent presque pas deviennent identiques d'une image à l'autre et ne sont plus renvoyés.
     */
    private fun loopQuantized(frames: Int, n: Int, draw: Img.(Int) -> Unit): Anim {
        val images = List(frames) { t -> Img().apply { draw(t) }.pixels() }
        val palette = Indexed(medianCut(images, n), finished = true)
        return Anim(W, H, FPS, images.map { f -> IntArray(f.size) { i -> palette.nearest(f[i]) } })
    }

    private fun Indexed.nearest(c: Int): Int =
        nearest(((c shr 16) and 0xFF).toFloat(), ((c shr 8) and 0xFF).toFloat(), (c and 0xFF).toFloat())

    /** Découpe médiane : on coupe en deux, au milieu de ses pixels, la boîte de couleurs la plus étendue. */
    private fun medianCut(images: List<IntArray>, n: Int): IntArray {
        val counts = HashMap<Int, Int>()
        for (f in images) for (c in f) counts[c] = (counts[c] ?: 0) + 1
        val black = -0x1000000
        counts.remove(black)
        if (counts.isEmpty()) return intArrayOf(black)
        class Box(val colors: List<Int>) {
            fun channel(c: Int, k: Int) = (c shr (16 - 8 * k)) and 0xFF
            val ranges = IntArray(3) { k -> colors.maxOf { channel(it, k) } - colors.minOf { channel(it, k) } }
            val weight = colors.sumOf { counts.getValue(it) }.toLong()
            val score = ranges.max() * kotlin.math.sqrt(weight.toDouble())
        }
        val boxes = mutableListOf(Box(counts.keys.toList()))
        while (boxes.size < n - 1) {
            val box = boxes.filter { it.colors.size > 1 }.maxByOrNull { it.score } ?: break
            val k = box.ranges.indices.maxBy { box.ranges[it] }
            val sorted = box.colors.sortedBy { box.channel(it, k) }
            var acc = 0L
            var cut = 1
            for ((i, c) in sorted.withIndex()) {
                acc += counts.getValue(c)
                if (acc * 2 >= box.weight) {
                    cut = (i + 1).coerceIn(1, sorted.size - 1)
                    break
                }
            }
            boxes.remove(box)
            boxes += Box(sorted.subList(0, cut))
            boxes += Box(sorted.subList(cut, sorted.size))
        }
        val out = ArrayList<Int>()
        out += black
        for (box in boxes) {
            var r = 0L
            var g = 0L
            var b = 0L
            for (c in box.colors) {
                val w = counts.getValue(c)
                r += ((c shr 16) and 0xFF) * w.toLong()
                g += ((c shr 8) and 0xFF) * w.toLong()
                b += (c and 0xFF) * w.toLong()
            }
            out += rgb((r / box.weight).toInt(), (g / box.weight).toInt(), (b / box.weight).toInt())
        }
        return out.toIntArray()
    }

    // ---------------------------------------------------------------- feu

    private val flame by lazy {
        Indexed(samples(ramp(
            rgb(0, 0, 0), rgb(50, 4, 0), rgb(150, 18, 0), rgb(220, 60, 0),
            rgb(245, 130, 10), rgb(252, 195, 50), rgb(255, 235, 140), rgb(255, 250, 225),
        ), 24))
    }

    /**
     * Un feu de bois. Chaque case reprend la chaleur de la case du dessous, décalée au hasard
     * d'une colonne et un peu refroidie : les flammes montent, ondulent et se détachent en
     * langues. Deux rangées de braises, cachées sous l'écran, nourrissent le tout. L'écran ne
     * dépend que des dernières braises, qui reviennent en boucle : l'animation boucle exactement.
     * Le niveau (1 à 5) règle le refroidissement, donc la hauteur des flammes.
     */
    private fun fire(level: Int): Anim {
        val period = 96
        val rows = H + 2
        val cooling = floatArrayOf(0.15f, 0.11f, 0.08f, 0.062f, 0.05f)[level]
        var heat = Array(rows) { FloatArray(W) }
        var next = Array(rows) { FloatArray(W) }
        val out = ArrayList<IntArray>(period)
        val warm = 3 * rows
        for (step in 0 until warm + period) {
            val t = step % period
            for (x in 0 until W) {
                // Foyers (lents, répartis en travers) et braises qui crépitent (rapides).
                val spots = loopNoise(11, x / 4f, W / 4)
                val dance = loopNoise(19 + x / 3, t / 4f, period / 4)
                val crackle = hash(x, t, 5)
                val fuel = (0.35f + 0.45f * spots + 0.45f * dance) * (0.8f + 0.4f * crackle)
                heat[rows - 1][x] = fuel
                heat[rows - 2][x] = fuel
            }
            for (y in 0 until rows - 2) {
                for (x in 0 until W) {
                    val drift = (hash(x, y, t + 7919) * 3f).toInt() - 1
                    val from = heat[y + 1][Math.floorMod(x + drift, W)]
                    val around = (heat[y + 1][Math.floorMod(x - 1, W)] + heat[y + 1][Math.floorMod(x + 1, W)] + heat[y + 2][x]) / 3f
                    // Refroidissement irrégulier, en partie par colonnes : des trous entre les langues.
                    val cool = cooling * (1.1f * hash(x, y, t) + 0.9f * hash(x, t, 3))
                    next[y][x] = max(0f, 0.72f * from + 0.28f * around - cool)
                }
            }
            for (x in 0 until W) {
                next[rows - 1][x] = heat[rows - 1][x]
                next[rows - 2][x] = heat[rows - 2][x]
            }
            val swap = heat
            heat = next
            next = swap
            if (step >= warm) {
                out += IntArray(W * H) { i -> flame.at(heat[i / W][i % W] * 0.95f) }
            }
        }
        return Anim(W, H, FPS, out)
    }

    // ---------------------------------------------------------------- lave

    private class Wax(val core: Int, val edge: Int, val liquid: Int)

    private val waxes = arrayOf(
        Wax(rgb(255, 190, 60), rgb(225, 50, 10), rgb(46, 0, 24)),
        Wax(rgb(255, 240, 130), rgb(235, 150, 0), rgb(0, 26, 34)),
        Wax(rgb(210, 255, 110), rgb(60, 190, 20), rgb(0, 10, 44)),
        Wax(rgb(170, 245, 255), rgb(20, 110, 235), rgb(18, 0, 44)),
        Wax(rgb(255, 160, 235), rgb(205, 30, 165), rgb(22, 0, 52)),
    )

    /** Lampe à lave : des bulles de cire montent, s'étirent, redescendent dans le bain chauffé par le bas. */
    private fun lava(variant: Int): Anim {
        val period = 192
        val wax = waxes[variant]
        val n = 7
        val x0 = FloatArray(n) { 6f + it * 10f + (hash(it, 3) - 0.5f) * 5f }
        val rad = FloatArray(n) { 2.5f + hash(it, 7) * 1.3f }
        val climb = IntArray(n) { if (it % 3 == 1) 2 else 1 }
        val phase = FloatArray(n) { hash(it, 11) }
        val sway = FloatArray(n) { hash(it, 13) }
        return loopQuantized(period, 40) { t ->
            val bx = FloatArray(n)
            val by = FloatArray(n)
            for (i in 0 until n) {
                by[i] = 7.5f + 10.5f * wave(climb[i].toFloat(), t, period, phase[i])
                bx[i] = x0[i] + 2.5f * wave(1f, t, period, sway[i])
            }
            for (y in 0 until H) for (x in 0 until W) {
                var f = 1.5f * exp((y - 16.2f) / 1.4f) + 0.6f * exp(-(y + 1.2f) / 1.1f)
                for (i in 0 until n) {
                    val dx = (x - bx[i]) * 0.8f
                    val dy = y - by[i]
                    f += rad[i] * rad[i] / (dx * dx + dy * dy + 0.6f)
                }
                val heater = 0.7f + 0.4f * y / (H - 1)
                val liquid = scale(wax.liquid, 0.8f + 0.5f * y / (H - 1))
                set(x, y, liquid)
                add(x, y, wax.edge, 0.12f * min(f, 1f))
                if (f > 0.85f) {
                    val inside = scale(mix(wax.edge, wax.core, ((f - 1f) / 1.6f).coerceIn(0f, 1f)), heater)
                    over(x, y, inside, (f - 0.85f) / 0.2f)
                }
            }
        }
    }

    // ---------------------------------------------------------------- égaliseur

    private val eqPalettes = arrayOf(
        { _: Int, h: Float -> ramp(rgb(30, 210, 60), rgb(40, 230, 60), rgb(230, 220, 30), rgb(255, 70, 30)).at(h) },
        { bar: Int, h: Float -> hue(bar / 18f, 0.95f, 0.55f + 0.45f * h) },
        { _: Int, h: Float -> ramp(rgb(10, 40, 200), rgb(20, 150, 255), rgb(150, 235, 255), rgb(240, 250, 255)).at(h) },
        { _: Int, h: Float -> ramp(rgb(110, 20, 180), rgb(230, 40, 150), rgb(255, 120, 40), rgb(255, 220, 60)).at(h) },
        { bar: Int, h: Float -> mix(if (bar % 2 == 0) rgb(255, 40, 200) else rgb(30, 230, 255), rgb(255, 255, 255), h * h * 0.6f) },
    )

    /** Égaliseur : 18 barres qui sautent sur une pulsation à 120 battements par minute, avec leurs crêtes qui retombent. */
    private fun equalizer(variant: Int): Anim {
        val period = 96
        val bars = 18
        val paint = eqPalettes[variant]
        val level = FloatArray(bars)
        val peak = FloatArray(bars)
        val out = ArrayList<IntArray>(period)
        for (step in 0 until period * 3) {
            val t = step % period
            val kick = exp(-(t % 6) / 1.5f)
            val snare = exp(-((t + 6) % 12) / 2f)
            for (i in 0 until bars) {
                val f = i / (bars - 1f)
                val melody = 0.5f + 0.5f * wave((1 + i % 4).toFloat(), t, period, hash(i, 1))
                val air = loopNoise(40 + i, t / 2f, period / 2)
                var target = 1.5f +
                    9.5f * kick * (1 - f).pow(1.6f) +
                    5f * snare * exp(-((f - 0.55f) * (f - 0.55f)) / 0.04f) +
                    4.5f * melody * (0.4f + 0.6f * sin(PI.toFloat() * f)) +
                    3.5f * air * f
                target = target.coerceIn(0.5f, H.toFloat())
                level[i] = max(target, level[i] - 1.3f)
                peak[i] = if (level[i] >= peak[i]) level[i] else max(level[i], peak[i] - 0.3f)
            }
            if (step < period * 2) continue
            val img = Img()
            for (i in 0 until bars) {
                val full = floor(level[i]).toInt()
                val part = level[i] - full
                for (dx in 0 until 3) {
                    val x = i * 4 + 1 + dx
                    for (j in 0 until full) img.set(x, H - 1 - j, paint(i, j / (H - 1f)))
                    if (part > 0.15f) img.set(x, H - 1 - full, scale(paint(i, full / (H - 1f)), part))
                    val cap = floor(peak[i]).toInt()
                    if (cap > full && cap < H) img.set(x, H - 1 - cap, mix(paint(i, 1f), rgb(255, 255, 255), 0.5f))
                }
            }
            out += img.pixels()
        }
        return Anim(W, H, FPS, out)
    }

    // ---------------------------------------------------------------- ondes

    private val waveColors = arrayOf(
        intArrayOf(rgb(30, 230, 255), rgb(255, 40, 200), rgb(140, 70, 255)),
        intArrayOf(rgb(40, 255, 90), rgb(20, 160, 60), rgb(170, 255, 170)),
        intArrayOf(rgb(255, 200, 40), rgb(255, 110, 20), rgb(230, 30, 20)),
        intArrayOf(0, 0, 0), // arc-en-ciel, calculé
        intArrayOf(rgb(40, 120, 255), rgb(40, 230, 255), rgb(220, 240, 255)),
    )

    /** Ondes : trois traces lumineuses qui ondulent et se croisent, comme sur un oscilloscope. */
    private fun waves(variant: Int): Anim {
        val period = 96
        val freq = floatArrayOf(1f, 2f, 3f)
        val speed = floatArrayOf(2f, -3f, 4f)
        val amp = floatArrayOf(5.2f, 3.6f, 2.4f)
        return loopQuantized(period, 40) { t ->
            for (k in 0 until 3) {
                val a = amp[k] * (0.65f + 0.35f * wave(1f + k, t, period, k * 0.3f))
                fun yAt(x: Float) = 7.5f + a * sin(2 * PI.toFloat() * (freq[k] * x / W + speed[k] * t / period + k * 0.17f))
                val samples = FloatArray(W * 4 + 1) { yAt(it / 4f) }
                for (x in 0 until W) {
                    val color = if (variant == 3) hue(x / W.toFloat() + t / period.toFloat() + k * 0.33f) else waveColors[variant][k]
                    for (y in 0 until H) {
                        var d = 99f
                        val from = max(0, (x - 1) * 4)
                        val to = min(samples.size - 1, (x + 1) * 4)
                        for (s in from..to) d = min(d, hypot(x - s / 4f, (y - samples[s]) * 1.0f))
                        val core = exp(-d * d / 0.30f)
                        val glow = 0.22f * exp(-d * d / 2.2f)
                        add(x, y, color, core + glow)
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- aurore

    private val auroraRamps = arrayOf(
        ramp(rgb(70, 255, 150), rgb(20, 200, 170), rgb(90, 60, 220), rgb(150, 30, 200)),
        ramp(rgb(120, 255, 120), rgb(40, 230, 110), rgb(20, 170, 120), rgb(10, 90, 100)),
        ramp(rgb(255, 120, 200), rgb(230, 50, 180), rgb(150, 40, 230), rgb(80, 30, 200)),
        ramp(rgb(150, 250, 255), rgb(40, 200, 255), rgb(30, 90, 255), rgb(60, 20, 200)),
        ramp(rgb(60, 255, 120), rgb(200, 220, 60), rgb(255, 60, 60), rgb(180, 20, 70)),
    )

    /** Aurore boréale : des rideaux de lumière ondulent au-dessus des sapins, sous les étoiles. */
    private fun aurora(variant: Int): Anim {
        val period = 120
        val colors = auroraRamps[variant]
        // Sapins : triangles posés sur le sol.
        val ground = IntArray(W) { H }
        var x = 0
        var k = 0
        while (x < W) {
            val height = 3 + (hash(k, 21) * 4).toInt()
            val half = (height + 1) / 2
            val cx = x + half
            for (dx in -half..half) {
                val xx = cx + dx
                if (xx !in 0 until W) continue
                val top = H - height + abs(dx) * 2
                ground[xx] = min(ground[xx], max(top, H - height))
            }
            x += height + (hash(k, 23) * 3).toInt()
            k++
        }
        for (xx in 0 until W) ground[xx] = min(ground[xx], H - 1)
        val stars = List(16) { Triple((hash(it, 31) * W).toInt(), (hash(it, 32) * 7).toInt(), hash(it, 33)) }
        return loopQuantized(period, 40) { t ->
            for (y in 0 until H) for (xx in 0 until W) set(xx, y, mix(rgb(0, 0, 10), rgb(2, 8, 26), y / (H - 1f)))
            for ((sx, sy, p) in stars) {
                val tw = 0.5f + 0.5f * wave((1 + (p * 3).toInt()).toFloat(), t, period, p)
                add(sx, sy, rgb(200, 210, 255), 0.25f + 0.45f * tw)
            }
            for (xx in 0 until W) {
                val base = 10.5f + 1.6f * sin(2 * PI.toFloat() * (xx / 34f + t / period.toFloat())) +
                    1.1f * sin(2 * PI.toFloat() * (xx / 14f - 2f * t / period))
                var bright = 0.55f + 0.3f * sin(2 * PI.toFloat() * (xx / 26f + t / period.toFloat() + 0.2f)) +
                    0.2f * sin(2 * PI.toFloat() * (xx / 11f - 2f * t / period))
                bright *= 0.75f + 0.25f * sin(2 * PI.toFloat() * (xx / 3.3f + 3f * t / period))
                bright = bright.coerceIn(0f, 1.1f)
                for (y in 0 until H) {
                    val d = base - y
                    val i = if (d >= 0) bright * (0.35f + 1.15f * exp(-d / 1.2f)) * exp(-d / 5f) else bright * 1.5f * exp(d * 1.2f)
                    if (i > 0.02f) add(xx, y, colors.at((d / 9f).coerceIn(0f, 1f)), i)
                    // Lueur sur l'horizon : elle découpe les sapins.
                    if (y >= 11) add(xx, y, colors.at(0f), bright * 0.16f * (y - 10))
                }
            }
            for (xx in 0 until W) for (y in ground[xx] until H) set(xx, y, rgb(0, 4, 3))
        }
    }

    // ---------------------------------------------------------------- plasma

    private val plasmaRamps = arrayOf(
        cycle(hue(0f), hue(1 / 6f), hue(2 / 6f), hue(3 / 6f), hue(4 / 6f), hue(5 / 6f)),
        cycle(rgb(0, 0, 0), rgb(140, 10, 0), rgb(240, 90, 0), rgb(255, 210, 60), rgb(240, 90, 0), rgb(140, 10, 0)),
        cycle(rgb(0, 4, 30), rgb(0, 60, 180), rgb(0, 180, 230), rgb(200, 250, 255), rgb(0, 180, 230), rgb(0, 60, 180)),
        cycle(rgb(10, 0, 30), rgb(120, 20, 200), rgb(255, 40, 170), rgb(40, 220, 255), rgb(255, 40, 170), rgb(120, 20, 200)),
        cycle(rgb(0, 10, 0), rgb(0, 120, 30), rgb(90, 230, 20), rgb(230, 255, 60), rgb(90, 230, 20), rgb(0, 120, 30)),
    )

    /** Plasma : des sinus qui s'entremêlent, et une palette qui tourne. */
    private fun plasma(variant: Int): Anim {
        val period = 96
        val colors = plasmaRamps[variant]
        val tau = 2 * PI.toFloat()
        return loopQuantized(period, 44) { t ->
            val p = t / period.toFloat()
            val cx = 36f + 28f * sin(tau * p)
            val cy = 7.5f + 5f * sin(tau * 2 * p + 1f)
            for (y in 0 until H) for (x in 0 until W) {
                val v = sin(x / 7f + tau * p) +
                    sin((x * 0.35f + y * 1.9f) / 4.5f - tau * 2 * p) +
                    sin(hypot(x - cx, (y - cy) * 2.2f) / 4f - tau * p) +
                    sin((x - y * 2.5f) / 10f + tau * 3 * p)
                set(x, y, colors.at((v + 4f) / 8f * 1.5f + p))
            }
        }
    }

    // ---------------------------------------------------------------- vinyle

    private val notePalettes = arrayOf(
        intArrayOf(rgb(255, 60, 60), rgb(255, 200, 30), rgb(60, 230, 90), rgb(40, 200, 255), rgb(170, 90, 255), rgb(255, 90, 200), rgb(255, 140, 30)),
        intArrayOf(rgb(255, 210, 60), rgb(255, 170, 30), rgb(255, 230, 140), rgb(230, 140, 20)),
        intArrayOf(rgb(255, 50, 200), rgb(40, 230, 255), rgb(170, 80, 255)),
        intArrayOf(rgb(255, 170, 200), rgb(160, 240, 200), rgb(150, 200, 255), rgb(210, 170, 255), rgb(255, 210, 160)),
        intArrayOf(rgb(235, 235, 245), rgb(180, 190, 210)),
    )

    private val eighth = arrayOf(
        "..#..",
        "..##.",
        "..#.#",
        "..#..",
        "###..",
        "###..",
    )

    private val beamed = arrayOf(
        "..#####",
        "..#...#",
        "..#...#",
        "..#...#",
        "###.###",
        "###.###",
    )

    /** Un disque qui tourne, son bras, et des notes de musique qui s'envolent. */
    private fun vinyl(variant: Int): Anim {
        val period = 96
        val palette = notePalettes[variant]
        val label = palette[0]
        val notes = 7
        return loop(period) { t ->
            val turn = 2 * PI.toFloat() * 4f * t / period
            for (y in 0 until H) for (x in 0 until 16) {
                val dx = x - 7.5f
                val dy = y - 7.5f
                val r = sqrt(dx * dx + dy * dy)
                if (r > 7.9f) continue
                val angle = atan2(dy, dx)
                val c = when {
                    r < 0.8f -> rgb(0, 0, 0)
                    r < 2.9f -> {
                        // Étiquette qui tourne : un quartier plus clair.
                        val a = ((angle - turn) % (2 * PI.toFloat()) + 2 * PI.toFloat()) % (2 * PI.toFloat())
                        if (a < PI.toFloat() / 2) mix(label, rgb(255, 255, 255), 0.45f) else label
                    }
                    r > 7.2f -> rgb(70, 70, 80)
                    else -> {
                        val groove = if (((r * 1.6f).toInt()) % 2 == 0) rgb(46, 46, 54) else rgb(28, 28, 34)
                        // Reflet fixe : la lumière ne tourne pas, le disque si.
                        val glint = exp(-((angle + 2.3f) * (angle + 2.3f)) / 0.08f) * 0.55f
                        mix(groove, rgb(200, 200, 215), glint)
                    }
                }
                set(x, y, c)
            }
            // Bras de lecture.
            for (s in 0..8) set(16 - s / 3, s, rgb(150, 150, 165))
            set(13, 9, rgb(200, 200, 215))
            set(12, 10, rgb(200, 200, 215))
            for (j in 0 until notes) {
                val laps = if (j % 3 == 0) 2 else 1
                val start = hash(j, 41)
                val y0 = 17f - 25f * frac(laps * t / period.toFloat() + start)
                val x0 = 20f + j * 7.2f + 2f * wave(2f, t, period, hash(j, 43))
                val sprite = if (j % 2 == 0) eighth else beamed
                val color = palette[j % palette.size]
                val fade = (min(y0 + 4f, 17f - y0) / 4f).coerceIn(0.35f, 1f)
                sprite.forEachIndexed { row, line ->
                    line.forEachIndexed { col, ch ->
                        if (ch == '#') add(x0.roundToInt() + col, floor(y0).toInt() + row, color, fade)
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- étoiles

    /** Voyage parmi les étoiles : elles naissent au loin et filent vers les bords ; la vitesse se règle. */
    private fun stars(speed: Int): Anim {
        val period = 96
        val laps = intArrayOf(1, 2, 3, 5, 8)[speed]
        val count = 70
        val tints = intArrayOf(rgb(255, 255, 255), rgb(180, 205, 255), rgb(255, 230, 190))
        return loop(period) { t ->
            for (j in 0 until count) {
                val u = laps * t / period.toFloat() + hash(j, 51)
                val lap = Math.floorMod(floor(u).toInt(), laps)
                val z = 1f - frac(u) * 0.94f
                val px = hash(j, 52, lap) * 2f - 1f
                val py = hash(j, 53, lap) * 2f - 1f
                val color = tints[j % tints.size]
                fun at(zz: Float) = Pair(35.5f + px / zz * 14f, 7.5f + py / zz * 3.6f)
                val bright = ((1f - z) * 1.25f).coerceIn(0f, 1f).pow(1.3f)
                val (sx, sy) = at(z)
                // Traînée : d'où l'étoile vient pendant cette image.
                val tail = min(1f, z + 0.94f * laps / period * 1.6f)
                val (tx, ty) = at(tail)
                val steps = max(1, (hypot(sx - tx, sy - ty) * 2).toInt())
                for (s in 0..steps) {
                    val k = s / steps.toFloat()
                    val x = tx + (sx - tx) * k
                    val y = ty + (sy - ty) * k
                    add(x.roundToInt(), y.roundToInt(), color, bright * (0.25f + 0.75f * k) / (1 + steps * 0.15f))
                }
                add(sx.roundToInt(), sy.roundToInt(), color, bright * 0.6f)
            }
        }
    }
}
