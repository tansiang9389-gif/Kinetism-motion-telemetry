package com.kinetism.domain.kinematics

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.math.Vec3
import com.kinetism.domain.math.fmax
import com.kinetism.domain.math.toDegrees
import com.kinetism.domain.math.toRadians
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Port of the `armpose.rs` unit tests. */
class ArmPose3dTest {
    private val sides = listOf(Side.RIGHT, Side.LEFT)

    private fun close(
        a: Vec3,
        b: Vec3,
    ): Boolean = (a - b).length() < 1e-9

    private fun pose(
        plane: Double,
        elevation: Double,
        axial: Double,
        elbow: Double,
        pronation: Double,
    ): JointPose = JointPose(
        planeDeg = plane,
        elevationDeg = elevation,
        axialDeg = axial,
        elbowDeg = elbow,
        pronationDeg = pronation,
    )

    /** Elbow flexion axis in the body frame (test-only in the desktop app). */
    private fun ArmState.hingeAxis(): Vec3 = humerus.rotate(Vec3.X)

    /** Joint-space interpolation: slerp for the shoulder, linear for the rest (test-only in the desktop app). */
    private fun lerp(
        a: ArmState,
        b: ArmState,
        t: Double,
    ): ArmState {
        val tc = t.coerceIn(0.0, 1.0)
        return ArmState(
            humerus = a.humerus.slerp(b.humerus, tc),
            elbowDeg = a.elbowDeg + (b.elbowDeg - a.elbowDeg) * tc,
            pronationDeg = a.pronationDeg + (b.pronationDeg - a.pronationDeg) * tc,
        )
    }

    @Test
    fun tracksHitTheirKeysStayContinuousAndNeverOvershoot() {
        val keys = listOf(0.0 to 60.0, 0.5 to 85.0, 1.0 to 5.0)
        for ((t, v) in keys) {
            assertTrue(abs(track(keys, t) - v) < 1e-9, "$t")
        }
        var prev = track(keys, 0.0)
        var peak = prev
        for (i in 1..1000) {
            val v = track(keys, i.toDouble() / 1000.0)
            assertTrue(abs(v - prev) < 0.6, "continuous at $i: $prev -> $v")
            assertTrue(v in (5.0 - 1e-9)..(85.0 + 1e-9), "no overshoot: $v")
            peak = fmax(peak, v)
            prev = v
        }
        assertTrue(abs(peak - 85.0) < 1e-6, "turns at the middle key, not elsewhere")
    }

    @Test
    fun aRisingTrackNeverDipsAndFlatEndsStayFlat() {
        val keys = listOf(0.0 to 15.0, 0.5 to 70.0, 1.0 to 115.0)
        var prev = track(keys, 0.0)
        for (i in 1..500) {
            val v = track(keys, i.toDouble() / 500.0)
            assertTrue(v >= prev - 1e-9, "monotone rise at $i")
            prev = v
        }
        assertEquals(7.0, track(listOf(0.0 to 7.0), 0.4))
        assertEquals(0.0, track(emptyList(), 0.4))
        assertEquals(2.0, track(listOf(0.0 to 1.0, 1.0 to 3.0), 0.5), "two keys are linear")
        assertEquals(15.0, track(keys, -3.0))
        assertEquals(115.0, track(keys, 9.0))
        assertEquals(15.0, track(keys, Double.NaN))
    }

    @Test
    fun reversedKeysPlayTheTrajectoryBackwards() {
        val keys = listOf(0.0 to 15.0, 0.3 to 50.0, 1.0 to 115.0)
        val back = reversedKeys(keys)
        for (i in 0..20) {
            val t = i.toDouble() / 20.0
            assertTrue(abs(track(back, t) - track(keys, 1.0 - t)) < 1e-9)
        }
        assertTrue(back.zipWithNext().all { (a, b) -> a.first < b.first }, "times stay increasing")
    }

    @Test
    fun restPoseHangsStraightDownAtFullLength() {
        for (side in sides) {
            val sk = JointPose.REST.state(side).skeleton(side)
            assertTrue(close(sk.elbow, Vec3(0.0, 0.0, -UPPER_SHARE)))
            assertTrue(close(sk.wrist, Vec3(0.0, 0.0, -1.0)))
        }
    }

