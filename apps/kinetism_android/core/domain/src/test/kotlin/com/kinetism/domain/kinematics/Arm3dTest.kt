package com.kinetism.domain.kinematics

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Port of the `arm3d.rs` unit tests. */
class Arm3dTest {
    private fun close(
        a: Vec3,
        b: Vec3,
    ): Boolean = (a - b).length() < 1e-9

    @Test
    fun hangingArmPointsStraightDownAtFullLength() {
        val s = neutralSkeleton(Side.RIGHT)
        assertTrue(close(s.elbow, Vec3(0.0, 0.0, -UPPER_SHARE)))
        assertTrue(close(s.wrist, Vec3(0.0, 0.0, -1.0)))
        assertTrue(close(s.handTip, Vec3(0.0, 0.0, -1.0 - HAND_LENGTH)))
        assertTrue(
            close(s.bladeTip, Vec3(0.0, 0.0, -1.0 - HAND_LENGTH - BLADE_LENGTH)),
            "the blade continues the forearm",
        )
        assertTrue(s.forearmMeasured)
    }

    @Test
    fun wristFollowsTheChainedSegmentDirections() {
        val upper = Vec3(1.0, 0.0, 0.0)
        val forearm = Vec3(0.0, 1.0, 0.0)
        val s = skeleton(upper, forearm, null, Side.RIGHT)
        assertTrue(close(s.elbow, Vec3(UPPER_SHARE, 0.0, 0.0)))
        assertTrue(close(s.wrist, Vec3(UPPER_SHARE, 1.0 - UPPER_SHARE, 0.0)))
        val reach = s.wrist.length()
        assertTrue(reach < 1.0, "a bent elbow shortens the reach: $reach")
        val straight = skeleton(upper, upper, null, Side.RIGHT)
        assertTrue(abs(straight.wrist.length() - 1.0) < 1e-9)
    }

    @Test
    fun segmentLengthsStayFixedForAnyDirection() {
        for ((u, f) in listOf(
            Vec3(0.3, 0.8, -0.2) to Vec3(-0.6, 0.1, 0.9),
            Vec3(5.0, 0.0, 0.0) to Vec3(0.0, 0.0, -7.0),
        )) {
            val s = skeleton(u, f, 20.0, Side.LEFT)
            assertTrue(abs((s.elbow - s.shoulder).length() - UPPER_SHARE) < 1e-9)
            assertTrue(abs((s.wrist - s.elbow).length() - (1.0 - UPPER_SHARE)) < 1e-9)
            assertTrue(abs((s.handTip - s.wrist).length() - HAND_LENGTH) < 1e-9)
            assertTrue(abs((s.bladeTip - s.handTip).length() - BLADE_LENGTH) < 1e-9)
        }
    }

    @Test
    fun missingForearmSensorContinuesTheUpperArmAndSaysSo() {
        val s = skeleton(Vec3.X, null, null, Side.RIGHT)
        assertFalse(s.forearmMeasured)
        assertTrue(close(s.wrist, Vec3.X), "arm drawn straight")
    }

    @Test
    fun degenerateDirectionsNeverProduceNaN() {
        val s = skeleton(Vec3.ZERO, Vec3.ZERO, Double.NaN, Side.RIGHT)
        for (p in listOf(s.elbow, s.wrist, s.handTip, s.bladeTip, s.palmNormal)) {
            assertTrue(p.x.isFinite() && p.y.isFinite() && p.z.isFinite(), "$p")
        }
    }

    @Test
    fun pronationTurnsThePalmInMirroredDirectionsForEachArm() {
        // Hanging arm: neutral palm faces the body, pronation turns it backward (thumb moves
        // medially), supination turns it forward (palm "up" / anatomical).
        for (side in listOf(Side.RIGHT, Side.LEFT)) {
            val neutral = skeleton(Vec3.DOWN, Vec3.DOWN, 0.0, side).palmNormal
            assertTrue(close(neutral, Vec3.X.scale(-side.sign)), "$side")
            val pronated = skeleton(Vec3.DOWN, Vec3.DOWN, 90.0, side).palmNormal
            val supinated = skeleton(Vec3.DOWN, Vec3.DOWN, -90.0, side).palmNormal
            assertTrue(close(pronated, -supinated), "$side: opposite turns")
            assertTrue(abs(pronated.y) > 0.99, "$side: palm turns fore/aft: $pronated")
            assertTrue(pronated.y < 0.0, "$side: pronation turns the palm backward on a hanging arm: $pronated")
        }
    }

    @Test
    fun thumbPointsForwardAtNeutralAndTurnsMediallyWithPronation() {
        for (side in listOf(Side.RIGHT, Side.LEFT)) {
            val hang = { p: Double -> skeleton(Vec3.DOWN, Vec3.DOWN, p, side) }
            val n = hang(0.0)
            assertTrue(close(n.thumbDir, Vec3.Y), "$side: ${n.thumbDir}")
            val pronated = hang(90.0)
            assertTrue(
                close(pronated.thumbDir, Vec3.X.scale(-side.sign)),
                "$side: thumb moves toward the body: ${pronated.thumbDir}",
            )
            for (p in listOf(-90.0, 0.0, 35.0, 90.0)) {
                val s = hang(p)
                assertTrue(abs(s.thumbDir.dot(s.forearmDir)) < 1e-9)
                assertTrue(abs(s.thumbDir.dot(s.palmNormal)) < 1e-9)
                assertTrue(abs(s.thumbDir.length() - 1.0) < 1e-9)
            }
        }
    }

