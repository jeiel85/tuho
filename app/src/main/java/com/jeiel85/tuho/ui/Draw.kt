package com.jeiel85.tuho.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.jeiel85.tuho.core.*
import kotlin.math.atan2
import kotlin.math.min
import kotlin.math.sin

val SKY = Color(0xFFBFE4EE)
val HAZE = Color(0xFFF6ECD2)
val EARTH = Color(0xFFDDBE8E)
val WALL = Color(0xFFE9DCC0)
val TILE = Color(0xFF4B5560)
val INK = Color(0xFF2B2016)
val CREAM = Color(0xFFFFF7E4)
val PANEL = Color(0xFFFFFAEE)
val JADE = Color(0xFF3E9478)
val RED = Color(0xFFD9432E)
val GOLD = Color(0xFFF1B93A)

class Art(val pot: ImageBitmap, val arrow: ImageBitmap, val girl: ImageBitmap)
/** An arrow lying where it fell: how far along the yard, and how it is turned. */
class Lain(val x: Float, val turn: Float)

/** A number between 0 and 1 that is always the same for the same two numbers. */
private fun chance(a: Int, b: Int): Float { var h = a * 374761393 + b * 668265263; h = (h xor (h ushr 13)) * 1274126177; return ((h xor (h ushr 16)) and 0xFFFF) / 65536f }

/** How the yard lies in a space, from `top` (under what is written at the top) to `bottom`: so many pixels a metre that 5.4 metres are as wide as the space (or as fit its height), the ground low on the screen. */
class Lay(val size: Size, val top: Float, val bottom: Float) {
    val u = min(size.width / 5.4f, (bottom - top) / 6.2f)
    val left = (size.width - 5.4f * u) / 2
    val ground = top + (bottom - top) * .84f
    fun x(metres: Float) = left + metres * u
    fun y(metres: Float) = ground - metres * u
}

/** What moves: the time in seconds (for the ribbon), where the pot is drawn (it slides to its next place), the points an arrow just made and when, and whether the next arrow is in the hand yet (until it is, no arrow and no aim are shown: a pull let go then throws nothing). */
class Look(val time: Float, val pot: Float, val made: Int, val madeAt: Float, val ready: Boolean = true)

/**
 * The yard: wall and sky, the child, the pot with the arrows that went in, those that lie on the ground, the arrow in the hand or in the air,
 * and while a pull is held, the way the arrow would begin. `pull` is the pull in pixels (unspecified: none), `full` the pull of the hardest throw.
 */
