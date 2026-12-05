package com.kinetism.app.ui.games

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.game.pnf3d.PnfConfig
import com.kinetism.domain.game.pnf3d.PnfPattern
import com.kinetism.domain.kinematics.ArmSkeleton
import com.kinetism.domain.kinematics.BLADE_LENGTH
import com.kinetism.domain.kinematics.HAND_LENGTH
import com.kinetism.domain.kinematics.skeleton
import com.kinetism.domain.math.Vec3
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Port of the desktop `ui/limb3d.rs` tests. */
class LimbMeshTest {
    private fun arm(
        upper: Vec3,
        forearm: Vec3,
        pronation: Double,
        side: Side,
    ): ArmSkeleton = skeleton(upper, forearm, pronation, side)

    private fun Vec3.isFinite(): Boolean = x.isFinite() && y.isFinite() && z.isFinite()

    @Test
    fun theArmIsBuiltFromManyLitFacesWithUnitNormals() {
        val faces = armFaces(arm(Vec3.DOWN, Vec3.DOWN, 0.0, Side.RIGHT))
        assertTrue(faces.size > 250, "${faces.size}")
        for (f in faces) {
            assertTrue(abs(f.n.length() - 1.0) < 1e-9)
            assertTrue(f.v.all { it.isFinite() })
        }
    }

    @Test
    fun limbsHaveTheRequestedThicknessAroundTheirAxis() {
        val mesh = ArmMesh()
        mesh.addTube(Vec3.ZERO, Vec3(0.0, 0.0, -1.0), listOf(0.0 to 0.08, 1.0 to 0.04), Vec3.Y, LimbColors.SKIN)
        val faces = mesh.faces()
        assertTrue(faces.size >= MESH_SIDES * 3)
        for (f in faces) {
            for (p in f.v) {
                val radial = sqrt(p.x * p.x + p.y * p.y)
                val allowed = 0.08 + (0.04 - 0.08) * (-p.z).coerceIn(0.0, 1.0)
                assertTrue(radial <= allowed + 1e-9, "$p")
            }
        }
        // Side faces point away from the axis.
        for (f in faces.filter { abs(it.n.z) < 0.5 }) {
            val radial = Vec3(f.center().x, f.center().y, 0.0)
            assertTrue(f.n.dot(radial) > 0.0)
        }
    }

    @Test
    fun degenerateLimbsProduceNoFacesInsteadOfNan() {
        val mesh = ArmMesh()
        mesh.addTube(Vec3.ZERO, Vec3.ZERO, listOf(0.0 to 0.1, 1.0 to 0.1), Vec3.Y, LimbColors.SKIN)
        mesh.addTube(Vec3.ZERO, Vec3.X, listOf(0.0 to 0.1), Vec3.Y, LimbColors.SKIN)
        assertEquals(0, mesh.size)
    }

    /** Faces of the hand's palm and back colours seen from [eye]. */
    private fun visibleTones(
        sk: ArmSkeleton,
        eye: Vec3,
    ): Pair<Int, Int> {
        val faces = armFaces(sk)

        fun count(color: Int) = faces.count { !it.decal && it.color == color && it.frontFacing(eye) }
        return count(LimbColors.PALM) to count(LimbColors.BACK_OF_HAND)
    }

    @Test
    fun palmAndBackOfHandAreDifferentFacesVisibleFromOppositeSides() {
        for (side in listOf(Side.RIGHT, Side.LEFT)) {
            // Forearm forward, pronated: palm down.
            val sk = arm(Vec3.Y, Vec3.Y, 90.0, side)
            assertEquals("down", palmFacing(sk.palmNormal))
            val above = sk.wrist + Vec3(0.0, 0.0, 3.0)
            val below = sk.wrist - Vec3(0.0, 0.0, 3.0)
            val (palmAbove, backAbove) = visibleTones(sk, above)
            val (palmBelow, backBelow) = visibleTones(sk, below)
            assertTrue(backAbove > 0 && palmAbove == 0, "$side: from above only the back shows")
            assertTrue(palmBelow > 0 && backBelow == 0, "$side: from below only the palm shows")
        }
    }

