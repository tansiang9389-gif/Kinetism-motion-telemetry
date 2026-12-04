package com.kinetism.domain.math

import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Port of the `math.rs` unit tests. */
class Math3dTest {
    private val halfPi = PI / 2

    private fun close(
        a: Vec3,
        b: Vec3,
    ): Boolean = (a - b).length() < 1e-9

    @Test
    fun rotatesAboutAxis() {
        val q = Quat.fromAxisAngle(Vec3.Z, halfPi)
        assertTrue(close(q.rotate(Vec3.X), Vec3.Y))
    }

    @Test
    fun composesRotationsInOrder() {
        val a = Quat.fromAxisAngle(Vec3.Z, halfPi)
        val b = Quat.fromAxisAngle(Vec3.X, halfPi)
        val v = Vec3(0.3, -0.2, 0.9)
        assertTrue(close((a * b).rotate(v), a.rotate(b.rotate(v))))
    }

    @Test
    fun twoVectorRotationMapsExactly() {
        val from = Vec3(1.0, 2.0, -0.5).normalized()!!
        val to = Vec3(-0.3, 0.1, 0.8).normalized()!!
        assertTrue(close(Quat.fromTwoVectors(from, to).rotate(from), to))
        assertTrue(close(Quat.fromTwoVectors(from, -from).rotate(from), -from))
    }

    @Test
    fun slerpFollowsTheShortestArcAtConstantSpeed() {
        val a = Quat.fromAxisAngle(Vec3.Z, 0.2)
        val b = Quat.fromAxisAngle(Vec3.Z, 1.4)
        assertTrue(close(a.slerp(b, 0.0).rotate(Vec3.X), a.rotate(Vec3.X)))
        assertTrue(close(a.slerp(b, 1.0).rotate(Vec3.X), b.rotate(Vec3.X)))
        val mid = a.slerp(b, 0.5)
        assertTrue(close(mid.rotate(Vec3.X), Quat.fromAxisAngle(Vec3.Z, 0.8).rotate(Vec3.X)))
        val neg = Quat(-b.w, -b.x, -b.y, -b.z)
        assertTrue(close(a.slerp(neg, 0.5).rotate(Vec3.X), mid.rotate(Vec3.X)))
        assertTrue(abs(a.slerp(a, 0.3).norm() - 1.0) < 1e-12)
        assertTrue(close(a.slerp(b, 7.0).rotate(Vec3.X), b.rotate(Vec3.X)))
    }

    @Test
    fun wrapsAngles() {
        assertTrue(abs(wrapAngle(3.0 * PI) - PI) < 1e-9)
        assertTrue(abs(wrapAngle(-halfPi - 2 * PI) + halfPi) < 1e-9)
    }

    @Test
    fun zeroLengthInputsFallBackInsteadOfProducingNaN() {
        for (v in listOf(Vec3.ZERO, Vec3(1e-12, 0.0, -1e-12))) {
            assertNull(v.normalized(), "$v has no direction")
        }
        assertNull(Vec3(Double.POSITIVE_INFINITY, 0.0, 0.0).normalized())
        assertEquals(0.0, Vec3.ZERO.angleTo(Vec3.X))
        assertEquals(0.0, Vec3.Y.angleTo(Vec3.ZERO))
        assertNull(Quat(0.0, 0.0, 0.0, 0.0).normalized())

        val q = Quat.fromAxisAngle(Vec3.ZERO, halfPi)
        assertEquals(Quat.fromAxisAngle(Vec3.Z, halfPi), q, "a zero axis falls back to world up")
        assertTrue(abs(q.norm() - 1.0) < 1e-12)
        assertTrue(close(q.rotate(Vec3.X), Vec3.Y))
    }

    @Test
    fun oppositeOrZeroVectorsStillGiveAUnitRotation() {
        for ((from, to) in listOf(
            Vec3.X to -Vec3.X,
            -Vec3.X to Vec3.X,
            Vec3.X.scale(2.5) to Vec3.X.scale(-0.4),
        )) {
            val q = Quat.fromTwoVectors(from, to)
            assertTrue(abs(q.norm() - 1.0) < 1e-12, "$from -> $to: $q")
            assertTrue(close(q.rotate(from.normalized()!!), to.normalized()!!), "$from -> $to: $q")
        }
        assertEquals(Quat.IDENTITY, Quat.fromTwoVectors(Vec3.ZERO, Vec3.X))
        assertEquals(Quat.fromTwoVectors(Vec3.Y, Vec3.X), Quat.fromTwoVectors(Vec3.Y, Vec3.ZERO))
        val q = Quat.fromTwoVectors(Vec3.ZERO, -Vec3.X)
        assertTrue(abs(q.norm() - 1.0) < 1e-12)
        assertTrue(close(q.rotate(Vec3.X), -Vec3.X))
    }

    @Test
    fun verticalVectorsHaveNoHeading() {
        assertNull(horizontalHeading(Vec3.Z, 0.2), "arm straight up")
        assertNull(horizontalHeading(Vec3.DOWN, 0.2), "arm hanging down")
        assertNull(horizontalHeading(Vec3(0.1, -0.1, -0.98), 0.2))
        assertNull(horizontalHeading(Vec3.ZERO, 0.2))
        val atThreshold = horizontalHeading(Vec3(0.0, 0.5, -0.8), 0.5)
        assertNotNull(atThreshold)
        assertTrue(abs(atThreshold - halfPi) < 1e-12)
        val towardMinusX = horizontalHeading(Vec3(-1.0, 0.0, 0.3), 0.2)!!
        assertTrue(abs(towardMinusX - PI) < 1e-12)
    }

    @Test
    fun segmentDistanceClampsToTheEnds() {
        assertEquals(1.0, segPointDistance(Pt(0.0, 0.0), Pt(2.0, 0.0), Pt(1.0, 1.0)), 1e-12)
        assertEquals(1.0, segPointDistance(Pt(0.0, 0.0), Pt(2.0, 0.0), Pt(3.0, 0.0)), 1e-12)
        assertEquals(5.0, segPointDistance(Pt(1.0, 1.0), Pt(1.0, 1.0), Pt(4.0, 5.0)), 1e-12)
    }
}
