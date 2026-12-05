package com.kinetism.domain.kinematics

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.math.Quat
import com.kinetism.domain.math.Vec3
import com.kinetism.domain.math.toDegrees
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Port of the `forearm.rs` unit tests. */
class ForearmTest {
    private fun fillWithSim(
        acc: PoseAccumulator,
        sim: SimArm,
    ) {
        repeat(SAMPLES_PER_POSE) {
            val (u, f) = sim.quats()
            acc.push(u, f)
        }
    }

    /** Calibrate a simulated arm and capture its neutral forearm position. */
    private fun calibrated(side: Side): Pair<SimArm, RotationCalibration> {
        val sim = SimArm(side)
        val acc = PoseAccumulator()
        fillWithSim(acc, sim)
        val rest = assertNotNull(captureRest(acc), "rest")
        acc.clear()
        sim.elevationDeg = 60.0
        sim.planeDeg = 90.0
        fillWithSim(acc, sim)
        val cal = assertIs<ForwardCaptureResult.Ok>(captureForward(rest, acc), "forward").calibration
        val (u, f) = sim.quats()
        val rel = assertNotNull(relativeOrientation(u, f, cal.forearmYawOffset))
        val rot = assertNotNull(RotationCalibration.create(rel, assertNotNull(cal.forearmAxis), cal.forearmYawOffset))
        return Pair(sim, rot)
    }

    private fun estimate(
        sim: SimArm,
        rot: RotationCalibration,
    ): RotationResult {
        val (u, f) = sim.quats()
        return rot.estimate(u, f, sim.side)
    }

    /** Rust `Result::unwrap` on an estimate. */
    private fun RotationResult.unwrap(): ForearmRotation = assertIs<RotationResult.Ok>(this, "$this").rotation

    @Test
    fun neutralReadsZeroAndNeutral() {
        for (side in listOf(Side.RIGHT, Side.LEFT)) {
            val (sim, rot) = calibrated(side)
            val r = estimate(sim, rot).unwrap()
            assertTrue(abs(r.angleDeg) < 0.5, "$side: ${r.angleDeg}")
            assertEquals(RotationDirection.NEUTRAL, r.direction)
        }
    }

    @Test
    fun recoversPronationAndSupinationForBothArms() {
        for (side in listOf(Side.RIGHT, Side.LEFT)) {
            val (sim, rot) = calibrated(side)
            for (truth in listOf(-80.0, -45.0, -10.0, 10.0, 30.0, 60.0, 85.0)) {
                sim.pronationDeg = truth
                val r = estimate(sim, rot).unwrap()
                assertTrue(abs(r.angleDeg - truth) < 0.5, "$side: $truth read as ${r.angleDeg}")
                assertEquals(
                    if (truth > 0.0) RotationDirection.PRONATION else RotationDirection.SUPINATION,
                    r.direction,
                    "$side $truth",
                )
            }
        }
    }

    @Test
    fun rotationIsIndependentOfShoulderPositionAndElbowFlexion() {
        for (side in listOf(Side.RIGHT, Side.LEFT)) {
            val (sim, rot) = calibrated(side)
            sim.pronationDeg = 40.0
            for ((e, p, el) in listOf(
                Triple(0.0, 0.0, 0.0),
                Triple(90.0, 0.0, 0.0),
                Triple(150.0, -20.0, 0.0),
                Triple(45.0, 70.0, 60.0),
                Triple(120.0, 30.0, 110.0),
            )) {
                sim.elevationDeg = e
                sim.planeDeg = p
                sim.elbowDeg = el
                val r = estimate(sim, rot).unwrap()
                assertTrue(abs(r.angleDeg - 40.0) < 0.5, "$side e=$e p=$p elbow=$el: ${r.angleDeg}")
            }
        }
    }

    @Test
    fun rotationWrapsInsteadOfJumpingPast180Degrees() {
        val (sim, rot) = calibrated(Side.RIGHT)
        sim.pronationDeg = 170.0
        val a = estimate(sim, rot).unwrap().angleDeg
        sim.pronationDeg = 190.0
        val b = estimate(sim, rot).unwrap().angleDeg
        assertTrue(abs(a - 170.0) < 0.5)
        assertTrue(abs(b + 170.0) < 0.5, "190 deg wraps to -170: $b")
    }

