package com.jeiel85.tuho.core

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/** Lengths are in metres, from the left of the yard along the ground and up from it; times in seconds. */
const val G = 9.8f
/** Where an arrow leaves the hand. */
const val HAND_X = 1.15f
const val HAND_Y = 1.05f
/** How high the pot's mouth is, half its width, how much further out its rim reaches, and half the width of the pot under it. */
const val MOUTH_Y = 1.14f
const val MOUTH = .19f
const val RIM = .03f
const val BODY = .3f
/** The pot is not a box: under its mouth it is a neck with two ears, then a belly, then a foot. Half its width at each height, as the picture has it. */
const val NECK = .13f
const val EAR = .22f
const val FOOT = .2f
fun wide(y: Float) = when { y < .22f -> FOOT; y < .62f -> BODY; y < .77f -> NECK; y < .97f -> EAR; else -> NECK }
/** The yard ends here: an arrow that goes further is gone. */
const val FIELD = 6.5f
/** The slowest and the fastest an arrow can be thrown, in metres a second. */
const val SLOW = 2.5f
const val FAST = 8.5f
/** A step of a flight, in seconds. */
const val STEP = 1f / 240f
const val ARROWS = 10

const val FLYING = 0
const val IN = 1
/** Not in: on the ground, off the rim, against the pot, or out of the yard. */
const val GROUND = 2
const val RIMMED = 3
const val POT = 4
const val GONE = 5

/** An arrow in the air (its point): thrown with a speed across and up, at a pot so far along, in a wind that pushes it across (metres a second each second). */
class Flight(var vx: Float, var vy: Float, val pot: Float, val wind: Float) {
    var x = HAND_X; private set
    var y = HAND_Y; private set
    var time = 0f; private set
    var state = FLYING; private set

    /** A step on. In: the point comes down through the mouth. Says the state. */
    fun step(): Int {
        if (state != FLYING) return state
        val px = x; val py = y
        vx += wind * STEP; vy -= G * STEP; x += vx * STEP; y += vy * STEP; time += STEP
        if (py > MOUTH_Y && y <= MOUTH_Y) {
            // Where it crosses the height of the mouth.
            val at = px + (x - px) * (py - MOUTH_Y) / (py - y)
            if (at >= pot - MOUTH && at <= pot + MOUTH) { state = IN; x = at; y = MOUTH_Y; return state }
            if (at >= pot - MOUTH - RIM && at <= pot + MOUTH + RIM) { state = RIMMED; x = at; y = MOUTH_Y; return state }
        }
        state = when {
            y < MOUTH_Y && y > 0f && abs(x - pot) <= wide(y) -> POT
            y <= 0f -> GROUND
            x > FIELD || x < 0f -> GONE
            else -> FLYING
        }
        if (state == GROUND) y = 0f
        return state
    }
}

/** How a throw ends, and after how long. */
fun fly(vx: Float, vy: Float, pot: Float, wind: Float): Flight { val f = Flight(vx, vy, pot, wind); while (f.step() == FLYING) { }; return f }

/**
 * A throw from a pull: the finger is pulled back from where it came down (so far across and down, in any unit, `full` of it being the hardest throw),
 * and the arrow goes the other way. Null if the pull is too short to mean a throw, or does not send the arrow forward.
 */
fun aim(pullX: Float, pullY: Float, full: Float): Pair<Float, Float>? {
    val far = sqrt(pullX * pullX + pullY * pullY); val part = (far / full).coerceAtMost(1f)
    if (part < .12f || -pullX / far < .1f) return null
    val speed = SLOW + (FAST - SLOW) * part
    // (The screen's down is the yard's up: a pull down sends the arrow up.)
    return Pair(-pullX / far * speed, pullY / far * speed)
}

