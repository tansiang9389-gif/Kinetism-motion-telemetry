package com.kinetism.domain.sim

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.game.pnf3d.ElbowMode
import com.kinetism.domain.game.pnf3d.Frame
import com.kinetism.domain.game.pnf3d.Phase
import com.kinetism.domain.game.pnf3d.PnfConfig
import com.kinetism.domain.game.pnf3d.PnfEvent
import com.kinetism.domain.game.pnf3d.PnfPattern
import com.kinetism.domain.game.pnf3d.RepResult
import com.kinetism.domain.game.pnf3d.RotationOutcome
import com.kinetism.domain.game.pnf3d.RotationRule
import com.kinetism.domain.game.pnf3d.Round3d
import com.kinetism.domain.game.pnf3d.Trajectory
import com.kinetism.domain.kinematics.ArmPose
import com.kinetism.domain.kinematics.ArmSkeleton
import com.kinetism.domain.kinematics.Calibration
import com.kinetism.domain.kinematics.ForwardCaptureResult
import com.kinetism.domain.kinematics.JointPose
import com.kinetism.domain.kinematics.PoseAccumulator
import com.kinetism.domain.kinematics.RotationCalibration
import com.kinetism.domain.kinematics.RotationDirection
import com.kinetism.domain.kinematics.RotationResult
import com.kinetism.domain.kinematics.SAMPLES_PER_POSE
import com.kinetism.domain.kinematics.SimArm
import com.kinetism.domain.kinematics.captureForward
import com.kinetism.domain.kinematics.captureRest
import com.kinetism.domain.kinematics.relativeOrientation
import com.kinetism.domain.kinematics.skeleton
import com.kinetism.domain.kinematics.skeletonWithHand
import com.kinetism.domain.math.Vec3
import com.kinetism.domain.math.fmax
import com.kinetism.domain.math.fmin
import com.kinetism.domain.math.toDegrees
import kotlin.math.abs
import kotlin.math.acos
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

class ScenariosTest {
    private val sides = listOf(Side.RIGHT, Side.LEFT)

    private fun calibrate(side: Side): Pair<Calibration, RotationCalibration> {
        val sim = SimArm(side)
        val acc = PoseAccumulator()
        repeat(SAMPLES_PER_POSE) {
            val (u, f) = sim.quats()
            acc.push(u, f)
        }
        val rest = assertNotNull(captureRest(acc))
        acc.clear()
        sim.elevationDeg = 60.0
        sim.planeDeg = 90.0
        repeat(SAMPLES_PER_POSE) {
            val (u, f) = sim.quats()
            acc.push(u, f)
        }
        val cal = (captureForward(rest, acc) as? ForwardCaptureResult.Ok)?.calibration ?: fail("forward pose refused")
        val (u, f) = sim.quats()
        val rel = assertNotNull(relativeOrientation(u, f, cal.forearmYawOffset))
        val rot =
            assertNotNull(RotationCalibration.create(rel, assertNotNull(cal.forearmAxis), cal.forearmYawOffset))
                .withPalm(cal.neutralPalmInSensor(f, side))
        return Pair(cal, rot)
    }

    /**
     * The whole chain a live sensor goes through: quaternions, calibration, forward kinematics,
     * rotation estimate, game frame.
     */
    private fun pipelineFrame(
        pose: ScenarioPose,
        side: Side,
        cal: Calibration,
        rot: RotationCalibration,
    ): Frame? {
        val arm = SimArm(side)
        arm.applyState(pose.state)
        val (u, f) = arm.quats()
        val forearm = if (pose.quality != LinkQuality.FOREARM_MISSING) f else null
        if (pose.quality == LinkQuality.SILENT) return null
        val measured = cal.pose(u, forearm, side)
        val rotation = (rot.estimate(u, forearm, side) as? RotationResult.Ok)?.rotation?.angleDeg
        val sk = handSkeleton(measured, rot, rotation, side)
        return Frame.fromSkeleton(sk, rotation)
    }