    @Test
    fun aGivenPalmDirectionIsMadePerpendicularToTheForearmAndSetsTheThumb() {
        for (side in listOf(Side.RIGHT, Side.LEFT)) {
            val sk = skeletonWithHand(Vec3.X, Vec3.Y, Vec3(0.3, 0.9, -0.5), side)
            assertTrue(abs(sk.palmNormal.dot(sk.forearmDir)) < 1e-9)
            assertTrue(abs(sk.palmNormal.length() - 1.0) < 1e-9)
            assertTrue(abs(sk.thumbDir.dot(sk.palmNormal)) < 1e-9)
            assertTrue(abs(sk.thumbDir.dot(sk.forearmDir)) < 1e-9)
            // A useless hint (parallel to the forearm) keeps the neutral hand instead of NaN.
            val kept = skeletonWithHand(Vec3.X, Vec3.Y, Vec3.Y, side)
            assertTrue(kept.palmNormal.x.isFinite())
            assertTrue(close(kept.palmNormal, skeleton(Vec3.X, Vec3.Y, null, side).palmNormal))
        }
    }

    @Test
    fun pronationBy180FlipsThePalm() {
        val a = skeleton(Vec3.X, Vec3.X, 0.0, Side.RIGHT).palmNormal
        val b = skeleton(Vec3.X, Vec3.X, 180.0, Side.RIGHT).palmNormal
        assertTrue(close(a, -b))
    }

    @Test
    fun segmentDistanceClampsToTheEndPoints() {
        val a = Vec3.ZERO
        val b = Vec3(2.0, 0.0, 0.0)
        assertTrue(abs(segmentPointDistance(a, b, Vec3(1.0, 1.0, 0.0)) - 1.0) < 1e-12)
        assertTrue(abs(segmentPointDistance(a, b, Vec3(3.0, 0.0, 0.0)) - 1.0) < 1e-12)
        assertTrue(abs(segmentPointDistance(a, a, Vec3(0.0, 3.0, 0.0)) - 3.0) < 1e-12)
    }

    @Test
    fun defaultCameraSeesThePatientsRightOnTheScreensRight() {
        val cam = OrbitCamera.behind()
        val right = assertNotNull(cam.project(Vec3(0.5, 0.0, 0.0) + cam.target, 600.0))
        val left = assertNotNull(cam.project(Vec3(-0.5, 0.0, 0.0) + cam.target, 600.0))
        assertTrue(right.x > 0.0 && left.x < 0.0, "$right $left")
        val up = assertNotNull(cam.project(Vec3(0.0, 0.0, 0.5) + cam.target, 600.0))
        assertTrue(up.y < 0.0, "up is toward the top of the screen")
        val centre = assertNotNull(cam.project(cam.target, 600.0))
        assertTrue(abs(centre.x) < 1e-9 && abs(centre.y) < 1e-9)
    }

    @Test
    fun nearerPointsAppearLargerAndPointsBehindTheCameraAreDropped() {
        val cam = OrbitCamera.behind()
        val near = assertNotNull(cam.project(cam.target + Vec3(0.5, -1.0, 0.0), 600.0))
        val far = assertNotNull(cam.project(cam.target + Vec3(0.5, 1.0, 0.0), 600.0))
        assertTrue(near.x > far.x && near.depth < far.depth)
        assertNull(cam.project(cam.position() - Vec3(0.0, 1.0, 0.0), 600.0))
    }

    @Test
    fun orbitWrapsYawClampsPitchAndIgnoresBadInput() {
        val cam = OrbitCamera()
        cam.orbit(10.0, 10.0)
        assertTrue(abs(cam.yaw) <= PI)
        assertTrue(abs(cam.pitch - 1.45) < 1e-12)
        val before = cam.copy()
        cam.orbit(Double.NaN, Double.POSITIVE_INFINITY)
        assertEquals(before.yaw, cam.yaw)
        cam.orbit(0.0, -100.0)
        assertTrue(abs(cam.pitch + 1.45) < 1e-12)
    }

    @Test
    fun zoomIsBoundedAndTheCameraOrbitsAtAFixedDistance() {
        val cam = OrbitCamera()
        repeat(50) { cam.zoom(1.0) }
        assertTrue(abs(cam.distance - MIN_DISTANCE) < 1e-12)
        repeat(50) { cam.zoom(-1.0) }
        assertTrue(abs(cam.distance - MAX_DISTANCE) < 1e-12)
        cam.zoom(Double.NaN)
        assertTrue(abs(cam.distance - MAX_DISTANCE) < 1e-12)
        cam.orbit(1.1, 0.4)
        assertTrue(abs((cam.position() - cam.target).length() - cam.distance) < 1e-9)
    }
}