/** A throw that goes into a pot in a wind, at an angle (degrees up from the ground), or null if none of a speed that can be thrown does. */
fun solve(pot: Float, wind: Float, angle: Float): Pair<Float, Float>? {
    val c = cos(Math.toRadians(angle.toDouble())).toFloat(); val s = sin(Math.toRadians(angle.toDouble())).toFloat()
    /** Where a throw of a speed comes down through the height of the mouth, less the pot's place: before it or beyond. */
    fun off(speed: Float): Float { val f = Flight(c * speed, s * speed, 99f, wind); var px = f.x; var py = f.y; while (f.step() == FLYING) { if (py > MOUTH_Y && f.y <= MOUTH_Y) return px + (f.x - px) * (py - MOUTH_Y) / (py - f.y) - pot; px = f.x; py = f.y }; return if (f.x > pot) 99f else -99f }
    var low = SLOW; var high = FAST
    if (off(low) > 0f || off(high) < 0f) return null
    repeat(40) { val mid = (low + high) / 2; if (off(mid) < 0f) low = mid else high = mid }
    val speed = (low + high) / 2
    return if (fly(c * speed, s * speed, pot, wind).state == IN) Pair(c * speed, s * speed) else null
}

/** A round of ten arrows: where the pot stands for each and how the wind blows, the same every time for the same seed; and how it goes. */
class Round(seed: Int) {
    val pots = FloatArray(ARROWS)
    val winds = FloatArray(ARROWS)
    /** What became of each arrow thrown so far (IN, GROUND, RIMMED, POT or GONE). */
    val ends = ArrayList<Int>()
    var score = 0; private set
    /** Arrows in the pot, arrows in one after another just now, and the longest such row. */
    var potted = 0; private set
    var row = 0; private set
    var longest = 0; private set
    val thrown get() = ends.size
    val over get() = ends.size >= ARROWS
    /** The pot and the wind for the arrow in hand (the last one's, after the end). */
    val pot get() = pots[minOf(thrown, ARROWS - 1)]
    val wind get() = winds[minOf(thrown, ARROWS - 1)]

    init {
        val rng = Random(seed)
        // The first three stand near with no wind; then the pot is moved for every arrow, and from the fifth on there is a wind, never the same twice running.
        for (i in 0 until ARROWS) {
            pots[i] = if (i < 3) 3f else { var d: Float; do d = 2.7f + rng.nextInt(8) * .25f while (d == pots[i - 1]); d }
            winds[i] = if (i < 4) 0f else { var w: Float; do w = (rng.nextInt(7) - 3) * .5f while (w == 0f || w == winds[i - 1]); w }
        }
    }

    /** An arrow's flight is over. In is a point, and two if the one before was in too. Says the points it made. */
    fun note(end: Int): Int {
        if (over) return 0
        ends += end
        if (end != IN) { row = 0; return 0 }
        potted++; row++; longest = max(longest, row); val made = if (row >= 2) 2 else 1; score += made; return made
    }
}

/** What is remembered between rounds: the best score, the most arrows in the pot in a round, and rounds thrown to the end. */
class Best(saved: String = "") {
    var most = 0; private set
    var potted = 0; private set
    var rounds = 0; private set

    init {
        val p = saved.split(";").map { it.toIntOrNull() }
        // (Ten in are nineteen points; no round has more, and none has points without an arrow in.)
        if (p.size == 4 && p[0] == 1 && p.all { it != null && it >= 0 } && p[1]!! <= 2 * ARROWS - 1 && p[2]!! <= ARROWS && p[1]!! >= p[2]!! && p[1]!! <= max(0, 2 * p[2]!! - 1) && (p[3]!! > 0 || p[1] == 0)) { most = p[1]!!; potted = p[2]!!; rounds = p[3]!! }
    }

    /** Writes a finished round down. Says whether it beat the best score that was there. */
    fun note(score: Int, into: Int): Boolean { val beat = rounds > 0 && score > most; rounds++; most = max(most, score); potted = max(potted, into); return beat }

    val log get() = "1;$most;$potted;$rounds"
}