    /** The arm the tracker draws: palm from the forearm sensor's full orientation. */
    private fun handSkeleton(
        measured: ArmPose,
        rot: RotationCalibration,
        rotation: Double?,
        side: Side,
    ): ArmSkeleton {
        val q = measured.forearmOrientation
        val palm = rot.palmSensor
        return if (q != null && palm != null) {
            skeletonWithHand(measured.upperDir, measured.forearmDir, q.rotate(palm), side)
        } else {
            skeleton(measured.upperDir, measured.forearmDir, rotation, side)
        }
    }

    private fun truth(
        pose: ScenarioPose,
        side: Side,
    ): Vec3 = pose.state.skeleton(side).wrist

    @Test
    fun theEstimatedWristFollowsTheForwardKinematicsModel() {
        // Sensor quaternions -> calibration -> FK reproduces the true wrist.
        for (side in sides) {
            val (cal, rot) = calibrate(side)
            val config = PnfConfig(PnfPattern.D2_FLEXION, side)
            for (scenario in Scenario.ALL) {
                if (scenario == Scenario.SENSOR_DROPOUT || scenario == Scenario.FOREARM_DROPOUT) continue
                for (i in 0 until 16) {
                    val t = 0.5 * i.toDouble()
                    val pose = scenario.sampleFor(config, t)
                    val frame = assertNotNull(pipelineFrame(pose, side, cal, rot))
                    assertTrue(
                        (frame.wrist - truth(pose, side)).length() < 0.02,
                        "$side $scenario t=$t: ${frame.wrist} vs ${truth(pose, side)}",
                    )
                }
            }
        }
    }

    @Test
    fun theSimulatorAndTheGameUseTheSamePositions() {
        for (pattern in PnfPattern.ALL) {
            for (side in sides) {
                val config = PnfConfig(pattern, side, reach = 0.8, startShiftDeg = Pair(5.0, 10.0))
                val path = Trajectory.fromConfig(config)
                val scenario =
                    when (pattern) {
                        PnfPattern.D1_FLEXION -> Scenario.D1_FLEXION
                        PnfPattern.D1_EXTENSION -> Scenario.D1_EXTENSION
                        PnfPattern.D2_FLEXION -> Scenario.D2_FLEXION
                        PnfPattern.D2_EXTENSION -> Scenario.D2_EXTENSION
                    }
                assertEquals(pattern, scenario.targetPattern())
                for (i in 0..12) {
                    // Progress along the cycle -> progress along the path (hold, move, ...).
                    val t = 1.0 + 3.0 * i.toDouble() / 12.0
                    val progress = cycleProgress(t)
                    val wrist = truth(scenario.sampleFor(config, t), side)
                    assertTrue(
                        (wrist - path.point(progress)).length() < 0.02,
                        "$pattern $side t=$t: $wrist vs ${path.point(progress)}",
                    )
                }
            }
        }
    }

    private val patternScenarios =
        listOf(Scenario.D1_FLEXION, Scenario.D1_EXTENSION, Scenario.D2_FLEXION, Scenario.D2_EXTENSION, Scenario.D2_NO_ROTATION)

    @Test
    fun everySimulatedJointAngleStaysContinuous() {
        val dt = 0.05
        for (side in sides) {
            val config = PnfConfig(PnfPattern.D2_FLEXION, side)
            for (scenario in Scenario.ALL) {
                var prev: ScenarioPose? = null
                for (i in 0 until 400) {
                    val pose = scenario.sampleFor(config, dt * i.toDouble())
                    val p = prev
                    if (p != null) {
                        val who = "$scenario $side frame $i"
                        assertTrue(abs(pose.state.elbowDeg - p.state.elbowDeg) < 6.0, "elbow step $who")
                        assertTrue(abs(pose.state.pronationDeg - p.state.pronationDeg) < 6.0, "forearm step $who")
                        val turn = acos(abs((p.state.humerus.conjugate() * pose.state.humerus).w).coerceIn(0.0, 1.0)) * 2.0
                        assertTrue(turn.toDegrees() < 6.0, "shoulder step $who")
                        val a = p.state.skeleton(side)
                        val b = pose.state.skeleton(side)
                        assertTrue((a.wrist - b.wrist).length() < 0.09, "wrist jump $who")
                    }
                    prev = pose
                }
            }
        }
    }