    @Test
    fun segmentLengthsAreConstantForEveryPose() {
        for (side in sides) {
            for (plane in listOf(-60.0, 0.0, 45.0, 90.0, 150.0, 180.0)) {
                for (elevation in listOf(0.0, 30.0, 90.0, 135.0, 180.0)) {
                    for ((axial, elbow, pron) in listOf(
                        Triple(0.0, 0.0, 0.0),
                        Triple(-40.0, 60.0, 30.0),
                        Triple(40.0, 145.0, -60.0),
                    )) {
                        val sk = pose(plane, elevation, axial, elbow, pron).state(side).skeleton(side)
                        assertTrue(abs((sk.elbow - sk.shoulder).length() - UPPER_SHARE) < 1e-9)
                        assertTrue(abs((sk.wrist - sk.elbow).length() - (1.0 - UPPER_SHARE)) < 1e-9)
                        assertTrue(sk.wrist.length() <= 1.0 + 1e-9, "reach never exceeds the arm")
                    }
                }
            }
        }
    }

    @Test
    fun planeAndElevationPlaceTheUpperArmWhereTheySay() {
        for (side in sides) {
            val s = side.sign
            val up = { plane: Double, elevation: Double ->
                pose(plane, elevation, 0.0, 0.0, 0.0).state(side).directions().first
            }
            assertTrue(close(up(0.0, 90.0), Vec3(s, 0.0, 0.0)), "abduction goes out to the side")
            assertTrue(close(up(90.0, 90.0), Vec3.Y), "flexion goes forward")
            assertTrue(close(up(180.0, 90.0), Vec3(-s, 0.0, 0.0)), "adduction crosses the body")
            assertTrue(close(up(-90.0, 90.0), -Vec3.Y), "extension goes backward")
            assertTrue(close(up(33.0, 180.0), Vec3.Z), "overhead is overhead for any plane")
            val (e, p) = elevationAndPlane(up(70.0, 50.0), side)
            assertTrue(abs(e - 50.0) < 1e-9 && abs(p - 70.0) < 1e-9)
        }
    }

    @Test
    fun isolatedElbowFlexionIsAHingeAboutTheLateralAxis() {
        for (side in sides) {
            for (elbow in listOf(0.0, 30.0, 90.0, 145.0)) {
                val st = pose(0.0, 0.0, 0.0, elbow, 0.0).state(side)
                val (upper, forearm) = st.directions()
                assertTrue(close(upper, Vec3.DOWN), "the upper arm does not move")
                // Anatomical position: the forearm swings forward in the sagittal plane.
                val e = elbow.toRadians()
                assertTrue(close(forearm, Vec3(0.0, sin(e), -cos(e))), "$side $elbow")
                assertTrue(close(st.hingeAxis(), Vec3.X), "hinge axis is lateral")
                // Flexion angle between the segments equals the elbow angle.
                assertTrue(abs(upper.angleTo(forearm).toDegrees() - elbow) < 1e-9)
                // The forearm never leaves the plane perpendicular to the hinge axis.
                assertTrue(abs(forearm.dot(st.hingeAxis())) < 1e-9)
            }
        }
    }

    @Test
    fun theElbowNeverBendsSidewaysInAnyShoulderPose() {
        // Hinge: the forearm always stays in the plane perpendicular to the hinge axis.
        for (side in sides) {
            for (plane in listOf(-45.0, 0.0, 60.0, 120.0, 180.0)) {
                for (elevation in listOf(20.0, 90.0, 160.0)) {
                    for (axial in listOf(-60.0, 0.0, 60.0)) {
                        val st = pose(plane, elevation, axial, 80.0, 25.0).state(side)
                        val (upper, forearm) = st.directions()
                        assertTrue(abs(forearm.dot(st.hingeAxis())) < 1e-9)
                        assertTrue(abs(upper.dot(st.hingeAxis())) < 1e-9)
                        assertTrue(abs(upper.angleTo(forearm).toDegrees() - 80.0) < 1e-6)
                    }
                }
            }
        }
    }

