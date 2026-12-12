package com.canett.soundbar.events

import com.canett.soundbar.I18n
import com.canett.soundbar.bar.Pcm
import com.canett.soundbar.t
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Une note : fréquence en Hz (0 : silence) et durée en millisecondes. */
class Note(val hz: Double, val ms: Int)

/** Petits airs synthétisés, joués par la barre avant le message. */
object Jingles {
    private fun notes(vararg pairs: Pair<Number, Int>) = pairs.map { Note(it.first.toDouble(), it.second) }

    val backup = notes(1000 to 160, 0 to 140, 1000 to 160, 0 to 140, 1000 to 160)
    val backupHigh = notes(1320 to 120, 0 to 100, 1320 to 120, 0 to 100, 1320 to 120)
    val triangle = notes(1568 to 380, 1568 to 380, 1568 to 700)
    val bubbles = notes(700 to 60, 950 to 60, 1200 to 60, 850 to 60, 1100 to 60, 1400 to 90)
    val dingDong = notes(1318.5 to 420, 1046.5 to 700)
    val lullaby = notes(784 to 300, 659.3 to 300, 523.3 to 650)
    val schoolBell = notes(988 to 110, 880 to 110, 988 to 110, 880 to 110, 988 to 110, 880 to 200)
    val takeOff = notes(523.3 to 180, 659.3 to 180, 784 to 400)

    /** « Joyeux anniversaire » (mélodie du domaine public, 1893). */
    val birthday = notes(392 to 280, 392 to 140, 440 to 420, 392 to 420, 523.3 to 420, 493.9 to 800)
    val tickTock = notes(1200 to 45, 0 to 430, 900 to 45, 0 to 430, 1200 to 45, 0 to 430, 900 to 45)
    val drips = notes(1500 to 40, 0 to 180, 1250 to 40, 0 to 240, 1700 to 40, 0 to 150, 1400 to 40)
    val woof = notes(320 to 110, 0 to 70, 280 to 170)
    val whistle = notes(1200 to 220, 1600 to 380)
    val percolator = notes(880 to 90, 1174.7 to 90, 1760 to 280)
    val love = notes(523.3 to 220, 659.3 to 220, 784 to 220, 1046.5 to 500)
    val fanfare = notes(523.3 to 140, 659.3 to 140, 784 to 140, 1046.5 to 420, 784 to 140, 1046.5 to 650)
    val pop = notes(1046.5 to 140, 1318.5 to 300)

    /** Timbre de clochette : fondamentale et deux harmoniques, attaque nette, extinction douce. */
    fun render(notes: List<Note>): ShortArray {
        val total = notes.sumOf { Pcm.RATE * it.ms / 1000 } + Pcm.RATE / 10
        val out = FloatArray(total)
        var pos = 0
        for (n in notes) {
            val len = Pcm.RATE * n.ms / 1000
            if (n.hz > 0) {
                // La note sonne un peu au-delà de sa durée, comme une cloche.
                val ring = min(len + Pcm.RATE / 8, total - pos)
                for (i in 0 until ring) {
                    val time = i.toDouble() / Pcm.RATE
                    val env = exp(-5.0 * time) * min(1.0, i / 120.0)
                    val v = sin(2 * PI * n.hz * time) + 0.3 * sin(4 * PI * n.hz * time) + 0.12 * sin(6 * PI * n.hz * time)
                    out[pos + i] += (v * env * 0.42).toFloat()
                }
            }
            pos += len
        }
        // Les notes qui résonnent se chevauchent : on ramène la crête à 90 %.
        var peak = 0f
        for (v in out) peak = maxOf(peak, kotlin.math.abs(v))
        val gain = if (peak > 0.9f) 0.9f / peak else 1f
        return ShortArray(total) { i -> (out[i] * gain * 32767f).roundToInt().coerceIn(-32768, 32767).toShort() }
    }
}

/** Ce que le message demande avant d'être envoyé. */
enum class Param { NAME, DAY }

/**
 * Un message pour la barre. Le libellé (`ev.<id>`) et le texte de la barre (`ev.<id>.bar`)
 * viennent des fichiers de langue.
 */
class EventDef(
    val id: String,
    /** Couleur du texte et du témoin lumineux, en #RRGGBBAA. */
    val color: String,
    val params: List<Param> = emptyList(),
    val jingle: List<Note>? = null,
    /** Durée proposée, en secondes (0 : jusqu'à effacement). */
    val seconds: Int = 60,
    private val art: () -> Anim,
) {
    val anim: Anim by lazy(art)
    val label: String get() = t("ev.$id")

    fun barText(name: String, day: String): String =
        I18n.bar("ev.$id.bar", "name" to name.trim(), "day" to day.trim())
            .replace(Regex("\\s+"), " ")
            .replace(" ,", ",")
            .trim()
}

object Events {
    val all: List<EventDef> = listOf(
        EventDef("trash", "#30D040FF", jingle = Jingles.backup, seconds = 300) { Art.trash },
        EventDef("recycling", "#FFD020FF", jingle = Jingles.backupHigh, seconds = 300) { Art.recycling },
        EventDef("dinner", "#FF8A20FF", jingle = Jingles.triangle, seconds = 120) { Art.dinner },
        EventDef("dishes", "#30C8FFFF", jingle = Jingles.bubbles, seconds = 300) { Art.dishes },
        EventDef("laundry", "#4A80FFFF", jingle = Jingles.dingDong, seconds = 300) { Art.laundry },
        EventDef("bedtime", "#A060FFFF", jingle = Jingles.lullaby, seconds = 300) { Art.bedtime },
        EventDef("homework", "#FFE070FF", jingle = Jingles.schoolBell, seconds = 300) { Art.homework },
        EventDef("quiet", "#FF3030FF", seconds = 0) { Art.quiet },
        EventDef("telework", "#40B0FFFF", listOf(Param.NAME), seconds = 0) { Art.telework },
        EventDef("away", "#C0E0FFFF", listOf(Param.NAME, Param.DAY), jingle = Jingles.takeOff, seconds = 0) { Art.away },
        EventDef("birthday", "#FF60B0FF", listOf(Param.NAME), jingle = Jingles.birthday, seconds = 0) { Art.birthday },
        EventDef("leaving", "#FF8A20FF", jingle = Jingles.tickTock, seconds = 300) { Art.leaving },
        EventDef("shower", "#30C8FFFF", jingle = Jingles.drips, seconds = 120) { Art.shower },
        EventDef("dog", "#D09050FF", jingle = Jingles.woof, seconds = 300) { Art.dog },
        EventDef("plants", "#30D040FF", jingle = Jingles.drips, seconds = 300) { Art.plants },
        EventDef("windows", "#80D0FFFF", jingle = Jingles.whistle, seconds = 300) { Art.windows },
        EventDef("parcel", "#E0A050FF", jingle = Jingles.dingDong, seconds = 300) { Art.parcel },
        EventDef("coffee", "#D09050FF", jingle = Jingles.percolator, seconds = 120) { Art.coffee },
        EventDef("love", "#FF4060FF", jingle = Jingles.love, seconds = 120) { Art.love },
        EventDef("bravo", "#FFD020FF", listOf(Param.NAME), jingle = Jingles.fanfare, seconds = 120) { Art.bravo },
        EventDef("rain", "#80A0FFFF", jingle = Jingles.drips, seconds = 300) { Art.rain },
        EventDef("custom", "#FFFFFFFF", jingle = Jingles.pop, seconds = 60) { Art.custom },
    )
}