    @Test
    fun patternScenariosBendAndStraightenTheElbowWithTheShoulder() {
        val config = PnfConfig(PnfPattern.D2_FLEXION, Side.RIGHT)

        fun elbowRange(scenario: Scenario): Double {
            val v = (0 until 160).map { scenario.sampleFor(config, 0.05 * it.toDouble()).state.elbowDeg }
            return v.fold(-Double.MAX_VALUE) { a, b -> fmax(a, b) } - v.fold(Double.MAX_VALUE) { a, b -> fmin(a, b) }
        }
        for (scenario in patternScenarios) {
            assertTrue(elbowRange(scenario) > 25.0, "$scenario: the elbow visibly bends and straightens")
        }
        // Straight-elbow variation is a separate setting, not forced on or off.
        val straight = config.copy(elbowMode = ElbowMode.STRAIGHT)
        val d2 = Scenario.D2_FLEXION
        val flat = (0 until 160).map { d2.sampleFor(straight, 0.05 * it.toDouble()).state.elbowDeg }
        assertTrue(flat.all { abs(it) < 1e-12 })

        // At the start of a D2 swipe the elbow is bent; at the end it is nearly straight.
        fun at(t: Double): Double = d2.sampleFor(config, t).state.elbowDeg
        assertTrue(at(0.5) > 30.0, "bent at the start: ${at(0.5)}")
        assertTrue(
            at(4.2) < 30.0 && at(4.2) < at(0.5),
            "the elbow has straightened by the end of the reach: ${at(4.2)} (start ${at(0.5)})",
        )
    }

    @Test
    fun thePalmAndElbowSeenByTheSensorsMatchTheSimulatedJoints() {
        // quaternions -> calibration -> estimates must agree with what was simulated, through the
        // whole diagonal, with a bent elbow and humeral rotation in play.
        for (side in sides) {
            val (cal, rot) = calibrate(side)
            val config = PnfConfig(PnfPattern.D2_FLEXION, side)
            for (scenario in patternScenarios) {
                for (i in 0 until 48) {
                    val t = 0.2 * i.toDouble()
                    val pose = scenario.sampleFor(config, t)
                    val arm = SimArm(side)
                    arm.applyState(pose.state)
                    val (u, f) = arm.quats()
                    val who = "$scenario $side t=$t"
                    val measured = cal.pose(u, f, side)
                    val elbow = assertNotNull(measured.elbowFlexionDeg)
                    assertTrue(abs(elbow - pose.state.elbowDeg) < 1.0, "elbow $who: $elbow vs ${pose.state.elbowDeg}")
                    val est =
                        (rot.estimate(u, f, side) as? RotationResult.Ok)?.rotation ?: fail("a reliable estimate")
                    assertTrue(
                        abs(est.angleDeg - pose.state.pronationDeg) < 1.0,
                        "forearm rotation $who: ${est.angleDeg} vs ${pose.state.pronationDeg}",
                    )
                    // The palm the renderer gets is the simulated palm.
                    val shown = handSkeleton(measured, rot, est.angleDeg, side)
                    val expected = pose.state.skeleton(side)
                    assertTrue(shown.palmNormal.angleTo(expected.palmNormal).toDegrees() < 1.5, "palm $who")
                    assertTrue(shown.thumbDir.angleTo(expected.thumbDir).toDegrees() < 1.5, "thumb $who")
                    assertTrue((shown.wrist - expected.wrist).length() < 0.02, "wrist $who")
                }
            }
        }
    }

