package com.canett.soundbar.events

/** Une petite animation : images ARGB de [width] x [height], jouées à [fps] images par seconde. */
class Anim(val width: Int, val height: Int, val fps: Int, val frames: List<IntArray>)