    @Test
    fun axialRotationTurnsTheBendingPlaneButNotAStraightArm() {
        for (side in sides) {
            val straight = { axial: Double -> pose(40.0, 100.0, axial, 0.0, 0.0).state(side).skeleton(side).wrist }
            assertTrue(close(straight(-50.0), straight(50.0)), "a straight arm's wrist does not move")
            // With the elbow bent, external rotation moves the hand around the upper-arm axis.
            val bent = { axial: Double -> pose(0.0, 90.0, axial, 90.0, 0.0).state(side).skeleton(side).wrist }
            assertTrue((bent(0.0) - bent(60.0)).length() > 0.3)
            // 90 deg abduction, elbow at 90: neutral rotation points the hand forward,
            // external rotation points it up ("cactus").
            val handDir = { axial: Double -> pose(0.0, 90.0, axial, 90.0, 0.0).state(side).directions().second }
            assertTrue(close(handDir(0.0), Vec3.Y), "$side: ${handDir(0.0)}")
            assertTrue(close(handDir(90.0), Vec3.Z), "$side: external rotation lifts the hand: ${handDir(90.0)}")
            assertTrue(close(handDir(-90.0), -Vec3.Z), "$side: internal rotation lowers it")
        }
    }

    @Test
    fun forearmRotationTurnsThePalmAndLeavesTheWristAlone() {
        for (side in sides) {
            for ((plane, elevation, elbow) in listOf(
                Triple(90.0, 60.0, 0.0),
                Triple(30.0, 100.0, 70.0),
                Triple(150.0, 40.0, 110.0),
            )) {
                val at = { pron: Double -> pose(plane, elevation, 20.0, elbow, pron).state(side).skeleton(side) }
                val neutral = at(0.0)
                for (pron in listOf(-80.0, -30.0, 45.0, 90.0)) {
                    val turned = at(pron)
                    assertTrue(close(turned.elbow, neutral.elbow))
                    assertTrue(close(turned.wrist, neutral.wrist), "the wrist does not orbit")
                    assertTrue(close(turned.forearmDir, neutral.forearmDir))
                    assertTrue(turned.palmNormal.dot(neutral.palmNormal) < 0.999 || pron == 0.0)
                    val angle = turned.palmNormal.angleTo(neutral.palmNormal).toDegrees()
                    assertTrue(abs(angle - abs(pron)) < 1e-6, "$side $pron: palm turned $angle")
                }
            }
        }
    }

    @Test
    fun humeralRotationTurnsThePalmWithTheForearmAndLeavesTheWristAlone() {
        for (side in sides) {
            val at = { axial: Double -> pose(40.0, 100.0, axial, 0.0, 0.0).state(side).skeleton(side) }
            val a = at(0.0)
            val b = at(50.0)
            assertTrue(close(a.wrist, b.wrist), "a straight arm's wrist does not move")
            val turned = a.palmNormal.angleTo(b.palmNormal).toDegrees()
            assertTrue(abs(turned - 50.0) < 1e-6, "$side: the palm turned $turned")
            // With the elbow bent the same rotation also swings the hand around the upper arm.
            val bent = { axial: Double -> pose(40.0, 100.0, axial, 80.0, 0.0).state(side).skeleton(side) }
            assertTrue((bent(0.0).wrist - bent(50.0).wrist).length() > 0.2)
            // Forearm roll and humeral rotation are different joints: the same palm turn,
            // but only the roll changes the forearm angle itself.
            val roll = pose(40.0, 100.0, 0.0, 0.0, 50.0).state(side)
            assertTrue(abs(roll.pronationDeg - 50.0) < 1e-12)
        }
    }

    @Test
    fun thePalmFollowsTheFullForearmOrientation() {
        for (side in sides) {
            for (p in listOf(
                pose(150.0, 35.0, -40.0, 45.0, 20.0),
                pose(30.0, 135.0, 40.0, 5.0, -50.0),
                pose(125.0, 120.0, 40.0, 40.0, -45.0),
            )) {
                val st = p.state(side)
                val sk = st.skeleton(side)
                val q = st.forearmOrientation(side)
                assertTrue(close(sk.palmNormal, q.rotate(Vec3.X.scale(-side.sign))))
                assertTrue(close(sk.thumbDir, q.rotate(Vec3.Y)), "$side: thumb ${sk.thumbDir}")
                assertTrue(close(sk.forearmDir, q.rotate(Vec3.DOWN)))
            }
        }
    }