    @Test
    fun thePalmVisiblyTurnsDuringTheDiagonalsAndStaysPutWithoutForearmRotation() {
        val config = PnfConfig(PnfPattern.D2_FLEXION, Side.RIGHT)

        fun palmTurn(scenario: Scenario): Double {
            val states = (0 until 160).map { scenario.sampleFor(config, 0.05 * it.toDouble()).state }
            val normals = states.map { it.skeleton(Side.RIGHT).palmNormal }
            var most = 0.0
            for (a in normals) {
                for (b in normals) {
                    most = fmax(most, a.angleTo(b).toDegrees())
                }
            }
            return most
        }
        assertTrue(palmTurn(Scenario.D2_FLEXION) > 60.0, "the palm rotates with the forearm")
        assertTrue(palmTurn(Scenario.D1_FLEXION) > 60.0)
        // The palm also turns with the shoulder, but the forearm angle itself stays 0.
        val noRotation = Scenario.D2_NO_ROTATION
        val neutral = (0 until 160).map { noRotation.sampleFor(config, 0.05 * it.toDouble()).state.pronationDeg }
        assertTrue(neutral.all { it == 0.0 })
    }

    @Test
    fun leftArmScenariosMirrorTheRightArm() {
        for (scenario in Scenario.ALL) {
            val right = PnfConfig(scenario.targetPattern(), Side.RIGHT)
            val left = PnfConfig(scenario.targetPattern(), Side.LEFT)
            for (i in 0 until 16) {
                val t = 0.5 * i.toDouble()
                val r = truth(scenario.sampleFor(right, t), Side.RIGHT)
                val l = truth(scenario.sampleFor(left, t), Side.LEFT)
                assertTrue((Vec3(-r.x, r.y, r.z) - l).length() < 1e-9, "$scenario t=$t")
            }
        }
    }

    @Test
    fun upperArmAndForearmRotationsAreIndependentlyVisible() {
        val side = Side.RIGHT
        val (cal, rot) = calibrate(side)

        fun at(
            plane: Double,
            elevation: Double,
            axial: Double,
            pron: Double,
        ): ScenarioPose = ScenarioPose(
            JointPose(planeDeg = plane, elevationDeg = elevation, axialDeg = axial, elbowDeg = 0.0, pronationDeg = pron).state(side),
            LinkQuality.GOOD,
        )

        fun frame(p: ScenarioPose): Frame = assertNotNull(pipelineFrame(p, side, cal, rot))
        val neutral = frame(at(90.0, 60.0, 0.0, 0.0))
        val turned = frame(at(90.0, 60.0, 0.0, 70.0))
        assertTrue((neutral.wrist - turned.wrist).length() < 1e-6, "forearm roll leaves the wrist where it is")
        assertTrue(abs(assertNotNull(turned.rotationDeg) - 70.0) < 0.5)
        val shoulder = frame(at(90.0, 100.0, 0.0, 0.0))
        assertTrue((shoulder.wrist - neutral.wrist).length() > 0.3)
        assertTrue(abs(assertNotNull(shoulder.rotationDeg)) < 0.5, "shoulder motion reads no forearm rotation")
        // Humeral rotation turns upper arm and forearm together: no forearm-rotation reading.
        val axial = frame(at(90.0, 60.0, 50.0, 0.0))
        assertTrue(abs(assertNotNull(axial.rotationDeg)) < 0.5, "${axial.rotationDeg}")
        assertTrue((axial.wrist - neutral.wrist).length() < 1e-6, "a straight arm's wrist does not move")
    }

    private fun play(
        scenario: Scenario,
        rule: RotationRule?,
        cycles: Int,
    ): Round3d {
        val side = Side.RIGHT
        val (cal, rot) = calibrate(side)
        val config = PnfConfig(scenario.targetPattern(), side, reps = 3, rotation = rule)
        val round = Round3d(config)
        val dt = 0.05
        var t = 0.0
        while (t < CYCLE_SECONDS * cycles.toDouble()) {
            val pose = scenario.sampleFor(config, t)
            round.update(pipelineFrame(pose, side, cal, rot), dt)
            t += dt
        }
        return round
    }

    private val supinationRule = RotationRule(RotationDirection.SUPINATION, 30.0, 100.0)

    @Test
    fun everyDiagonalScenarioSlicesFruitAlongThe3dPath() {
        for (scenario in listOf(Scenario.D1_FLEXION, Scenario.D1_EXTENSION, Scenario.D2_FLEXION, Scenario.D2_EXTENSION)) {
            val round = play(scenario, null, 3)
            assertEquals(3, round.scoredReps(), "$scenario: ${round.results}")
            assertEquals(Phase.DONE, round.phase)
            assertTrue(round.results.all { it.reachedTop && it.fruitsSliced == it.fruitsTotal }, "$scenario")
            assertTrue(round.spatialFraction() > 0.9, "$scenario")
        }
    }