    @Test
    fun pronationAndSupinationFlipWhichSideFacesUp() {
        for (side in listOf(Side.RIGHT, Side.LEFT)) {
            val eye = Vec3(0.0, 0.4, 3.0)
            val supinated = arm(Vec3.Y, Vec3.Y, -90.0, side)
            val pronated = arm(Vec3.Y, Vec3.Y, 90.0, side)
            assertEquals("up", palmFacing(supinated.palmNormal))
            assertEquals("down", palmFacing(pronated.palmNormal))
            val (palmUp, backUp) = visibleTones(supinated, eye)
            assertTrue(palmUp > 0 && backUp == 0, "$side")
            val (palmDown, backDown) = visibleTones(pronated, eye)
            assertTrue(backDown > 0 && palmDown == 0, "$side")
        }
    }

    @Test
    fun palmFaceNormalMatchesTheEstimatedPalmDirection() {
        for (side in listOf(Side.RIGHT, Side.LEFT)) {
            for (p in listOf(-60.0, 0.0, 45.0)) {
                val sk = arm(Vec3.DOWN, Vec3.DOWN, p, side)
                val faces = armFaces(sk)
                val palm = faces.filter { !it.decal && it.color == LimbColors.PALM }
                assertTrue(palm.isNotEmpty())
                assertTrue(palm.all { it.n.dot(sk.palmNormal) > 0.9 }, "$side $p")
                val back = faces.filter { !it.decal && it.color == LimbColors.BACK_OF_HAND }
                assertTrue(back.all { it.n.dot(sk.palmNormal) < -0.9 }, "$side $p")
            }
        }
    }

    @Test
    fun theThumbSitsOnTheThumbSideOnly() {
        for (side in listOf(Side.RIGHT, Side.LEFT)) {
            val sk = arm(Vec3.DOWN, Vec3.DOWN, 0.0, side)
            val faces = armFaces(sk)

            fun reach(dir: Vec3): Double = faces
                .filter { it.color == LimbColors.HAND_SIDE }
                .flatMap { it.v }
                .maxOf { (it - sk.wrist).dot(dir) }
            assertTrue(reach(sk.thumbDir) > PALM_WIDTH * 0.5 + 0.05)
            assertTrue(reach(-sk.thumbDir) < PALM_WIDTH * 0.5 + 0.01, "$side: nothing on the other side")
        }
    }

    @Test
    fun theHandFollowsTheForearmAxisAndEndsAtTheVisualLength() {
        val sk = arm(Vec3.X, Vec3.Y, 20.0, Side.RIGHT)
        val far =
            armFaces(sk)
                .filter { it.color == LimbColors.PALM || it.color == LimbColors.BACK_OF_HAND }
                .flatMap { it.v }
                .maxOf { (it - sk.wrist).dot(sk.forearmDir) }
        assertTrue(abs(far - HAND_VISUAL_LENGTH) < 1e-9, "$far")
        assertTrue(HAND_VISUAL_LENGTH < HAND_LENGTH + BLADE_LENGTH)
    }

    @Test
    fun noFaceHasAnEdgeLongerThanThePartItBelongsTo() {
        // A stray long edge would show up as a spike across the 3D view.
        for (pattern in PnfPattern.ALL) {
            for (side in listOf(Side.RIGHT, Side.LEFT)) {
                val cfg = PnfConfig(pattern, side, reach = 1.0)
                for (i in 0..20) {
                    val sk = cfg.referenceState(i / 20.0, true).skeleton(side)
                    for (f in armFaces(sk)) {
                        for (k in 0..3) {
                            val edge = (f.v[k] - f.v[(k + 1) % 4]).length()
                            // The longest legitimate edge runs along the upper arm or forearm.
                            assertTrue(edge < 0.45, "$pattern $side step $i: edge $edge color ${f.color}")
                        }
                    }
                }
            }
        }
    }

    @Test
    fun palmFacingLabels() {
        assertEquals("up", palmFacing(Vec3.Z))
        assertEquals("down", palmFacing(-Vec3.Z))
        assertEquals("sideways", palmFacing(Vec3.X))
        assertEquals("sideways", palmFacing(Vec3(0.0, 0.0, 0.6)))
    }

    @Test
    fun nonsenseSkeletonsNeverProduceNanFaces() {
        val sk = skeleton(Vec3.ZERO, Vec3.ZERO, Double.NaN, Side.LEFT)
        for (f in armFaces(sk)) {
            assertTrue(f.v.all { it.isFinite() })
            assertTrue(f.n.x.isFinite())
        }
    }
}