fun DrawScope.yard(art: Art, round: Round, flight: Flight?, lain: List<Lain>, pull: Offset, full: Float, look: Look, plus: List<TextLayoutResult>, top: Float, bottom: Float) {
    val lay = Lay(size, top, bottom); val u = lay.u
    drawRect(Brush.verticalGradient(listOf(SKY, HAZE), 0f, lay.ground))
    // Far hills, the yard's wall with its tiles, and the trodden earth.
    for ((n, c) in listOf(Color(0xFFA9CDBB), Color(0xFF8FBBA3)).withIndex()) drawOval(c, Offset(size.width * (-.35f + n * .5f), lay.y(3.2f - n * .5f)), Size(size.width * 1.2f, u * 4f))
    drawRect(WALL, Offset(0f, lay.y(1.9f)), Size(size.width, u * 1.9f))
    for (n in 0 until 24) drawLine(Color(0x14000000), Offset(size.width * n / 24f, lay.y(1.9f)), Offset(size.width * n / 24f, lay.ground), u * .02f)
    drawRect(TILE, Offset(0f, lay.y(2.2f)), Size(size.width, u * .34f)); for (n in 0 until 40) drawCircle(Color(0xFF39424B), u * .1f, Offset(size.width * (n + .5f) / 40f, lay.y(1.88f)))
    drawRect(EARTH, Offset(0f, lay.ground), Size(size.width, size.height - lay.ground)); drawRect(Color(0xFFCBA977), Offset(0f, lay.ground), Size(size.width, u * .06f))
    for (n in 0 until 30) drawCircle(Color(0x22000000), u * (.02f + .03f * chance(n, 1)), Offset(size.width * chance(n, 2), lay.ground + (size.height - lay.ground) * chance(n, 3)))
    // The line to throw from.
    drawLine(CREAM, Offset(lay.x(HAND_X + .1f), lay.ground + u * .08f), Offset(lay.x(HAND_X + .1f), lay.ground + u * .7f), u * .06f, StrokeCap.Round)

    // A pole with a ribbon: which way the wind blows, and how hard.
    val wind = round.wind; val poleX = lay.x(2.05f); val poleTop = lay.y(3.0f)
    drawLine(Color(0xFF7A5A3A), Offset(poleX, lay.ground), Offset(poleX, poleTop), u * .05f, StrokeCap.Round)
    val ribbon = Path().apply {
        moveTo(poleX, poleTop + u * .05f)
        if (wind == 0f) { lineTo(poleX + u * .04f, poleTop + u * .5f) }
        else for (k in 1..8) { val f = k / 8f; lineTo(poleX + f * wind * u * .75f, poleTop + u * .05f + f * u * .22f / (.4f + kotlin.math.abs(wind)) + sin(look.time * 7f + f * 5f) * u * .05f * f) }
    }
    drawPath(ribbon, RED, style = Stroke(u * .11f, cap = StrokeCap.Round))

    /** An arrow with its point at a place, turned so many degrees (0: pointing right, 90: pointing down). */
    fun arrow(point: Offset, turn: Float, alpha: Float = 1f) {
        val long = u * .78f; val high = long * art.arrow.height / art.arrow.width
        rotate(turn, point) { drawImage(art.arrow, IntOffset.Zero, IntSize(art.arrow.width, art.arrow.height), IntOffset((point.x - long).toInt(), (point.y - high / 2).toInt()), IntSize(long.toInt(), high.toInt()), alpha = alpha) }
    }

    // The child, her hand where the arrows leave it.
    val tall = u * 1.5f; val wide = tall * art.girl.width / art.girl.height
    drawOval(Color(0x33000000), Offset(lay.x(HAND_X) - wide * .8f, lay.ground - u * .05f), Size(wide * .7f, u * .14f))
    drawImage(art.girl, IntOffset.Zero, IntSize(art.girl.width, art.girl.height), IntOffset((lay.x(HAND_X) - wide * .98f).toInt(), (lay.ground - tall).toInt()), IntSize(wide.toInt(), tall.toInt()))

    // Arrows that fell lie on the ground. Those that went in stand in the pot, behind its front: drawn before it.
    for (l in lain) arrow(Offset(lay.x(l.x), lay.ground - u * .02f), l.turn, .85f)
    val potX = lay.x(look.pot); val mouth = lay.y(MOUTH_Y)
    for (n in 0 until min(round.potted, 7)) arrow(Offset(potX + (chance(n, 7) - .5f) * u * .14f, mouth + u * .5f), 90f + (chance(n, 8) - .5f) * 34f)
    val potHigh = u * MOUTH_Y / .965f; val potWide = potHigh * art.pot.width / art.pot.height
    drawOval(Color(0x33000000), Offset(potX - potWide * .55f, lay.ground - u * .05f), Size(potWide * 1.1f, u * .14f))
    drawImage(art.pot, IntOffset.Zero, IntSize(art.pot.width, art.pot.height), IntOffset((potX - potWide / 2).toInt(), (lay.ground - potHigh).toInt()), IntSize(potWide.toInt(), potHigh.toInt()))

    // The points an arrow just made, rising over the pot.
    val since = look.time - look.madeAt
    if (look.made in 1..2 && since in 0f..(.9f)) { val t = plus[look.made - 1]; drawText(t, if (look.made == 2) RED else JADE, Offset(potX - t.size.width / 2f, mouth - u * (.9f + since * .6f) - t.size.height / 2f), 1f - (since / .9f) * (since / .9f)) }

    val hand = Offset(lay.x(HAND_X), lay.y(HAND_Y))
    if (flight != null) arrow(Offset(lay.x(flight.x), lay.y(flight.y)), Math.toDegrees(atan2(-flight.vy.toDouble(), flight.vx.toDouble())).toFloat())
    else if (!round.over && look.ready) {
        val thrown = if (pull.isSpecified()) aim(pull.x, pull.y, full) else null
        if (thrown == null) arrow(hand + Offset(u * .25f, -u * .12f), -28f)
        else {
            // Held back along the pull, and the first part of its way shown as dots (the rest is the thrower's to judge).
            val turn = Math.toDegrees(atan2(-thrown.second.toDouble(), thrown.first.toDouble())).toFloat(); val part = min(1f, pull.getDistance() / full)
            arrow(hand + Offset(-thrown.first, thrown.second) * (u * .045f * part) + Offset(u * .25f, -u * .12f) * (1f - part), turn)
            val f = Flight(thrown.first, thrown.second, 99f, round.wind); var n = 0
            while (f.step() == FLYING && f.time < .5f) if (++n % 12 == 0) drawCircle(INK.copy(alpha = .55f * (1f - f.time / .5f) + .15f), u * .045f, Offset(lay.x(f.x), lay.y(f.y)))
            // How hard: a short bar by the hand.
            drawLine(INK.copy(alpha = .25f), hand + Offset(-u * .9f, u * .75f), hand + Offset(u * .1f, u * .75f), u * .09f, StrokeCap.Round)
            drawLine(if (part > .92f) RED else JADE, hand + Offset(-u * .9f, u * .75f), hand + Offset(-u * .9f + u * part, u * .75f), u * .09f, StrokeCap.Round)
        }
    }
}
private fun Offset.isSpecified() = !x.isNaN() && !y.isNaN()