    @Test
    fun theGameWorksWithoutRotationAndRotationAddsASeparateResult() {
        val plain = play(Scenario.D2_FLEXION, null, 3)
        assertEquals(3, plain.scoredReps())
        assertTrue(plain.results.all { it.rotation == RotationOutcome.DISABLED })
        assertNull(plain.rotationRate())

        val rotated = play(Scenario.D2_FLEXION, supinationRule, 3)
        assertEquals(3, rotated.scoredReps())
        assertEquals(1.0, rotated.rotationRate())
        assertTrue(abs(rotated.spatialFraction() - plain.spatialFraction()) < 0.02)

        // Same movement with the forearm held neutral: spatial success, rotation not reached.
        val missing = play(Scenario.D2_NO_ROTATION, supinationRule, 3)
        assertEquals(3, missing.scoredReps())
        assertTrue(missing.results.all { it.reachedTop && it.rotation == RotationOutcome.NOT_REACHED })
        assertEquals(0.0, missing.rotationRate())
        assertTrue(abs(missing.spatialFraction() - plain.spatialFraction()) < 0.02)
    }

    @Test
    fun incorrectOrIncompleteMovementsDoNotScoreAsSuccesses() {
        val incomplete = play(Scenario.INCOMPLETE_D2, null, 3)
        assertTrue(incomplete.results.all { !it.reachedTop })
        assertEquals(0, incomplete.scoredReps(), "${incomplete.results}")

        val wrong = play(Scenario.WRONG_DIAGONAL, null, 3)
        assertTrue(wrong.results.all { !it.reachedTop || it.fruitsSliced < it.fruitsTotal }, "${wrong.results}")
        assertEquals(0, wrong.scoredReps())
    }

    @Test
    fun sensorProblemsNeverProduceAScoredRep() {
        for (scenario in listOf(Scenario.SENSOR_DROPOUT, Scenario.FOREARM_DROPOUT)) {
            for (rule in listOf(null, supinationRule)) {
                val round = play(scenario, rule, 2)
                assertEquals(0, round.scoredReps(), "$scenario $rule: ${round.results}")
                assertTrue(round.discarded >= 1, "$scenario $rule")
            }
        }
    }

    @Test
    fun anInvalidCalibrationOrEstimateCannotScore() {
        // Orientations the calibration cannot use give no frame, so nothing is scored.
        val round = Round3d(PnfConfig(PnfPattern.D2_FLEXION, Side.RIGHT))
        repeat(200) {
            assertTrue(round.update(null, 0.05).all { it == PnfEvent.TrackingLost })
        }
        assertEquals(Triple(0, 0, 0L), Triple(round.scoredReps(), round.rep, round.points))
        // A missing forearm is lost tracking, not a guessed wrist.
        var sk = skeleton(Vec3.X, null, null, Side.RIGHT)
        assertNull(Frame.fromSkeleton(sk, null))
        sk = skeleton(Vec3.X, Vec3.X, null, Side.RIGHT)
        assertNotNull(Frame.fromSkeleton(sk, null))
    }

    @Test
    fun collisionUsesTrue3dPositionsNotAProjection() {
        // A fruit directly behind the blade in depth (same x/z, different y) is not sliced.
        val side = Side.RIGHT
        val round = Round3d(PnfConfig(PnfPattern.D2_FLEXION, side))
        val path = round.trajectory
        val fruit = round.fruits[0].pos

        fun frame(
            wrist: Vec3,
            bladeTip: Vec3,
        ): Frame = Frame(wrist, bladeTip, null)
        repeat(8) { round.update(frame(path.start, path.start + path.tangent(0.0).scale(0.42)), 0.05) }
        val behind = Vec3(fruit.x, fruit.y - 0.5, fruit.z)
        val ev = round.update(frame(behind, behind + Vec3(0.0, 0.2, 0.0)), 0.05)
        assertTrue(ev.none { it is PnfEvent.Sliced }, "a fruit in front of or behind the blade is not hit")
        val onIt = round.update(frame(path.point(0.35), fruit), 0.05)
        assertTrue(onIt.any { it is PnfEvent.Sliced }, "$onIt")
    }