    @Test
    fun pronationTurnsThePalmDownWithTheForearmForward() {
        for (side in sides) {
            val palm = { pron: Double -> pose(90.0, 90.0, 0.0, 0.0, pron).state(side).skeleton(side).palmNormal }
            assertTrue(palm(90.0).z < -0.99, "pronated: palm down")
            assertTrue(palm(-90.0).z > 0.99, "supinated: palm up")
        }
    }

    @Test
    fun leftArmPosesAreMirrorImagesOfTheRight() {
        val mirror = { v: Vec3 -> Vec3(-v.x, v.y, v.z) }
        for (p in listOf(
            pose(150.0, 35.0, -40.0, 0.0, 20.0),
            pose(30.0, 135.0, 40.0, 25.0, -45.0),
            pose(90.0, 70.0, 10.0, 100.0, 60.0),
        )) {
            val right = p.state(Side.RIGHT).skeleton(Side.RIGHT)
            val left = p.state(Side.LEFT).skeleton(Side.LEFT)
            assertTrue(close(mirror(right.elbow), left.elbow))
            assertTrue(close(mirror(right.wrist), left.wrist))
            assertTrue(close(mirror(right.forearmDir), left.forearmDir))
            assertTrue(close(mirror(right.palmNormal), left.palmNormal))
            assertTrue(close(mirror(right.thumbDir), left.thumbDir), "thumb side mirrors too")
        }
    }

    @Test
    fun interpolationIsSmoothAndStaysOnTheArm() {
        for (side in sides) {
            val a = pose(150.0, 35.0, -40.0, 0.0, 20.0).state(side)
            val b = pose(30.0, 135.0, 40.0, 0.0, -45.0).state(side)
            var prev: ArmSkeleton? = null
            for (i in 0..60) {
                val t = i.toDouble() / 60.0
                val sk = lerp(a, b, t).skeleton(side)
                assertTrue(abs((sk.wrist - sk.elbow).length() - (1.0 - UPPER_SHARE)) < 1e-9)
                assertTrue(sk.wrist.length() <= 1.0 + 1e-9)
                val p = prev
                if (p != null) {
                    assertTrue((sk.wrist - p.wrist).length() < 0.07, "no jumps: step $i")
                    assertTrue(sk.palmNormal.angleTo(p.palmNormal).toDegrees() < 4.0, "no sudden palm flips")
                    assertTrue(sk.upperDir.angleTo(p.upperDir).toDegrees() < 4.0)
                }
                prev = sk
            }
            assertTrue(close(lerp(a, b, 0.0).skeleton(side).wrist, a.skeleton(side).wrist))
            assertTrue(close(lerp(a, b, 1.0).skeleton(side).wrist, b.skeleton(side).wrist))
        }
    }

    @Test
    fun limitsClampSimulatedPosesAndRepairNonFiniteValues() {
        val limits = JointLimits.DEFAULT
        val wild = pose(Double.NaN, 400.0, -200.0, -30.0, Double.POSITIVE_INFINITY)
        val fixed = limits.clamp(wild)
        assertEquals(
            JointPose(
                planeDeg = 0.0,
                elevationDeg = 180.0,
                axialDeg = -90.0,
                elbowDeg = 0.0,
                pronationDeg = 0.0,
            ),
            fixed,
        )
        assertEquals(pose(10.0, 20.0, 30.0, 40.0, 50.0), limits.clamp(pose(10.0, 20.0, 30.0, 40.0, 50.0)))
        val tight = limits.copy(elbow = 0.0 to 60.0)
        assertEquals(60.0, tight.clamp(pose(0.0, 0.0, 0.0, 120.0, 0.0)).elbowDeg)
    }

    @Test
    fun theHandExtendsTheForearmFromTheWrist() {
        for (side in sides) {
            val sk = pose(60.0, 80.0, 10.0, 40.0, 30.0).state(side).skeleton(side)
            assertTrue(close(sk.handTip, sk.wrist + sk.forearmDir.scale(HAND_LENGTH)))
            assertTrue(sk.forearmMeasured)
        }
    }
}
