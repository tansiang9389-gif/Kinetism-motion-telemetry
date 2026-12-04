package com.kinetism.domain.game

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.math.Vec3
import com.kinetism.domain.math.fmax
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReachTest {
    private fun toward(dir: Vec3): Hand? = Hand.fromWrist(dir.scale(0.9))

    private fun at(target: Target): Hand? {
        val pos = target.pos
        return if (pos != null) Hand.fromWrist(pos) else toward(target.dir)
    }

    private fun holdOn(
        round: ReachRound,
        hand: Hand?,
        seconds: Double,
    ): List<ReachEvent> {
        val out = mutableListOf<ReachEvent>()
        var t = 0.0
        while (t < seconds) {
            out += round.update(hand, 0.05)
            t += 0.05
        }
        return out
    }

    private val kinds =
        listOf(ReachKind.TABLETOP, ReachKind.SUPINE, ReachKind.ISOMETRIC, ReachKind.ANTI_GRAVITY, ReachKind.FUNCTIONAL)

    @Test
    fun holdingTheHandOnEachTargetScoresEveryTarget() {
        for (kind in kinds) {
            val round = ReachRound(kind, Side.RIGHT, 120.0, 2)
            val events = mutableListOf<ReachEvent>()
            while (!round.finished()) {
                val hand = at(assertNotNull(round.current()))
                events += holdOn(round, hand, kind.holdSeconds() + 0.2)
            }
            assertEquals(round.totalTargets(), round.hits, "$kind")
            assertEquals(0 to 2, round.misses to round.cleanReps)
            assertTrue(abs(round.scoreFraction() - 1.0) < 1e-9)
            assertEquals(ReachEvent.Finished, events.last())
        }
    }

    @Test
    fun passingThroughATargetWithoutHoldingDoesNotCount() {
        val round = ReachRound(ReachKind.SUPINE, Side.RIGHT, null, 1)
        val on = at(assertNotNull(round.current()))
        holdOn(round, on, HOLD_SECONDS * 0.5)
        holdOn(round, toward(Vec3.DOWN), 1.0)
        holdOn(round, on, HOLD_SECONDS * 0.5)
        assertEquals(0, round.hits, "the hold restarts when the hand leaves")
    }

    @Test
    fun theIsometricHoldMustBeUnbrokenAndCountsTimeOnly() {
        val round = ReachRound(ReachKind.ISOMETRIC, Side.LEFT, 100.0, 1)
        val on = at(assertNotNull(round.current()))
        // Almost there, then a slip: the hold starts again.
        holdOn(round, on, ISOMETRIC_HOLD_SECONDS - 0.5)
        assertTrue(round.bestHold > ISOMETRIC_HOLD_SECONDS - 0.7 && round.hits == 0)
        holdOn(round, toward(Vec3.DOWN), 0.2)
        assertEquals(0.0, round.hold)
        holdOn(round, on, ISOMETRIC_HOLD_SECONDS + 0.2)
        assertEquals(1 to 1, round.hits to round.targets.size)
    }

    @Test
    fun aTargetIsMissedAfterTheTimeLimitAndTheRoundGoesOn() {
        val round = ReachRound(ReachKind.TABLETOP, Side.LEFT, null, 1)
        val events = holdOn(round, toward(Vec3.DOWN), TARGET_SECONDS + 1.0)
        assertTrue(events.any { it == ReachEvent.TargetMissed(0) })
        assertEquals(1 to 1, round.misses to round.index)
    }

    @Test
    fun aSensorGapStopsTheClockAndScoresNothing() {
        for (kind in kinds) {
            val round = ReachRound(kind, Side.RIGHT, null, 1)
            repeat(2000) {
                assertTrue(round.update(null, 0.05).isEmpty())
            }
            assertEquals(Triple(0, 0, 0), Triple(round.hits, round.misses, round.index))
            assertEquals(0.0, round.waited)
        }
    }

    @Test
    fun tabletopTargetsShareOneHeightAndFollowTheChosenSide() {
        for (side in listOf(Side.LEFT, Side.RIGHT)) {
            val round = ReachRound(ReachKind.TABLETOP, side, 100.0, 1)
            val z0 = round.targets[0].dir.z
            assertTrue(round.targets.all { abs(it.dir.z - z0) < 1e-9 })
            assertTrue(round.targets[2].dir.x * side.sign > 0.0)
        }
    }

    @Test
    fun supineAndAntigravityTargetsStayInsideThePatientsRange() {
        for (kind in listOf(ReachKind.SUPINE, ReachKind.ANTI_GRAVITY)) {
            val round = ReachRound(kind, Side.RIGHT, 60.0, 1)
            val top = round.targets.fold(0.0) { m, t -> fmax(m, angleBetweenDeg(t.dir, Vec3.DOWN)) }
            assertTrue(top <= 60.0 * 0.85 + 1e-6 || top <= 30.0 + 1e-6, "$kind $top")
        }
        val supine = ReachRound(ReachKind.SUPINE, Side.RIGHT, null, 1)
        assertTrue(supine.targets.all { it.dir.y >= 0.0 && it.dir.x == 0.0 })
        val side = ReachRound(ReachKind.ANTI_GRAVITY, Side.LEFT, null, 1)
        assertTrue(side.targets.all { abs(it.dir.y) < 1e-9 && it.dir.x <= 0.0 })
    }

    @Test
    fun functionalTargetsAreArmPositionsWithANameAndNoHandClaims() {
        for (side in listOf(Side.LEFT, Side.RIGHT)) {
            val round = ReachRound(ReachKind.FUNCTIONAL, side, null, 1)
            assertEquals(4, round.targets.size)
            for (t in round.targets) {
                assertTrue(t.pos != null && t.label.isNotEmpty())
                val l = t.label.lowercase()
                assertTrue(!l.contains("grip") && !l.contains("finger") && !l.contains("grasp"))
            }
            // Mouth and other shoulder are toward the body's midline.
            assertTrue(assertNotNull(round.targets[1].pos).x * side.sign < 0.0)
        }
    }

    @Test
    fun aPositionTargetNeedsTheWristThereNotJustTheDirection() {
        val round = ReachRound(ReachKind.FUNCTIONAL, Side.RIGHT, null, 1)
        val target = assertNotNull(round.current())
        // Same direction, wrong distance.
        val far = assertNotNull(Hand.fromWrist(target.dir.scale(1.0)))
        holdOn(round, far, 2.0)
        assertEquals(0, round.hits)
        holdOn(round, at(target), HOLD_SECONDS + 0.2)
        assertEquals(1, round.hits)
    }

    @Test
    fun theSimulatorCanReachEveryTargetItIsAskedFor() {
        for (kind in kinds) {
            for (side in listOf(Side.LEFT, Side.RIGHT)) {
                val round = ReachRound(kind, side, 120.0, 1)
                for (t in round.targets) {
                    val pose = solvePose(side, t)
                    val wrist = pose.state(side).skeleton(side).wrist
                    val hand = assertNotNull(Hand.fromWrist(wrist))
                    assertTrue(round.onTarget(t, hand), "$kind $side ${t.label} $wrist")
                }
            }
        }
    }

    @Test
    fun anUnreadableDirectionNeverHits() {
        assertEquals(180.0, angleBetweenDeg(Vec3.ZERO, Vec3.X))
        assertNull(Hand.fromWrist(Vec3.ZERO))
    }
}
