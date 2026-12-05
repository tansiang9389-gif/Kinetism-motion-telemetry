package com.kinetism.domain.kinematics

import com.kinetism.domain.clinical.Side
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Port of the `kinematics.rs` unit tests. */
class KinematicsTest {
    private fun calibrate(sim: SimArm): Calibration {
        val acc = PoseAccumulator()
        sim.elevationDeg = 0.0
        sim.elbowDeg = 0.0
        repeat(SAMPLES_PER_POSE) {
            val (u, f) = sim.quats()
            acc.push(u, f)
        }
        val rest = assertNotNull(captureRest(acc), "rest capture")
        acc.clear()
        sim.elevationDeg = 60.0
        sim.planeDeg = 90.0
        repeat(SAMPLES_PER_POSE) {
            val (u, f) = sim.quats()
            acc.push(u, f)
        }
        return assertIs<ForwardCaptureResult.Ok>(captureForward(rest, acc), "forward capture").calibration
    }

    @Test
    fun recoversAbductionPlaneAndElbowForBothSides() {
        for (side in listOf(Side.RIGHT, Side.LEFT)) {
            val sim = SimArm(side)
            val cal = calibrate(sim)
            for ((e, p, el) in listOf(
                Triple(90.0, 0.0, 0.0),
                Triple(45.0, 10.0, 30.0),
                Triple(150.0, -20.0, 90.0),
                Triple(60.0, 90.0, 0.0),
            )) {
                sim.elevationDeg = e
                sim.planeDeg = p
                sim.elbowDeg = el
                val (u, f) = sim.quats()
                val pose = cal.pose(u, f, side)
                assertTrue(abs(pose.elevationDeg - e) < 0.5, "$side elevation ${pose.elevationDeg} vs $e")
                assertTrue(abs(pose.planeDeg!! - p) < 0.5, "$side plane ${pose.planeDeg} vs $p")
                assertTrue(abs(pose.elbowFlexionDeg!! - el) < 0.5, "$side elbow")
            }
        }
    }

    @Test
    fun handProjectionFollowsTargetAndMirrorsBySide() {
        for (side in listOf(Side.RIGHT, Side.LEFT)) {
            val sim = SimArm(side)
            val cal = calibrate(sim)
            for ((tx, up) in listOf(0.4 to -0.5, -0.3 to 0.2, 0.6 to 0.6)) {
                val x = tx * side.sign
                sim.setHandTarget(x, up)
                val (u, f) = sim.quats()
                val pose = cal.pose(u, f, side)
                assertTrue(abs(pose.hand.x - x) < 0.01, "hand x ${pose.hand.x} vs $x")
                assertTrue(abs(pose.hand.y - up) < 0.01)
            }
        }
    }

    @Test
    fun abductionWorksWithUpperSensorOnly() {
        val sim = SimArm(Side.RIGHT)
        val cal = calibrate(sim)
        sim.elevationDeg = 75.0
        sim.planeDeg = 0.0
        val (u, _) = sim.quats()
        val pose = cal.pose(u, null, Side.RIGHT)
        assertTrue(abs(pose.elevationDeg - 75.0) < 0.5)
        assertNull(pose.elbowFlexionDeg)
    }

    @Test
    fun forwardPoseRejectsLowArmAndBentElbow() {
        val sim = SimArm(Side.RIGHT)
        val acc = PoseAccumulator()
        repeat(SAMPLES_PER_POSE) {
            val (u, f) = sim.quats()
            acc.push(u, f)
        }
        val rest = assertNotNull(captureRest(acc))
        acc.clear()
        sim.elevationDeg = 10.0
        sim.planeDeg = 90.0
        repeat(SAMPLES_PER_POSE) {
            val (u, f) = sim.quats()
            acc.push(u, f)
        }
        assertIs<ForwardPoseError.NotRaisedEnough>(assertIs<ForwardCaptureResult.Err>(captureForward(rest, acc)).error)
        acc.clear()
        sim.elevationDeg = 50.0
        sim.elbowDeg = 70.0
        repeat(SAMPLES_PER_POSE) {
            val (u, f) = sim.quats()
            acc.push(u, f)
        }
        assertIs<ForwardPoseError.ElbowBent>(assertIs<ForwardCaptureResult.Err>(captureForward(rest, acc)).error)
    }

