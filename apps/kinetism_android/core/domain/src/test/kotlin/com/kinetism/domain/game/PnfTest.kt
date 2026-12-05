package com.kinetism.domain.game

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.math.Pt
import com.kinetism.domain.math.add
import com.kinetism.domain.math.lerp
import com.kinetism.domain.math.scale
import com.kinetism.domain.math.sub
import com.kinetism.domain.model.GameLevel
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PnfTest {
    private fun runRep(
        round: PnfRound,
        offset: Double,
    ): List<PnfEvent> {
        val events = round.update(round.path.start, 0.05).toMutableList()
        val tanMid = round.path.tangent(0.5)
        val normal = Pt(-tanMid.y, tanMid.x)
        for (i in 0..60) {
            val p = add(round.path.point(i.toDouble() / 60.0), scale(normal, offset))
            events += round.update(p, 0.05)
        }
        events += round.update(round.path.end, 0.05)
        for (i in 0..30) {
            events += round.update(lerp(round.path.end, round.path.start, i.toDouble() / 30.0), 0.05)
        }
        return events
    }

    @Test
    fun cleanSwipesSliceEverythingAndBuildCombo() {
        val round = PnfRound(GameLevel.PNF_D2, Side.RIGHT, 1.0, 2, false, 7)
        val e1 = runRep(round, 0.0)
        assertEquals(3, e1.count { it is PnfEvent.Sliced && it.clean })
        assertTrue(PnfEvent.RepDone(clean = true, combo = 1) in e1)
        val e2 = runRep(round, 0.0)
        assertTrue(PnfEvent.RepDone(clean = true, combo = 2) in e2)
        assertTrue(PnfEvent.Finished in e2)
        assertEquals(Phase.DONE, round.phase)
        assertTrue(round.scoreFraction() > 0.95, "score ${round.scoreFraction()}")
        assertEquals(2, round.maxCombo)
    }

    @Test
    fun offPathSwipesScoreLowerAndCanHitBombs() {
        val round = PnfRound(GameLevel.PNF_D1, Side.LEFT, 1.0, 1, true, 3)
        round.update(round.path.start, 0.05)
        val bomb = round.bombs[0].pos
        // Swipe straight through the bomb instead of along the diagonal.
        val events = listOf(round.path.start, bomb, round.path.end).flatMap { round.update(it, 0.05) }
        assertTrue(events.any { it is PnfEvent.Bomb })
        assertEquals(1, round.bombsHit)
        // Back to the basket finishes the rep: not clean, combo broken.
        val back = round.update(round.path.start, 0.05)
        assertTrue(back.any { it == PnfEvent.RepDone(clean = false, combo = 0) })
        assertTrue(round.scoreFraction() < 0.9)
    }

    @Test
    fun diagonalsCrossTheBodyAndMirrorBySide() {
        val d1 = diagonal(GameLevel.PNF_D1, Side.RIGHT, 1.0)
        assertTrue(d1.start.x > 0.0 && d1.end.x < 0.0, "D1 ends across the midline")
        val d2 = diagonal(GameLevel.PNF_D2, Side.RIGHT, 1.0)
        assertTrue(d2.start.x < 0.0 && d2.end.x > 0.0 && d2.end.y > 0.5, "D2 ends up and out")
        val d2Left = diagonal(GameLevel.PNF_D2, Side.LEFT, 1.0)
        assertTrue(abs(d2Left.end.x + d2.end.x) < 1e-9)
        val short = diagonal(GameLevel.PNF_D2, Side.RIGHT, 0.5)
        assertTrue(short.end.y < d2.end.y)
    }

    @Test
    fun stalledSwipesTimeOutAndCrosswiseSlicesAreNotClean() {
        val round = PnfRound(GameLevel.PNF_D1, Side.RIGHT, 1.0, 0, false, 5)
        assertEquals(1, round.repsTotal, "a zero-rep setting still plays one rep")
        assertTrue(round.update(Pt(2.0, 2.0), 60.0).isEmpty(), "no timeout while waiting at the basket")
        assertEquals(Phase.GO_TO_START, round.phase)
        assertEquals(listOf<PnfEvent>(PnfEvent.RepStarted(1)), round.update(round.path.start, 0.05))

        // Cut across the middle fruit, perpendicular to the diagonal.
        val fruit = round.fruits[1].pos
        val tangent = round.path.tangent(0.6)
        val normal = Pt(-tangent.y, tangent.x)
        val from = sub(fruit, scale(normal, 0.3))
        val to = add(fruit, scale(normal, 0.3))
        var events = round.update(from, 0.05)
        assertTrue(events.isEmpty(), "moving off the diagonal slices nothing: $events")
        events = round.update(to, 0.05)
        val only = events.singleOrNull()
        assertTrue(only is PnfEvent.Sliced && !only.clean, "a crosswise cut slices but is not clean: $events")
        assertEquals(8L, round.points, "unclean slices earn fewer points")

        // The patient stalls: the round moves on after the swipe timeout.
        assertEquals(listOf<PnfEvent>(PnfEvent.ReachedTop), round.update(to, 31.0))
        assertEquals(Phase.RETURN, round.phase)
        assertTrue(round.update(to, 10.0).isEmpty(), "still waiting for the basket")
        assertEquals(listOf(PnfEvent.RepDone(clean = false, combo = 0), PnfEvent.Finished), round.update(to, 21.0))
        assertEquals(Phase.DONE, round.phase)
        assertEquals(13L, round.points, "unclean slice plus the return bonus")
        assertEquals(0, round.cleanReps)
        assertTrue(
            round.repScores[0] < 0.6,
            "one of three fruit and an off-path swipe score low: ${round.repScores[0]}",
        )
        assertTrue(round.update(round.path.start, 1.0).isEmpty(), "a finished round ignores input")
    }

    @Test
    fun afterAnInterruptTheHandReappearingOnAFruitOrBombCutsNothing() {
        val round = PnfRound(GameLevel.PNF_D1, Side.RIGHT, 1.0, 1, true, 5)
        round.update(round.path.start, 0.05)
        assertEquals(Phase.SWIPE, round.phase)
        val fruit = round.fruits[1].pos
        val bomb = round.bombs[0].pos
        // Paused or a sensor gap: the hand moved unseen and reappears on a bomb, then (after
        // another gap) on a fruit.
        for (landing in listOf(bomb, fruit)) {
            round.interrupt()
            assertTrue(round.update(landing, 0.05).isEmpty(), "reappearing at $landing is not a cut")
        }
        assertTrue(round.fruits.all { !it.sliced })
        assertEquals(0 to 0L, round.bombsHit to round.points)
        // Moving on from there, the blade cuts as usual.
        val events = round.update(round.path.end, 0.05)
        assertTrue(events.any { it is PnfEvent.Sliced }, "$events")
        assertTrue(PnfEvent.ReachedTop in events)
    }
}
