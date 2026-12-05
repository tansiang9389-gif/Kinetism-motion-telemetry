package com.kinetism.domain.game.pnf3d

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.kinematics.ArmSkeleton
import com.kinetism.domain.kinematics.ArmState
import com.kinetism.domain.kinematics.RotationDirection
import com.kinetism.domain.kinematics.track
import com.kinetism.domain.math.Vec3
import com.kinetism.domain.math.fmax
import com.kinetism.domain.math.fmin
import com.kinetism.domain.math.signum
import com.kinetism.domain.math.toDegrees
import java.util.Locale
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Pnf3dTest {
    private fun cfg(
        pattern: PnfPattern,
        side: Side,
    ): PnfConfig = PnfConfig(pattern, side, reps = 2)

    /** A frame whose wrist is at [p] and whose blade points along [dir]. */
    private fun frameAt(
        p: Vec3,
        dir: Vec3,
        rotation: Double?,
    ): Frame = Frame(p, p + dir.scale(0.42), rotation)

    /** Drive one full rep along the path: start -> end -> start. */
    private fun driveRep(
        round: Round3d,
        rotation: (Double) -> Double?,
    ): List<PnfEvent> {
        val events = mutableListOf<PnfEvent>()
        val path = round.trajectory
        repeat(8) { events += round.update(frameAt(path.start, path.tangent(0.0), rotation(0.0)), 0.05) }
        for (i in 1..60) {
            val t = i.toDouble() / 60.0
            events += round.update(frameAt(path.point(t), path.tangent(t), rotation(t)), 0.05)
        }
        for (i in 1..20) {
            val p = path.point(1.0 - i.toDouble() / 20.0)
            events += round.update(frameAt(p, -path.tangent(0.5), null), 0.05)
        }
        return events
    }

    private fun scored(events: List<PnfEvent>): List<RepResult> = events.filterIsInstance<PnfEvent.RepScored>().map { it.result }

    /** Desktop `ArmState::hinge_axis` (a test-only helper there too). */
    private fun ArmState.hingeAxis(): Vec3 = humerus.rotate(Vec3.X)

    private fun range(values: List<Double>): Pair<Double, Double> = values.fold(Pair(Double.MAX_VALUE, -Double.MAX_VALUE)) { (l, h), v -> Pair(fmin(l, v), fmax(h, v)) }

    @Test
    fun slicingUsesTheDepthAxisNotAFlattenedScreenView() {
        // Audit: a fruit that overlaps the blade on screen (same x and z) but sits well in front
        // of it in depth must not be sliced.
        val round = Round3d(cfg(PnfPattern.D1_FLEXION, Side.RIGHT))
        val path = round.trajectory
        val events = mutableListOf<PnfEvent>()
        // Let the rep begin (fruit spawn there), then push one fruit out in depth.
        repeat(8) { events += round.update(frameAt(path.start, path.tangent(0.0), null), 0.05) }
        val depth = round.fruits[0].radius * 3.0
        round.fruits[0] = round.fruits[0].copy(pos = round.fruits[0].pos + Vec3.Y.scale(depth))
        for (i in 1..60) {
            val t = i.toDouble() / 60.0
            events += round.update(frameAt(path.point(t), path.tangent(t), null), 0.05)
        }
        for (i in 1..20) {
            val p = path.point(1.0 - i.toDouble() / 20.0)
            events += round.update(frameAt(p, -path.tangent(0.5), null), 0.05)
        }
        val sliced = events.filter { it is PnfEvent.Sliced }
        assertTrue(sliced.isNotEmpty(), "the fruit in line is still sliced")
        val first = round.results.firstOrNull()?.fruitsSliced
        assertEquals(round.results[0].fruitsTotal - 1, first, "only the fruit out of line in depth is missed")
    }

    @Test
    fun everyTemplatePathStaysInsideTheReachSphereForBothArms() {
        for (pattern in PnfPattern.ALL) {
            for (side in listOf(Side.RIGHT, Side.LEFT)) {
                for (reach in listOf(0.4, 0.7, 1.0)) {
                    val t = Trajectory.fromConfig(PnfConfig(pattern, side, reach = reach))
                    for (i in 0..20) {
                        val p = t.point(i.toDouble() / 20.0)
                        assertTrue(p.length() <= 1.0 + 1e-9, "$pattern $side reach $reach: ${p.length()} at $i")
                    }
                }
            }
        }
    }

    @Test
    fun leftArmPathsMirrorTheRightAndExtensionReversesFlexion() {
        val right = Trajectory.fromConfig(PnfConfig(PnfPattern.D2_FLEXION, Side.RIGHT))
        val left = Trajectory.fromConfig(PnfConfig(PnfPattern.D2_FLEXION, Side.LEFT))
        assertTrue(abs(right.start.x + left.start.x) < 1e-12 && abs(right.start.y - left.start.y) < 1e-12)
        assertTrue(abs(right.end.x + left.end.x) < 1e-12)
        val ext = Trajectory.fromConfig(PnfConfig(PnfPattern.D2_EXTENSION, Side.RIGHT, reach = 1.0))
        val flex = Trajectory.fromConfig(PnfConfig(PnfPattern.D2_FLEXION, Side.RIGHT, reach = 1.0))
        assertTrue((ext.start - flex.end).length() < 1e-9)
        assertTrue((ext.end - flex.start).length() < 1e-9)
    }

    @Test
    fun d2FlexionRisesUpAndOutAndD1CrossesTheBody() {
        val d2 = Trajectory.fromConfig(PnfConfig(PnfPattern.D2_FLEXION, Side.RIGHT))
        assertTrue(d2.end.z > d2.start.z + 0.8, "D2 rises")
        assertTrue(d2.end.x > 0.3 && d2.start.x < 0.0, "D2 goes from the opposite hip out to the same side")
        val d1 = Trajectory.fromConfig(PnfConfig(PnfPattern.D1_FLEXION, Side.RIGHT))
        assertTrue(d1.start.x > 0.0 && d1.end.x < 0.0, "D1 crosses to the opposite side")
    }

    @Test
    fun sanitizingClampsEverySettingAndRepairsANeutralRotationRule() {
        val c =
            PnfConfig(
                PnfPattern.D1_EXTENSION,
                Side.RIGHT,
                reach = Double.NaN,
                tolerance = 9.0,
                reps = 0,
                startShiftDeg = Pair(99.0, Double.NaN),
                elbowDeg = 999.0,
                rotation = RotationRule(RotationDirection.NEUTRAL, 400.0, -5.0),
            ).sanitized()
        assertEquals(0.9, c.reach)
        assertEquals(0.4, c.tolerance)
        assertEquals(1, c.reps)
        assertEquals(Pair(30.0, 0.0), c.startShiftDeg)
        assertEquals(145.0, c.elbowDeg, "elbow limit")
        val rule = assertNotNull(c.rotation)
        assertEquals(RotationDirection.PRONATION, rule.expected, "extension suggests pronation")
        assertTrue(rule.minDeg <= rule.maxDeg && rule.maxDeg <= 180.0)
    }

    private fun wrists(
        pattern: PnfPattern,
        side: Side,
        mode: ElbowMode,
    ): List<Vec3> {
        val cfg = PnfConfig(pattern, side, reach = 1.0, elbowMode = mode)
        return (0..24).map { i -> cfg.referenceState(i.toDouble() / 24.0, true).skeleton(side).wrist }
    }

    @Test
    fun referencePosesCarryThePnfShoulderComponents() {
        // plane: + = toward adduction across the body, - = toward abduction.
        for ((pattern, expected) in listOf(
            PnfPattern.D1_FLEXION to Triple(1.0, 1.0, 1.0),
            PnfPattern.D1_EXTENSION to Triple(-1.0, -1.0, -1.0),
            PnfPattern.D2_FLEXION to Triple(-1.0, 1.0, 1.0),
            PnfPattern.D2_EXTENSION to Triple(1.0, -1.0, -1.0),
        )) {
            val (a, b) = pattern.referencePoses()
            assertEquals(
                expected,
                Triple(
                    (b.planeDeg - a.planeDeg).signum(),
                    (b.elevationDeg - a.elevationDeg).signum(),
                    (b.axialDeg - a.axialDeg).signum(),
                ),
                "$pattern",
            )
            assertEquals(0.0 to 0.0, a.elbowDeg to b.elbowDeg, "straight-arm reference")
        }
    }

    @Test
    fun flexionEndsSupinatedAndExtensionEndsPronated() {
        for (pattern in PnfPattern.ALL) {
            val keys = pattern.pronationKeys()
            val first = keys[0].second
            val last = keys[2].second
            assertTrue(first.signum() != last.signum(), "$pattern turns through neutral")
            val endedPronated = last > 0.0
            assertEquals(!pattern.isFlexion(), endedPronated, "$pattern")
            assertEquals(
                if (endedPronated) RotationDirection.PRONATION else RotationDirection.SUPINATION,
                pattern.suggestedRotation(),
            )
        }
    }

    @Test
    fun d2PathRunsFromTheOppositeHipUpAndOutAboveTheSameShoulder() {
        for (mode in listOf(ElbowMode.COORDINATED, ElbowMode.STRAIGHT)) {
            for (side in listOf(Side.RIGHT, Side.LEFT)) {
                val s = side.sign
                val w = wrists(PnfPattern.D2_FLEXION, side, mode)
                val first = w[0]
                val last = w[w.size - 1]
                assertTrue(first.x * s < -0.4 && first.z < -0.25, "$mode $side starts across the body low down: $first")
                assertTrue(last.x * s > 0.4 && last.z > 0.5, "$mode $side ends up and out on the same side: $last")
                assertTrue(w.all { it.y > 0.0 }, "the whole diagonal is in front of the body")
                val mid = w[12]
                assertTrue(mid.z > first.z && mid.z < last.z, "$mode $mid")
                assertTrue(mid.x * s > first.x * s && mid.x * s < last.x * s + 0.2, "$mode $mid")
            }
        }
    }

    @Test
    fun d1PathRunsFromTheSameHipAcrossTheBodyToTheOppositeShoulder() {
        for (mode in listOf(ElbowMode.COORDINATED, ElbowMode.STRAIGHT)) {
            for (side in listOf(Side.RIGHT, Side.LEFT)) {
                val s = side.sign
                val w = wrists(PnfPattern.D1_FLEXION, side, mode)
                val first = w[0]
                val last = w[w.size - 1]
                assertTrue(first.x * s > 0.3 && first.z < -0.6, "$mode $side starts beside the same hip: $first")
                assertTrue(
                    last.x * s < -0.1 && last.z > 0.3 && last.y > 0.3,
                    "$mode $side ends in front of the face toward the opposite side: $last",
                )
                assertTrue(w.any { it.x * s < -0.3 }, "$mode $side crosses the body")
                assertTrue(w[12].z > first.z, "$mode rises")
            }
        }
    }

    @Test
    fun extensionPatternsRetraceFlexionInReverse() {
        for (mode in listOf(ElbowMode.COORDINATED, ElbowMode.STRAIGHT)) {
            for ((flexion, extension) in listOf(
                PnfPattern.D1_FLEXION to PnfPattern.D1_EXTENSION,
                PnfPattern.D2_FLEXION to PnfPattern.D2_EXTENSION,
            )) {
                val f = wrists(flexion, Side.RIGHT, mode)
                val e = wrists(extension, Side.RIGHT, mode)
                for ((a, b) in f.zip(e.reversed())) {
                    assertTrue((a - b).length() < 1e-9, "$mode")
                }
            }
        }
    }

    @Test
    fun referenceMotionIsSmoothAndTheWristNeverLeavesArmReach() {
        for (pattern in PnfPattern.ALL) {
            for (side in listOf(Side.RIGHT, Side.LEFT)) {
                for (mode in listOf(ElbowMode.COORDINATED, ElbowMode.STRAIGHT)) {
                    val cfg = PnfConfig(pattern, side, reach = 1.0, elbowMode = mode)
                    var prev: Pair<ArmState, ArmSkeleton>? = null
                    for (i in 0..100) {
                        val st = cfg.referenceState(i.toDouble() / 100.0, true)
                        val sk = st.skeleton(side)
                        assertTrue(sk.wrist.length() <= 1.0 + 1e-9, "$pattern $side")
                        if (mode == ElbowMode.STRAIGHT) {
                            assertTrue(abs(st.elbowDeg) < 1e-12, "held at the straight setting")
                        }
                        val before = prev
                        if (before != null) {
                            val (pst, p) = before
                            val who = "$pattern $side $mode at $i"
                            assertTrue((sk.wrist - p.wrist).length() < 0.06, "wrist jump $who")
                            assertTrue(sk.palmNormal.angleTo(p.palmNormal).toDegrees() < 3.5, "palm flip $who")
                            assertTrue(sk.forearmDir.angleTo(p.forearmDir).toDegrees() < 4.5, "forearm $who")
                            assertTrue(abs(st.elbowDeg - pst.elbowDeg) < 2.5, "elbow step $who")
                            assertTrue(abs(st.pronationDeg - pst.pronationDeg) < 2.5, "forearm step $who")
                        }
                        prev = Pair(st, sk)
                    }
                }
            }
        }
    }

    @Test
    fun aHeldElbowBendsAsAHingeAndPullsTheWristIn() {
        val side = Side.RIGHT
        val base = PnfConfig(PnfPattern.D2_FLEXION, side, reach = 1.0, elbowMode = ElbowMode.STRAIGHT)
        val bent = base.copy(elbowDeg = 60.0)
        for (i in 0..10) {
            val t = i.toDouble() / 10.0
            val st = bent.referenceState(t, false)
            val sk = st.skeleton(side)
            assertTrue(sk.wrist.length() < 1.0 - 0.05, "a bent elbow shortens the reach")
            val (u, f) = st.directions()
            assertTrue(abs(u.angleTo(f).toDegrees() - 60.0) < 1e-6)
            assertTrue(abs(f.dot(st.hingeAxis())) < 1e-9, "hinge motion only")
        }

        fun upper(c: PnfConfig): Vec3 = c.referenceState(0.5, false).skeleton(side).upperDir
        assertTrue(upper(bent).angleTo(upper(base)) < 1e-9, "the shoulder motion is unchanged")
    }

    @Test
    fun reachAndStartShiftAdjustTheRangeInJointSpace() {
        fun make(
            reach: Double,
            shift: Pair<Double, Double>,
        ): Trajectory = Trajectory.fromConfig(PnfConfig(PnfPattern.D2_FLEXION, Side.RIGHT, reach = reach, startShiftDeg = shift))
        val full = make(1.0, Pair(0.0, 0.0))
        val half = make(0.5, Pair(0.0, 0.0))
        assertTrue((full.start - half.start).length() < 1e-9)
        assertTrue((full.end - half.end).length() > 0.5)
        assertTrue((half.end - full.point(0.5)).length() < 1e-9, "half the reach is the halfway pose")
        val shifted = make(1.0, Pair(0.0, 20.0))
        assertTrue((shifted.start - full.start).length() > 0.1)
        assertTrue(shifted.maxRadius() <= 1.0 + 1e-9)
    }

    @Test
    fun nearestProgressRecoversWhereOnThePathAPointIs() {
        val t = Trajectory.fromConfig(PnfConfig(PnfPattern.D1_FLEXION, Side.RIGHT))
        for (p in listOf(0.0, 0.25, 0.6, 1.0)) {
            assertTrue(abs(t.nearestProgress(t.point(p)) - p) < 0.02, "$p")
        }
    }

    @Test
    fun theElbowMovesDuringEveryCoordinatedPatternAndIsHeldWhenStraight() {
        for (pattern in PnfPattern.ALL) {
            for (side in listOf(Side.RIGHT, Side.LEFT)) {
                fun at(
                    mode: ElbowMode,
                    u: Double,
                ): Double = PnfConfig(pattern, side, reach = 1.0, elbowMode = mode).referenceState(u, true).elbowDeg
                val samples = (0..50).map { at(ElbowMode.COORDINATED, it.toDouble() / 50.0) }
                val (lo, hi) = range(samples)
                assertTrue(hi - lo >= 30.0, "$pattern $side: elbow only moved ${hi - lo} deg")
                assertTrue(lo >= 0.0 && hi <= 145.0, "within the elbow limits")
                assertTrue(
                    (0..50).all { abs(at(ElbowMode.STRAIGHT, it.toDouble() / 50.0)) < 1e-12 },
                    "the straight-elbow variation stays available",
                )
            }
        }
    }

    @Test
    fun theElbowFollowsTheDocumentedTrajectoryForEachPattern() {
        fun elbow(
            pattern: PnfPattern,
            u: Double,
        ): Double = PnfConfig(pattern, Side.RIGHT, reach = 1.0).referenceState(u, true).elbowDeg
        // D1 flexion: nearly straight at the hip, bent mid-way, eases at the end.
        assertTrue(elbow(PnfPattern.D1_FLEXION, 0.0) < 15.0)
        assertTrue(elbow(PnfPattern.D1_FLEXION, 0.5) > 45.0)
        assertTrue(elbow(PnfPattern.D1_FLEXION, 1.0) < elbow(PnfPattern.D1_FLEXION, 0.5))
        // D2 flexion: bent at the opposite hip, bends further, straightens overhead.
        assertTrue(elbow(PnfPattern.D2_FLEXION, 0.0) > 30.0)
        assertTrue(elbow(PnfPattern.D2_FLEXION, 0.5) > elbow(PnfPattern.D2_FLEXION, 0.0))
        assertTrue(elbow(PnfPattern.D2_FLEXION, 1.0) < 10.0)
        // Different patterns have different elbow trajectories.
        assertTrue(abs(elbow(PnfPattern.D1_FLEXION, 0.0) - elbow(PnfPattern.D2_FLEXION, 0.0)) > 20.0)
        // Extension plays flexion's trajectory backwards.
        for (pattern in listOf(PnfPattern.D1_FLEXION, PnfPattern.D2_FLEXION)) {
            val ext = if (pattern == PnfPattern.D1_FLEXION) PnfPattern.D1_EXTENSION else PnfPattern.D2_EXTENSION
            for (i in 0..10) {
                val u = i.toDouble() / 10.0
                assertTrue(abs(elbow(pattern, u) - elbow(ext, 1.0 - u)) < 1e-9)
            }
        }
    }

    @Test
    fun shoulderElbowAndForearmShareOneTimeParameter() {
        for (pattern in PnfPattern.ALL) {
            for (side in listOf(Side.RIGHT, Side.LEFT)) {
                for (reach in listOf(1.0, 0.7)) {
                    val cfg = PnfConfig(pattern, side, reach = reach)
                    val (start, end) = pattern.referencePoses()
                    for (i in 0..10) {
                        val progress = i.toDouble() / 10.0
                        val u = progress * reach
                        val st = cfg.referenceState(progress, true)
                        // Each component is its own trajectory evaluated at the same time.
                        val shoulder = start.humerus(side).slerp(end.humerus(side), u)
                        assertTrue(
                            abs((st.humerus.conjugate() * shoulder).w) > 1.0 - 1e-12,
                            "$pattern $side reach $reach at $progress",
                        )
                        assertTrue(abs(st.elbowDeg - track(pattern.elbowKeys(), u)) < 1e-9)
                        assertTrue(abs(st.pronationDeg - track(pattern.pronationKeys(), u)) < 1e-9)
                    }
                }
            }
        }
    }

    @Test
    fun theWristIsWhateverForwardKinematicsGivesNotAPlacedPoint() {
        // Changing only the elbow trajectory moves the wrist; the shoulder is unchanged.
        val side = Side.RIGHT
        val straight = PnfConfig(PnfPattern.D2_FLEXION, side, reach = 1.0, elbowMode = ElbowMode.STRAIGHT)
        val bent = PnfConfig(PnfPattern.D2_FLEXION, side, reach = 1.0)
        val a = straight.referenceState(0.3, true).skeleton(side)
        val b = bent.referenceState(0.3, true).skeleton(side)
        assertTrue((a.upperDir - b.upperDir).length() < 1e-9)
        assertTrue((a.elbow - b.elbow).length() < 1e-9, "the elbow joint stays on the upper arm")
        assertTrue((a.wrist - b.wrist).length() > 0.2, "the bend moves the wrist")
        assertTrue(abs((b.wrist - b.elbow).length() - 0.45) < 1e-9, "forearm length is constant")
    }

    @Test
    fun forearmRotationChangesDuringEveryPatternAndCanBeHeldNeutral() {
        for (pattern in PnfPattern.ALL) {
            val cfg = PnfConfig(pattern, Side.RIGHT, reach = 1.0)
            val rot = (0..40).map { cfg.referenceState(it.toDouble() / 40.0, true).pronationDeg }
            val (lo, hi) = range(rot)
            assertTrue(hi - lo >= 60.0, "$pattern: rotation range ${hi - lo}")
            assertTrue(
                (0..40).all { cfg.referenceState(it.toDouble() / 40.0, false).pronationDeg == 0.0 },
                "a spatial-only movement holds the forearm neutral",
            )
        }
    }

    @Test
    fun aCleanSpatialRepScoresWithRotationDisabled() {
        val round = Round3d(cfg(PnfPattern.D2_FLEXION, Side.RIGHT))
        val events = driveRep(round) { null }
        val reps = scored(events)
        assertEquals(1, reps.size, "$events")
        val rep = reps[0]
        assertTrue(rep.reachedTop)
        assertEquals(rep.fruitsTotal, rep.fruitsSliced, "the blade slices every fruit on the path")
        assertEquals(RotationOutcome.DISABLED, rep.rotation)
        assertTrue(rep.spatialScore > 0.95, "${rep.spatialScore}")
        assertEquals(listOf("Target reached"), rep.feedback())
        assertNull(round.rotationRate())
    }

    @Test
    fun rotationIsScoredSeparatelyFromTheSpatialMovement() {
        fun withRule(round: Round3d): Round3d {
            round.config = round.config.copy(rotation = RotationRule(RotationDirection.SUPINATION, 30.0, 90.0))
            return round
        }
        // Right movement, rotation reached.
        var round = withRule(Round3d(cfg(PnfPattern.D2_FLEXION, Side.RIGHT)))
        var rep = scored(driveRep(round) { -60.0 * it })[0]
        assertTrue(rep.reachedTop)
        assertEquals(RotationOutcome.REACHED, rep.rotation)
        val peak = assertNotNull(rep.peakRotationDeg)
        assertTrue(peak in 45.0..60.0, "peak before the target zone: $peak")
        assertEquals(1.0, round.rotationRate())

        // Right movement, too little rotation: still a successful spatial rep.
        round = withRule(Round3d(cfg(PnfPattern.D2_FLEXION, Side.RIGHT)))
        rep = scored(driveRep(round) { -10.0 * it })[0]
        assertTrue(rep.reachedTop && rep.spatialScore > 0.95)
        assertEquals(RotationOutcome.NOT_REACHED, rep.rotation)
        assertEquals(listOf("Target reached", "Forearm rotation target not reached"), rep.feedback())

        // Wrong direction counts as not reached, too much as exceeded.
        round = withRule(Round3d(cfg(PnfPattern.D2_FLEXION, Side.RIGHT)))
        assertEquals(RotationOutcome.NOT_REACHED, scored(driveRep(round) { 60.0 * it })[0].rotation)
        round = withRule(Round3d(cfg(PnfPattern.D2_FLEXION, Side.RIGHT)))
        assertEquals(RotationOutcome.EXCEEDED, scored(driveRep(round) { -150.0 * it })[0].rotation)
    }

    private fun rep(
        reached: Boolean,
        rotation: RotationOutcome,
        peak: Double?,
    ): RepResult = RepResult(
        reachedTop = reached,
        fruitsSliced = 3,
        fruitsTotal = 4,
        meanDeviation = 0.05,
        withinTolerance = 0.92,
        spatialScore = 0.8,
        rotation = rotation,
        peakRotationDeg = peak,
    )

    @Test
    fun aRepetitionReportsSpatialAndRotationPerformanceSeparately() {
        val rule = RotationRule(RotationDirection.SUPINATION, 20.0, 90.0)
        // Spatial success with too little rotation: two different verdicts.
        var r = rep(true, RotationOutcome.NOT_REACHED, 12.0).report(rule)
        assertTrue(r.spatialOk && r.spatial.contains("Target reached") && r.spatial.contains("fruit 3/4"))
        val (outcome, text) = assertNotNull(r.rotation, "rotation is assessed")
        assertEquals(RotationOutcome.NOT_REACHED, outcome)
        assertTrue(
            text.contains("Not reached") && text.contains("12° toward supination") && text.contains("20-90°"),
            text,
        )
        // Rotation reached while the target was missed.
        r = rep(false, RotationOutcome.REACHED, 45.0).report(rule)
        assertTrue(!r.spatialOk && r.spatial.contains("Target not reached"))
        assertTrue(assertNotNull(r.rotation).second.startsWith("Reached: 45°"))

        // The other outcomes.
        fun text(
            o: RotationOutcome,
            p: Double?,
        ): String = assertNotNull(rep(true, o, p).report(rule).rotation).second
        assertTrue(text(RotationOutcome.EXCEEDED, 140.0).startsWith("Past the set range"))
        assertTrue(text(RotationOutcome.NOT_REACHED, -15.0).contains("did not turn toward supination"))
        assertTrue(text(RotationOutcome.UNAVAILABLE, null).startsWith("Unavailable"))
    }

    @Test
    fun nothingIsReportedAboutRotationWhenItIsNotAssessed() {
        val r = rep(true, RotationOutcome.DISABLED, null)
        assertNull(r.report(null).rotation)
        val rule = RotationRule.placeholder(RotationDirection.PRONATION)
        assertNull(r.report(rule).rotation, "a disabled outcome is never worded")
        assertTrue(r.report(null).spatialOk)
    }

    @Test
    fun rotationEvaluationBoundaries() {
        val rule = RotationRule(RotationDirection.PRONATION, 20.0, 80.0)
        assertEquals(RotationOutcome.DISABLED, evaluateRotation(null, 0.0, 0.0))
        assertEquals(RotationOutcome.REACHED, evaluateRotation(rule, 20.0, 0.0))
        assertEquals(RotationOutcome.REACHED, evaluateRotation(rule, 80.0, 0.0))
        assertEquals(RotationOutcome.NOT_REACHED, evaluateRotation(rule, 19.9, 0.0))
        assertEquals(RotationOutcome.EXCEEDED, evaluateRotation(rule, 80.1, 0.0))
        assertEquals(RotationOutcome.UNAVAILABLE, evaluateRotation(rule, 50.0, 0.26))
        assertEquals(RotationOutcome.UNAVAILABLE, evaluateRotation(rule, Double.NEGATIVE_INFINITY, 0.0))
    }

    @Test
    fun anIncompleteMovementDoesNotReachTheTargetOrFinishTheRepByItself() {
        val round = Round3d(cfg(PnfPattern.D2_FLEXION, Side.RIGHT))
        val path = round.trajectory
        repeat(8) { round.update(frameAt(path.start, path.tangent(0.0), null), 0.05) }
        assertEquals(Phase.SWIPE, round.phase)
        for (i in 1..20) {
            val t = 0.5 * i.toDouble() / 20.0
            round.update(frameAt(path.point(t), path.tangent(t), null), 0.05)
        }
        assertEquals(Phase.SWIPE, round.phase, "halfway is not the target")
        assertTrue(round.results.isEmpty())
        // Give up after the timeout: scored as not reached.
        val events = round.update(frameAt(path.point(0.5), path.tangent(0.5), null), SWIPE_TIMEOUT)
        val reps = scored(events)
        assertEquals(1, reps.size)
        assertFalse(reps[0].reachedTop)
        assertTrue(reps[0].spatialScore < 0.4, "${reps[0].spatialScore}")
        assertEquals("Target not reached yet. Keep following the path", reps[0].feedback()[0])
    }

    @Test
    fun aStrokeFarFromThePathSlicesNothing() {
        val round = Round3d(cfg(PnfPattern.D2_FLEXION, Side.RIGHT))
        val path = round.trajectory
        repeat(8) { round.update(frameAt(path.start, path.tangent(0.0), null), 0.05) }
        val off = Vec3(0.0, 0.0, 0.0)
        for (i in 1..60) {
            val t = i.toDouble() / 60.0
            // Same path shifted well beyond the tolerance, blade still touches the fruit.
            val p = path.point(t) + Vec3(0.0, -0.3, 0.0) + off
            round.update(frameAt(p, Vec3(0.0, 1.0, 0.0), null), 0.05)
        }
        assertTrue(round.fruits.all { !it.sliced })
    }

    @Test
    fun sensorJitterCannotSliceAFruitOrStartARepTwice() {
        val round = Round3d(cfg(PnfPattern.D2_FLEXION, Side.RIGHT))
        val path = round.trajectory
        // Jitter in and out of the start zone faster than the dwell time: no rep.
        for (i in 0 until 40) {
            val p = if (i % 2 == 0) path.start else path.start + Vec3(0.5, 0.0, 0.0)
            val ev = round.update(frameAt(p, Vec3.Y, null), 0.1)
            assertTrue(ev.none { it is PnfEvent.RepStarted }, "$ev")
        }
        assertEquals(0, round.rep)

        val events = driveRep(round) { null }
        val started = events.count { it is PnfEvent.RepStarted }
        val sliced = events.count { it is PnfEvent.Sliced }
        val tops = events.count { it == PnfEvent.ReachedTop }
        assertEquals(1 to 1, started to tops)
        assertEquals(round.fruits.size, sliced, "each fruit once: $sliced")
        assertEquals(1, round.scoredReps(), "one scored rep")
        val pointsAfter = round.points

        // Hovering at the target and shaking the blade changes nothing once the rep is scored.
        repeat(30) { round.update(frameAt(path.start, Vec3.Y, null), 0.01) }
        assertEquals(pointsAfter, round.points)
        assertEquals(1, round.scoredReps())
    }

    @Test
    fun nothingIsScoredWithoutTrackingAndARepWithAGapIsDiscarded() {
        val round = Round3d(cfg(PnfPattern.D2_FLEXION, Side.RIGHT))
        val path = round.trajectory
        // No data at all: nothing happens, and the loss is reported once.
        assertEquals(listOf<PnfEvent>(PnfEvent.TrackingLost), round.update(null, 0.05))
        assertTrue(round.update(null, 0.05).isEmpty())
        repeat(10) { round.update(null, 0.05) }
        assertEquals(Triple(0, 0L, 0), Triple(round.rep, round.points, round.scoredReps()))
        // Non-finite samples count as lost tracking.
        val bad = Frame(Vec3(Double.NaN, 0.0, 0.0), Vec3.ZERO, null)
        round.update(bad, 0.05)
        assertEquals(0, round.rep)

        // A gap mid-swipe: the rep is discarded and can be repeated.
        repeat(8) { round.update(frameAt(path.start, path.tangent(0.0), null), 0.05) }
        assertEquals(1, round.rep)
        for (i in 1..30) {
            val t = i.toDouble() / 60.0
            round.update(frameAt(path.point(t), path.tangent(t), null), 0.05)
        }
        round.update(null, 0.05)
        val events = mutableListOf<PnfEvent>()
        for (i in 31..60) {
            val t = i.toDouble() / 60.0
            events += round.update(frameAt(path.point(t), path.tangent(t), null), 0.05)
        }
        for (i in 1..20) {
            val p = path.point(1.0 - i.toDouble() / 20.0)
            events += round.update(frameAt(p, -path.tangent(0.5), null), 0.05)
        }
        assertTrue(PnfEvent.RepDiscarded in events, "$events")
        assertTrue(scored(events).isEmpty(), "a rep with a tracking gap never scores")
        assertEquals(Triple(1, 0, 0), Triple(round.discarded, round.rep, round.scoredReps()))
        assertEquals(Phase.GO_TO_START, round.phase)
    }

    @Test
    fun aGapNeverSlicesFruitAcrossIt() {
        val round = Round3d(cfg(PnfPattern.D2_FLEXION, Side.RIGHT))
        val path = round.trajectory
        repeat(8) { round.update(frameAt(path.start, path.tangent(0.0), null), 0.05) }
        round.update(null, 0.05)
        val first = round.fruits[0]
        val ev = round.update(frameAt(first.pos, path.tangent(0.4), null), 0.05)
        assertTrue(ev.none { it is PnfEvent.Sliced }, "first sample after a gap")
    }

    @Test
    fun rotationEnabledWithUnreliableDataCannotProduceAScoredRep() {
        val round = Round3d(cfg(PnfPattern.D2_FLEXION, Side.RIGHT))
        round.config = round.config.copy(rotation = RotationRule(RotationDirection.SUPINATION, 20.0, 120.0))
        val events = driveRep(round) { null }
        assertTrue(scored(events).isEmpty())
        assertTrue(PnfEvent.RepDiscarded in events)
        assertEquals(100L * round.fruits.count { it.sliced }, round.points)
    }

    @Test
    fun anUnplayedRoundScoresAPositiveZero() {
        val round = Round3d(cfg(PnfPattern.D2_FLEXION, Side.RIGHT))
        val fraction = round.spatialFraction()
        assertTrue(fraction == 0.0)
        assertTrue(1.0 / fraction > 0.0, "would print as -0%")
        assertEquals("0", String.format(Locale.ROOT, "%.0f", fraction * 100.0))
    }

    @Test
    fun theRoundFinishesAfterTheRequestedScoredReps() {
        val round = Round3d(cfg(PnfPattern.D1_FLEXION, Side.LEFT))
        val all = mutableListOf<PnfEvent>()
        all += driveRep(round) { null }
        all += driveRep(round) { null }
        assertEquals(2, scored(all).size)
        assertEquals(Phase.DONE, round.phase)
        assertTrue(PnfEvent.Finished in all)
        assertTrue(round.update(frameAt(Vec3.ZERO, Vec3.Y, null), 0.1).isEmpty())
        assertTrue(abs(round.spatialFraction() - 1.0) < 0.05, "${round.spatialFraction()}")
    }

    @Test
    fun assistanceAndDifficultyChangeTargetsButNotTheRules() {
        val easy =
            Round3d(PnfConfig(PnfPattern.D2_FLEXION, Side.RIGHT, difficulty = Difficulty.EASY, assistance = Assistance.ASSISTED))
        val hard = Round3d(PnfConfig(PnfPattern.D2_FLEXION, Side.RIGHT, difficulty = Difficulty.HARD, assistance = Assistance.OFF))
        assertTrue(easy.fruits.size < hard.fruits.size)
        assertTrue(easy.fruits[0].radius > hard.fruits[0].radius * 2.0)
        assertTrue(Assistance.GUIDE.showsGuide() && !Assistance.OFF.showsGuide())
    }
}