    @Test
    fun accumulatorRestartsWhenArmMoves() {
        val sim = SimArm(Side.RIGHT)
        val acc = PoseAccumulator()
        val (u0, f0) = sim.quats()
        acc.push(u0, f0)
        sim.elevationDeg = 20.0
        val (u1, f1) = sim.quats()
        assertEquals(AccumulateStatus.Moving, acc.push(u1, f1))
        assertTrue(acc.progress() < 0.1f)
    }

    @Test
    fun restOnlyCalibrationStillMeasuresElevation() {
        val sim = SimArm(Side.RIGHT)
        val acc = PoseAccumulator()
        repeat(SAMPLES_PER_POSE) {
            val (u, f) = sim.quats()
            acc.push(u, f)
        }
        val cal = calibrationWithoutForwardPose(assertNotNull(captureRest(acc)), Side.RIGHT)
        assertFalse(cal.headingMeasured)
        sim.elevationDeg = 80.0
        val (u, f) = sim.quats()
        assertTrue(abs(cal.pose(u, f, Side.RIGHT).elevationDeg - 80.0) < 0.5)
    }

    @Test
    fun partialSamplesAndLowElevationLeaveFieldsUndefined() {
        val sim = SimArm(Side.RIGHT)
        val acc = PoseAccumulator()
        repeat(SAMPLES_PER_POSE - 1) {
            val (u, f) = sim.quats()
            acc.push(u, f)
        }
        assertNull(captureRest(acc), "the rest pose needs a full still sample")

        for ((forearmSamples, hasAxis) in listOf(
            SAMPLES_PER_POSE / 2 - 1 to false,
            SAMPLES_PER_POSE / 2 to true,
        )) {
            acc.clear()
            for (i in 0 until SAMPLES_PER_POSE) {
                val (u, f) = sim.quats()
                acc.push(u, if (i < forearmSamples) f else null)
            }
            val rest = assertNotNull(captureRest(acc), "upper-arm samples are enough")
            assertEquals(
                hasAxis,
                rest.forearmAxis != null,
                "forearm axis needs the forearm in at least half the samples " +
                    "($forearmSamples of $SAMPLES_PER_POSE)",
            )
        }

        val cal = calibrate(sim)
        for ((elevation, defined) in listOf(10.0 to false, 20.0 to true)) {
            sim.elevationDeg = elevation
            sim.planeDeg = 0.0
            val (u, f) = sim.quats()
            val pose = cal.pose(u, f, Side.RIGHT)
            assertEquals(defined, pose.planeDeg != null, "plane of elevation at $elevation deg: ${pose.planeDeg}")
        }
    }

    // Kotlin-only: the hints must match the desktop text, including Rust's `{:.0}` rounding
    // (ties to even), which differs from Java's default formatting.
    @Test
    fun forwardPoseHintsMatchTheDesktopText() {
        assertEquals(
            "Raise the arm further forward (now 24 deg, need at least 25 deg).",
            ForwardPoseError.NotRaisedEnough(24.5).message,
        )
        assertEquals(
            "Raise the arm further forward (now 10 deg, need at least 25 deg).",
            ForwardPoseError.NotRaisedEnough(9.5).toString(),
        )
        assertEquals(
            "Keep the elbow straight: the two sensors differ by 22 deg in tilt.",
            ForwardPoseError.ElbowBent(21.5).message,
        )
        assertEquals(
            "Keep the elbow straight: the two sensors differ by 20 deg in tilt.",
            ForwardPoseError.ElbowBent(20.4999).message,
        )
    }
}
