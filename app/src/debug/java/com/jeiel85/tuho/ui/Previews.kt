package com.jeiel85.tuho.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.tooling.preview.Preview
import com.jeiel85.tuho.core.*

/** The screens as pictures, for looking at them without a device: `android preview render` draws each of these. Nothing sounds and nothing moves by itself in any of them. */
@Composable
private fun Screen(at: () -> Round, best: String = "", open: String = "", air: (Round) -> Flight? = { null }, pulled: Offset = Offset.Unspecified, fell: List<Lain> = emptyList(), made: Int = 0, record: Boolean = false) {
    val sound = remember { object : Sounds { override fun swish() {}; override fun plunk(again: Boolean) {}; override fun clink() {}; override fun thud() {}; override fun end() {} } }
    MaterialTheme(lightColorScheme(primary = JADE, onPrimary = CREAM, surface = PANEL, onSurface = INK)) {
        val round = remember { at() }
        Yard(remember { Best(best) }, sound, true, {}, {}, open = open, at = round, air = remember { air(round) }, pulled = pulled, fell = fell, made = made, record = record, frozen = true)
    }
}

/** A round with its first arrows thrown: each in or not as the letters say (i in, anything else on the ground). */
private fun thrown(seed: Int, how: String) = Round(seed).also { r -> how.forEach { r.note(if (it == 'i') IN else GROUND) } }
/** A good throw at the arrow in hand, so many seconds into its flight. */
private fun flying(r: Round, seconds: Float, harder: Float = 1f): Flight { val t = solve(r.pot, r.wind, 55f)!!; return Flight(t.first * harder, t.second * harder, r.pot, r.wind).also { while (it.time < seconds && it.step() == FLYING) { } } }

@Preview(widthDp = 411, heightDp = 914) @Composable fun First() = Screen({ Round(7) })
@Preview(widthDp = 411, heightDp = 914) @Composable fun Pull() = Screen({ thrown(7, "i") }, pulled = Offset(-260f, 250f), best = "1;7;5;2")
@Preview(widthDp = 411, heightDp = 914) @Composable fun Air() = Screen({ thrown(3, "ii-i-") }, best = "1;7;5;2", air = { flying(it, .45f) }, fell = listOf(Lain(2.4f, 18f), Lain(4.7f, 172f)))
@Preview(widthDp = 411, heightDp = 914) @Composable fun In() = Screen({ thrown(3, "ii-i-ii") }, best = "1;7;5;2", made = 2, fell = listOf(Lain(2.4f, 18f), Lain(4.7f, 172f)))
@Preview(widthDp = 411, heightDp = 914) @Composable fun Record() = Screen({ thrown(4, "iii-i-iiii") }, best = "1;14;8;3", record = true)
@Preview(widthDp = 411, heightDp = 914) @Composable fun Rules() = Screen({ Round(7) }, open = "rules")
@Preview(widthDp = 914, heightDp = 411) @Composable fun Wide() = Screen({ thrown(5, "i-ii-i") }, best = "1;7;5;2", air = { flying(it, .4f, 1.06f) }, fell = listOf(Lain(2.5f, 15f)))
@Preview(widthDp = 320, heightDp = 480) @Composable fun Small() = Screen({ thrown(6, "ii--i") }, pulled = Offset(-190f, 120f))