    @Test
    fun unreliableInputsAreRefusedNotGuessed() {
        val (sim, rot) = calibrated(Side.RIGHT)
        val (u, f) = sim.quats()
        assertEquals(RotationResult.Err(Unreliable.NO_FOREARM_SENSOR), rot.estimate(u, null, Side.RIGHT))
        assertEquals(
            RotationResult.Err(Unreliable.INVALID_DATA),
            rot.estimate(Quat(0.0, 0.0, 0.0, 0.0), f, Side.RIGHT),
        )
        assertEquals(
            RotationResult.Err(Unreliable.INVALID_DATA),
            rot.estimate(u, Quat(Double.NaN, 0.0, 0.0, 1.0), Side.RIGHT),
        )
        // Forearm flipped 180 deg about an axis perpendicular to its own axis.
        val flipped = f * Quat.fromAxisAngle(Vec3(0.3, 0.0, 1.0), PI)
        val r = rot.estimate(u, flipped, Side.RIGHT)
        assertTrue(
            r == RotationResult.Err(Unreliable.SWING_TOO_LARGE) ||
                (r is RotationResult.Ok && r.rotation.swingDeg > 90.0),
            "$r",
        )
    }

    @Test
    fun swingTwistSeparatesTheTwoParts() {
        val axis = Vec3(0.0, 0.0, -1.0)
        val swing = Quat.fromAxisAngle(Vec3.X, 1.0)
        val twist = Quat.fromAxisAngle(axis, 0.6)
        val (t, s) = assertNotNull(swingTwist(swing * twist, axis))
        assertTrue(abs(t - 0.6) < 1e-9, "$t")
        assertTrue(abs(s - 1.0.toDegrees()) < 1e-6, "$s")
        // q and -q are the same rotation.
        val q = swing * twist
        val neg = Quat(-q.w, -q.x, -q.y, -q.z)
        assertTrue(abs(assertNotNull(swingTwist(neg, axis)).twistRad - 0.6) < 1e-9)
        assertNull(swingTwist(Quat(0.0, 0.0, 0.0, 0.0), axis))
        assertNull(swingTwist(Quat.IDENTITY, Vec3.ZERO))
    }

    @Test
    fun directionUsesASmallNeutralDeadband() {
        assertEquals(RotationDirection.NEUTRAL, directionOf(0.0))
        assertEquals(RotationDirection.NEUTRAL, directionOf(NEUTRAL_DEADBAND_DEG))
        assertEquals(RotationDirection.PRONATION, directionOf(3.5))
        assertEquals(RotationDirection.SUPINATION, directionOf(-3.5))
    }

    @Test
    fun neutralCaptureNeedsStillnessAndAveragesTheSamples() {
        val base = Quat.fromAxisAngle(Vec3.Y, 0.4)
        val acc = NeutralAccumulator()
        for (i in 0 until NEUTRAL_SAMPLES - 1) {
            val jitter = Quat.fromAxisAngle(Vec3.X, 0.002 * (i % 3).toDouble())
            assertIs<NeutralStatus.Collecting>(acc.push(base * jitter))
        }
        val done = assertIs<NeutralStatus.Done>(acc.push(base), "done after enough samples")
        assertTrue(abs((base.conjugate() * done.mean).w) > 0.9999)

        // Moving restarts the collection.
        val moving = NeutralAccumulator()
        assertIs<NeutralStatus.Collecting>(moving.push(base))
        val far = base * Quat.fromAxisAngle(Vec3.X, 0.5)
        assertEquals(NeutralStatus.Moving, moving.push(far))
        assertEquals(NeutralStatus.Moving, moving.push(Quat(0.0, 0.0, 0.0, 0.0)))
        assertTrue(moving.progress() < 0.01f, "an invalid sample clears the capture")
    }

    @Test
    fun calibrationRejectsInvalidInputs() {
        assertNull(RotationCalibration.create(Quat(0.0, 0.0, 0.0, 0.0), Vec3.X, 0.0))
        assertNull(RotationCalibration.create(Quat.IDENTITY, Vec3.ZERO, 0.0))
    }

    @Test
    fun restOnlyCalibrationStillGivesRotation() {
        // Skipping the forward pose leaves the sensors' relative yaw unknown, so the neutral
        // capture (which uses the same offset) must still read ~0 at neutral.
        val sim = SimArm(Side.RIGHT)
        val acc = PoseAccumulator()
        fillWithSim(acc, sim)
        val rest = assertNotNull(captureRest(acc))
        val cal = calibrationWithoutForwardPose(rest, Side.RIGHT)
        val (u, f) = sim.quats()
        val rel = assertNotNull(relativeOrientation(u, f, cal.forearmYawOffset))
        val rot = assertNotNull(RotationCalibration.create(rel, assertNotNull(cal.forearmAxis), cal.forearmYawOffset))
        assertTrue(abs(estimate(sim, rot).unwrap().angleDeg) < 0.5)
        sim.pronationDeg = 50.0
        // The yaw offset is wrong here, but the shoulder is at rest, so twist is unaffected.
        val angle = estimate(sim, rot).unwrap().angleDeg
        assertTrue(abs(angle - 50.0) < 0.5, "$angle")
    }
}
