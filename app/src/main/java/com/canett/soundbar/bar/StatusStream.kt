package com.canett.soundbar.bar

/**
 * Lecture des messages binaires de /api/status/ws : des protobuf BSB_State.State
 * (dépôt busy-app/busybar-protobuf, licence MIT). On n'en garde que ce qui sert :
 *
 *     State        { repeated StateUpdate updates = 2; }
 *     StateUpdate  { AudioVolume audio_volume = 4; InputEvent input = 11; … }
 *     AudioVolume  { uint32 volume = 1; }
 *     InputEvent   { ButtonEvent button_event = 1; SwitchEvent switch_event = 2; EncoderEvent encoder_event = 3; }
 *     ButtonEvent  { Button button = 1; ButtonAction action = 2; }   OK = 0, BACK = 1, START = 2 ; PRESS = 0
 *     SwitchEvent  { SwitchPosition position = 1; }
 *     EncoderEvent { sint32 delta = 1; }
 *
 * En proto3, une valeur nulle n'est pas écrite : un ButtonEvent vide est un appui sur OK.
 * Un même message peut porter plusieurs crans de molette.
 */
object StatusStream {
    sealed class Signal {
        data class Wheel(val delta: Int) : Signal()
        data class Button(val button: Int, val pressed: Boolean) : Signal()
        data class Slider(val position: Int) : Signal()
        data class Volume(val percent: Int) : Signal()
    }

    const val OK = 0
    const val BACK = 1
    const val START = 2

    fun parse(frame: ByteArray): List<Signal> {
        val out = ArrayList<Signal>()
        walk(frame, 0, frame.size) { field, wire, _, start, end ->
            if (field == 2 && wire == 2) {
                walk(frame, start, end) { f2, w2, _, s2, e2 ->
                    if (w2 == 2 && f2 == 11) input(frame, s2, e2, out)
                    if (w2 == 2 && f2 == 4) {
                        var volume = 0
                        walk(frame, s2, e2) { f3, w3, v3, _, _ -> if (f3 == 1 && w3 == 0) volume = v3.toInt() }
                        out += Signal.Volume(volume)
                    }
                }
            }
        }
        return out
    }

    private fun input(b: ByteArray, from: Int, to: Int, out: MutableList<Signal>) {
        walk(b, from, to) { field, wire, _, start, end ->
            if (wire != 2) return@walk
            when (field) {
                1 -> {
                    var button = 0
                    var action = 0
                    walk(b, start, end) { f, w, v, _, _ ->
                        if (f == 1 && w == 0) button = v.toInt()
                        if (f == 2 && w == 0) action = v.toInt()
                    }
                    out += Signal.Button(button, action == 0)
                }
                2 -> {
                    var position = 0
                    walk(b, start, end) { f, w, v, _, _ -> if (f == 1 && w == 0) position = v.toInt() }
                    out += Signal.Slider(position)
                }
                3 -> {
                    var delta = 0
                    walk(b, start, end) { f, w, v, _, _ ->
                        if (f == 1 && w == 0) delta = ((v ushr 1) xor -(v and 1)).toInt()
                    }
                    out += Signal.Wheel(delta)
                }
            }
        }
    }

    /** Parcourt les champs d'un message ; s'arrête sans bruit sur un message tronqué. */
    private fun walk(b: ByteArray, from: Int, to: Int, visit: (Int, Int, Long, Int, Int) -> Unit) {
        var pos = from
        while (pos < to) {
            val (tag, p1) = varint(b, pos, to) ?: return
            pos = p1
            val field = (tag ushr 3).toInt()
            when (val wire = (tag and 7).toInt()) {
                0 -> {
                    val (v, p2) = varint(b, pos, to) ?: return
                    pos = p2
                    visit(field, wire, v, pos, pos)
                }
                1 -> {
                    if (pos + 8 > to) return
                    pos += 8
                }
                2 -> {
                    val (len, p2) = varint(b, pos, to) ?: return
                    if (len < 0 || p2 + len > to) return
                    visit(field, wire, 0, p2, (p2 + len).toInt())
                    pos = (p2 + len).toInt()
                }
                5 -> {
                    if (pos + 4 > to) return
                    pos += 4
                }
                else -> return
            }
        }
    }

    private fun varint(b: ByteArray, from: Int, to: Int): Pair<Long, Int>? {
        var result = 0L
        var shift = 0
        var pos = from
        while (pos < to && shift < 64) {
            val byte = b[pos++].toInt() and 0xFF
            result = result or ((byte and 0x7F).toLong() shl shift)
            if (byte and 0x80 == 0) return result to pos
            shift += 7
        }
        return null
    }
}