    @Test
    fun everyScenarioProducesFiniteValidArmStatesForBothArms() {
        for (scenario in Scenario.ALL) {
            for (side in sides) {
                val config = PnfConfig(scenario.targetPattern(), side)
                for (i in 0 until 40) {
                    val p = scenario.sampleFor(config, 0.25 * i.toDouble())
                    assertTrue(p.state.elbowDeg.isFinite() && p.state.pronationDeg.isFinite())
                    assertTrue(abs(p.state.humerus.norm() - 1.0) < 1e-9)
                    assertTrue(p.state.elbowDeg in 0.0..145.0, "$scenario: elbow limits")
                }
            }
        }
        val config = PnfConfig(PnfPattern.D2_FLEXION, Side.RIGHT)
        val nan = Scenario.D2_FLEXION.sampleFor(config, Double.NaN).state
        assertTrue(nan.humerus.norm().isFinite())
    }

    @Test
    fun scenariosCoverTheRequestedMotions() {
        val config = PnfConfig(PnfPattern.D2_FLEXION, Side.RIGHT)

        fun max(
            s: Scenario,
            f: (ScenarioPose) -> Double,
        ): Double = (0 until 64).fold(0.0) { m, i -> fmax(m, abs(f(s.sampleFor(config, 0.125 * i.toDouble())))) }
        assertTrue(max(Scenario.ELBOW_FLEX_EXT) { it.state.elbowDeg } > 100.0)
        assertTrue(max(Scenario.FOREARM_ROTATION) { it.state.pronationDeg } > 60.0)
        assertTrue(max(Scenario.D2_FLEXION) { it.state.pronationDeg } > 40.0)
        val abductionPeak =
            max(Scenario.SHOULDER_ABDUCTION) {
                val upper = it.state.directions().first
                upper.angleTo(Vec3.DOWN).toDegrees()
            }
        assertTrue(abductionPeak > 100.0)
        // Shoulder flexion goes forward, abduction goes out to the side.
        val flexion = Scenario.SHOULDER_FLEXION.sampleFor(config, 4.2).state
        val flexionUpper = flexion.directions().first
        assertTrue(flexionUpper.y > 0.5 && abs(flexionUpper.x) < 0.1)
        val abduction = Scenario.SHOULDER_ABDUCTION.sampleFor(config, 4.2).state
        val abductionUpper = abduction.directions().first
        assertTrue(abductionUpper.x > 0.5 && abs(abductionUpper.y) < 0.1)
        val qualities = (0 until 64).map { Scenario.SENSOR_DROPOUT.sampleFor(config, 0.125 * it.toDouble()).quality }
        assertTrue(LinkQuality.SILENT in qualities && LinkQuality.GOOD in qualities)
        assertEquals(LinkQuality.NOISY, Scenario.NOISY_LINK.sampleFor(config, 1.0).quality)
    }

    @Test
    fun scoredRepsAreReportedThroughEventsWithBothComponents() {
        val side = Side.RIGHT
        val (cal, rot) = calibrate(side)
        val config = PnfConfig(PnfPattern.D2_FLEXION, side, reps = 1, rotation = supinationRule)
        val round = Round3d(config)
        var scored: RepResult? = null
        var t = 0.0
        while (t < CYCLE_SECONDS) {
            val pose = Scenario.D2_FLEXION.sampleFor(config, t)
            for (e in round.update(pipelineFrame(pose, side, cal, rot), 0.05)) {
                if (e is PnfEvent.RepScored) {
                    scored = e.result
                }
            }
            t += 0.05
        }
        val rep = assertNotNull(scored, "a scored rep")
        assertTrue(rep.reachedTop && rep.rotation == RotationOutcome.REACHED)
        assertTrue(assertNotNull(rep.peakRotationDeg) > 30.0)
    }
}
