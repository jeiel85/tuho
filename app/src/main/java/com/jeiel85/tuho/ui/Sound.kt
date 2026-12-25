package com.jeiel85.tuho.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** What the yard asks to hear. The screen knows only this, so that it can be drawn where nothing can sound (the previews). */
interface Sounds {
    /** An arrow is thrown. */
    fun swish()
    /** It goes into the pot; a second in a row rings a little higher. */
    fun plunk(again: Boolean)
    /** It meets the rim or the side of the pot. */
    fun clink()
    /** It comes to the ground, or is gone. */
    fun thud()
    /** The round is over. */
    fun end()
}

/** Small sounds made here instead of shipped as files. */
class Sound(context: Context) : Sounds {
    var on = true
    private val pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
    ).build()
    private val dir = context.cacheDir
    @Volatile private var air: Int? = null
    @Volatile private var bell: Int? = null
    @Volatile private var ting: Int? = null
    @Volatile private var dull: Int? = null
    @Volatile private var home: Int? = null

    init {
        // Making the waves takes a moment on a slow phone, so the game starts without waiting for them.
        thread(name = "sound", priority = Thread.MIN_PRIORITY) {
            /** A hiss that is the same every time: a number between -1 and 1 for each sample. */
            fun hiss(t: Double) = (sin((t * RATE).toInt() * 12.9898) * 43758.5453).let { it - Math.floor(it) } * 2 - 1
            /** A soft struck note. */
            fun note(t: Double, at: Double, pitch: Double) = if (t < at) 0.0 else (t - at).let { d -> (sin(2 * PI * pitch * d) + .3 * sin(4 * PI * pitch * d)) * exp(-6 * d) * (d / .004).coerceAtMost(1.0) }
            // Thrown: a short rush of air.
            air = load("air-v1", .3) { t -> hiss(t) * sin(PI * t / .3) * (.5 + .5 * sin(2 * PI * 9 * t)) * .14 }
            // In: the arrow rattles down a bronze pot, which rings low.
            bell = load("bell-v1", .9) { t -> (sin(2 * PI * 330 * t) * .5 + sin(2 * PI * 494 * t) * .25 + sin(2 * PI * 880 * t) * .12 * exp(-8 * t)) * exp(-4.5 * t) * (t / .003).coerceAtMost(1.0) * .5 + hiss(t) * exp(-30 * t) * (if (t < .12) 1.0 else 0.0) * .12 }
            // Off the rim or the side: a short, high ring.
            ting = load("ting-v1", .35) { t -> (sin(2 * PI * 1320 * t) * .5 + sin(2 * PI * 1985 * t) * .3) * exp(-14 * t) * (t / .001).coerceAtMost(1.0) * .35 }
            // On the ground: a small dull thud.
            dull = load("dull-v1", .2) { t -> (sin(2 * PI * (130 - 160 * t) * t) * exp(-24 * t) + hiss(t) * exp(-60 * t) * .2) * (t / .003).coerceAtMost(1.0) * .4 }
            // The end: four notes, the last left to ring.
            home = load("home-v1", 1.3) { t -> (note(t, 0.0, 392.0) + note(t, .12, 523.3) + note(t, .24, 587.3) + note(t, .36, 784.0)) * .22 }
        }
    }

    override fun swish() = play(air, .6f)
    override fun plunk(again: Boolean) { if (on) bell?.let { pool.play(it, .7f, .7f, 1, 0, if (again) 1.19f else 1f) } }
    override fun clink() = play(ting, .6f)
    override fun thud() = play(dull, .5f)
    override fun end() = play(home, .6f)
    fun release() = pool.release()

    private fun play(id: Int?, volume: Float) { if (on && id != null) pool.play(id, volume, volume, 1, 0, 1f) }

    private fun load(name: String, seconds: Double, wave: (Double) -> Double): Int? = try {
        val file = File(dir, "$name.wav"); val n = (RATE * seconds).toInt()
        // Written once and kept; a half-written file from a killed app never gets the final name.
        if (!file.exists()) {
            val part = File.createTempFile(name, ".part", dir)
            DataOutputStream(part.outputStream().buffered()).use { o ->
                fun le(v: Int, bytes: Int) = repeat(bytes) { o.write(v shr (8 * it)) }
                o.writeBytes("RIFF"); le(36 + n * 2, 4); o.writeBytes("WAVEfmt "); le(16, 4); le(1, 2); le(1, 2); le(RATE, 4); le(RATE * 2, 4); le(2, 2); le(16, 2); o.writeBytes("data"); le(n * 2, 4)
                for (i in 0 until n) le((wave(i / RATE.toDouble()).coerceIn(-1.0, 1.0) * ((n - i) / 1500.0).coerceAtMost(1.0) * 32000).toInt(), 2)
            }
            if (!part.renameTo(file)) throw IOException("cannot rename $part")
        }
        pool.load(file.path, 1)
    } catch (e: IOException) { Log.w("Tuho", "no sound: $name could not be written", e); null }

    private companion object { const val RATE = 22050 }
}
