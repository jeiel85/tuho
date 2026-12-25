package com.jeiel85.tuho

import com.jeiel85.tuho.core.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class CoreTest {
    @Test fun `an arrow flies as a thrown thing does, and comes to the ground where the sums say`() {
        // Thrown level and upward with no pot in its way (the pot is put out of the yard).
        val f = Flight(4f, 5f, 99f, 0f); var top = 0f; var steps = 0
        while (f.step() == FLYING) { top = maxOf(top, f.y); steps++; assertTrue(steps < 5000) }
        assertEquals(GROUND, f.state); assertEquals(0f, f.y, 0f)
        // Up to 5² / 2g over the hand; down after (5 + √(25 + 2g·hand)) / g seconds, 4 metres a second all the while.
        assertEquals(HAND_Y + 25f / (2 * G), top, .02f); val time = (5f + sqrt(25f + 2 * G * HAND_Y)) / G
        assertEquals(time, f.time, .01f); assertEquals(HAND_X + 4f * time, f.x, .05f)
        // Once it is over, it stays so.
        val x = f.x; repeat(10) { assertEquals(GROUND, f.step()) }; assertEquals(x, f.x, 0f)
    }

    @Test fun `it is in when its point comes down through the mouth, and not when it meets the rim, the pot or the ground`() {
        val pot = 4f; val throwIn = solve(pot, 0f, 55f)!!
        val f = fly(throwIn.first, throwIn.second, pot, 0f); assertEquals(IN, f.state); assertEquals(MOUTH_Y, f.y, 0f); assertTrue(abs(f.x - pot) <= MOUTH)
        // The same throw at a pot a little nearer or further: the edge of the mouth is in, the rim beyond it is not, and beyond the rim it goes by.
        for ((off, end) in listOf(0f to IN, MOUTH - .02f to IN, -(MOUTH - .02f) to IN, MOUTH + .02f to RIMMED, -(MOUTH + .02f) to RIMMED)) {
            val at = f.x + off; assertEquals("the pot $off from where it comes down", end, fly(throwIn.first, throwIn.second, at, 0f).state)
        }
        // Short of the pot it comes to the ground; a little short and low, it meets the pot's side; well beyond, the ground behind it.
        assertEquals(GROUND, fly(throwIn.first * .5f, throwIn.second * .5f, pot, 0f).state)
        assertEquals(POT, fly(throwIn.first, throwIn.second, f.x + MOUTH + RIM + .12f, 0f).state)
        val beyond = fly(throwIn.first * 1.25f, throwIn.second * 1.25f, pot, 0f); assertEquals(GROUND, beyond.state); assertTrue(beyond.x > pot + BODY)
        // Thrown flat and hard at the pot's side.
        assertEquals(POT, fly(8f, 0f, 3f, 0f).state)
        // The pot has the picture's shape: a flat throw at a pot very near is not stopped in the air beside the neck, but at the neck.
        assertEquals(listOf(NECK, EAR, NECK, BODY, FOOT), listOf(1.05f, .9f, .7f, .4f, .1f).map { wide(it) }); assertTrue(NECK < EAR && EAR < BODY && MOUTH + RIM <= EAR + .03f)
        val near = fly(8f, 0f, HAND_X + .5f, 0f); assertEquals(POT, near.state); assertEquals(HAND_X + .5f - NECK, near.x, .04f)
        // Thrown too hard it leaves the yard.
        assertEquals(GONE, fly(FAST, FAST, pot, 3f).state)
    }

    @Test fun `the wind carries an arrow on or holds it back`() {
        fun lands(wind: Float) = fly(4f, 5f, 99f, wind).x
        val still = lands(0f); assertTrue(lands(1.5f) > still + .5f); assertTrue(lands(-1.5f) < still - .5f); assertTrue(lands(.5f) > still && lands(.5f) < lands(1.5f))
        // A throw that is in without wind is not in with it, and another throw is.
        val t = solve(4.2f, 0f, 50f)!!; assertEquals(IN, fly(t.first, t.second, 4.2f, 0f).state); assertNotEquals(IN, fly(t.first, t.second, 4.2f, -1.5f).state)
        val w = solve(4.2f, -1.5f, 50f)!!; assertEquals(IN, fly(w.first, w.second, 4.2f, -1.5f).state); assertTrue(w.first > t.first)
    }

    @Test fun `a pull is a throw the other way, harder the longer it is, and a short or backward pull is none`() {
        // Pulled back to the left and down: the arrow goes right and up.
        val a = aim(-60f, 60f, 200f)!!; assertTrue(a.first > 0f && a.second > 0f); assertEquals(a.first, a.second, .001f)
        val part = sqrt(2f) * 60f / 200f; assertEquals(SLOW + (FAST - SLOW) * part, sqrt(a.first * a.first + a.second * a.second), .001f)
        // Longer is harder, up to the full pull and no further.
        val b = aim(-120f, 120f, 200f)!!; assertTrue(b.first > a.first); val full = aim(-200f, 0f, 200f)!!; assertEquals(FAST, full.first, .001f); assertEquals(0f, full.second, .001f)
        assertEquals(FAST, aim(-900f, 0f, 200f)!!.first, .001f)
        // Pulled straight back and up a little: thrown forward and down.
        assertTrue(aim(-100f, -30f, 200f)!!.second < 0f)
        // Too short to mean anything; and a pull forward, or straight down, throws nothing.
        assertNull(aim(-10f, 10f, 200f)); assertNull(aim(0f, 0f, 200f)); assertNull(aim(100f, 50f, 200f)); assertNull(aim(0f, 150f, 200f))
        assertNotNull(aim(-24f, 0f, 200f)); assertNull(aim(-23f, 0f, 200f))
    }

    @Test fun `a round has ten arrows, the same for the same seed, the first near and windless, and every one of them can go in`() {
        for (seed in 1..60) {
            val r = Round(seed); val again = Round(seed); assertArrayEquals(r.pots, again.pots, 0f); assertArrayEquals(r.winds, again.winds, 0f)
            assertEquals(ARROWS, r.pots.size); assertTrue((0..2).all { r.pots[it] == 3f }); assertTrue((0..3).all { r.winds[it] == 0f })
            for (i in 0 until ARROWS) {
                assertTrue(r.pots[i] in 2.7f..4.45f); assertTrue("it stands in the yard, beyond the thrower", r.pots[i] - BODY > HAND_X + 1f && r.pots[i] + BODY < FIELD); assertTrue(abs(r.winds[i]) <= 1.5f); if (i >= 3) assertNotEquals("seed $seed: the pot is moved", r.pots[i - 1], r.pots[i]); if (i >= 5) assertNotEquals(r.winds[i - 1], r.winds[i])
                // In at a high throw and at a lower one, with speed to spare either way: there is more than one way in.
                for (angle in listOf(60f, 45f)) { val t = solve(r.pots[i], r.winds[i], angle); assertNotNull("seed $seed arrow $i at $angle", t); val speed = sqrt(t!!.first * t.first + t.second * t.second); assertTrue(speed > SLOW + .3f && speed < FAST - .3f) }
            }
            assertTrue("seed $seed: there is wind from the fifth arrow on", (4 until ARROWS).all { r.winds[it] != 0f })
        }
        assertFalse(Round(1).pots.contentEquals(Round(2).pots) && Round(1).winds.contentEquals(Round(2).winds))
    }

    @Test fun `an arrow in is a point, two when the one before was in, and a miss begins again`() {
        val r = Round(3); assertEquals(0, r.thrown); assertEquals(r.pots[0], r.pot, 0f)
        assertEquals(1, r.note(IN)); assertEquals(2, r.note(IN)); assertEquals(2, r.note(IN)); assertEquals(5, r.score); assertEquals(3, r.row)
        assertEquals(r.pots[3], r.pot, 0f); assertEquals(r.winds[3], r.wind, 0f)
        for (miss in listOf(GROUND, RIMMED, POT, GONE)) { assertEquals(0, r.note(miss)); assertEquals(0, r.row) }
        assertEquals(1, r.note(IN)); assertEquals(6, r.score); assertEquals(4, r.potted); assertEquals(3, r.longest); assertEquals(8, r.thrown); assertFalse(r.over)
        r.note(IN); r.note(GROUND); assertTrue(r.over); assertEquals(8, r.score); assertEquals(listOf(IN, IN, IN, GROUND, RIMMED, POT, GONE, IN, IN, GROUND), r.ends)
        // After the tenth nothing counts, and the pot stays where it was for the last.
        assertEquals(0, r.note(IN)); assertEquals(8, r.score); assertEquals(ARROWS, r.thrown); assertEquals(r.pots[ARROWS - 1], r.pot, 0f)
        // All ten in: nineteen.
        val all = Round(1); repeat(ARROWS) { all.note(IN) }; assertEquals(2 * ARROWS - 1, all.score); assertEquals(ARROWS, all.longest)
    }

    @Test fun `a round thrown by the sums puts every arrow in`() {
        for (seed in 1..20) {
            val r = Round(seed)
            while (!r.over) { val t = solve(r.pot, r.wind, 55f)!!; r.note(fly(t.first, t.second, r.pot, r.wind).state) }
            assertEquals(ARROWS, r.potted); assertEquals(2 * ARROWS - 1, r.score)
        }
        // And one thrown always the same way does not: the pot is moved and the wind changes.
        val same = Round(5); val t = solve(same.pot, same.wind, 55f)!!; while (!same.over) same.note(fly(t.first, t.second, same.pot, same.wind).state)
        assertTrue(same.potted in 3 until ARROWS); assertEquals(listOf(IN, IN, IN), same.ends.take(3))
    }

    @Test fun `the best score and the most arrows in are kept, and a wrong save is not read`() {
        val best = Best(); assertEquals("1;0;0;0", best.log)
        assertFalse("a first round beats nothing", best.note(7, 5)); assertEquals("1;7;5;1", best.log)
        assertFalse(best.note(5, 5)); assertFalse("as much is not more", best.note(7, 4)); assertTrue(best.note(9, 5)); assertFalse(best.note(8, 6)); assertEquals("1;9;6;5", best.log)
        assertEquals(best.log, Best(best.log).log); assertEquals("1;19;10;2", Best("1;19;10;2").log); assertEquals("1;0;0;3", Best("1;0;0;3").log)
        for (wrong in listOf("", "2;9;6;5", "1;9;6", "1;9;6;5;1", "1;x;6;5", "1;-1;6;5", "1;20;10;5", "1;9;11;5", "1;4;6;5", "1;9;3;5", "1;9;6;0")) assertEquals(wrong, "1;0;0;0", Best(wrong).log)
    }
}
