package com.kinetism.app.ui.games

import com.kinetism.app.ui.session.LiveArm
import com.kinetism.app.ui.session.SensorPort
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.kinematics.CalStep
import com.kinetism.domain.kinematics.OrbitCamera
import com.kinetism.domain.math.Quat
import com.kinetism.domain.math.Vec3
import com.kinetism.domain.sensor.FrameParser
import com.kinetism.domain.sensor.LinkState
import com.kinetism.domain.sensor.LinkStats
import com.kinetism.domain.sensor.SensorLink
import com.kinetism.domain.sensor.Source
import com.kinetism.domain.sensor.TimedFrame
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SceneMathTest {
    private val targets =
        listOf(
            Vec3(0.0, 0.9, 0.0),
            Vec3(0.3, 0.6, 0.2),
            Vec3(-0.25, 0.3, 0.3),
            Vec3(0.12, 0.62, 0.18),
            Vec3(0.6, 0.1, -0.5),
            Vec3(0.0, 0.05, -0.95),
            Vec3(0.4, 0.2, 0.8),
        )

    @Test
    fun theSimulatedWristReachesTheTargetWithTheElbowBentAsNeeded() {
        for (side in Side.entries) {
            for (raw in targets) {
                val target = Vec3(raw.x * side.sign, raw.y, raw.z)
                val state = reachState(target, side)
                val wrist = state.skeleton(side).wrist
                assertTrue((wrist - target).length() < 1e-9, "$side $target -> $wrist")
                assertTrue(state.elbowDeg in 0.0..145.0, "$side $target elbow ${state.elbowDeg}")
            }
        }
    }

    @Test
    fun targetsOutOfReachAreReachedAsFarAsTheArmGoes() {
        val far = reachState(Vec3(0.0, 3.0, 0.0), Side.RIGHT).skeleton(Side.RIGHT).wrist
        assertTrue(abs(far.length() - SIM_MAX_REACH) < 1e-9)
        assertTrue(far.y > 0.99 * SIM_MAX_REACH, "same direction: $far")
        val near = reachState(Vec3(0.0, 0.05, 0.0), Side.LEFT).skeleton(Side.LEFT).wrist
        assertTrue(abs(near.length() - SIM_MIN_REACH) < 1e-9)
        val nonsense = reachState(Vec3(Double.NaN, 0.0, 0.0), Side.RIGHT).skeleton(Side.RIGHT).wrist
        assertTrue(nonsense.x.isFinite() && nonsense.y.isFinite() && nonsense.z.isFinite())
    }

    @Test
    fun theProjectorMatchesTheDomainCamera() {
        val points = listOf(Vec3.ZERO, Vec3(0.3, 0.6, 0.2), Vec3(-1.0, 1.5, -1.25), Vec3(0.0, -5.0, 0.0), Vec3(2.0, 0.0, 0.5))
        val cameras = Side.entries.flatMap { side -> CameraView.entries.map { it.camera(side) } } + OrbitCamera(distance = 2.0)
        val projector = Projector()
        for (camera in cameras) {
            projector.setup(camera, 1600f, 720f)
            for (p in points) {
                val expected = camera.project(p, 720.0)
                val hit = projector.project(p)
                if (expected == null) {
                    assertTrue(!hit, "$camera $p is behind the camera")
                    continue
                }
                assertTrue(hit, "$camera $p")
                assertTrue(abs(projector.x - 800f - expected.x.toFloat()) < 0.05f, "x $camera $p")
                assertTrue(abs(projector.y - 360f - expected.y.toFloat()) < 0.05f, "y $camera $p")
                assertTrue(abs(projector.depth - expected.depth) < 1e-9)
            }
        }
    }

    @Test
    fun anUprightPhoneShowsTheSceneAtTheSameScaleAsASidewaysOne() {
        val camera = CameraView.STANDARD.camera(Side.RIGHT)
        val sideways = Projector().apply { setup(camera, 1600f, 720f) }
        val upright = Projector().apply { setup(camera, 720f, 1600f) }
        for (p in listOf(Vec3(0.3, 0.6, 0.2), Vec3(-0.4, 1.1, -0.3), Vec3(0.5, -0.2, 0.0))) {
            assertTrue(sideways.project(p))
            val sx = sideways.x - 800f
            val sy = sideways.y - 360f
            assertTrue(upright.project(p))
            // Turning the phone moves the centre, never the scale: the field of view spans the shorter side.
            assertTrue(abs(upright.x - 360f - sx) < 0.05f && abs(upright.y - 800f - sy) < 0.05f, "$p")
        }
    }

    @Test
    fun aFingerPicksThePointUnderItAtTheDepthOfTheGoal() {
        val projector = Projector()
        projector.setup(CameraView.STANDARD.camera(Side.RIGHT), 1600f, 720f)
        val goal = Vec3(0.2, 0.6, 0.1)
        val (gx, gy) = assertProjected(projector, goal)
        val goalDepth = projector.depth
        val back = assertNotNull(projector.pointAtDepthOf(gx, gy, goal))
        assertTrue((back - goal).length() < 1e-4, "$back")
        assertTrue(projector.distanceToRay(gx, gy, goal) < 1e-4)
        // A point beside the goal on screen stays at the goal's depth.
        val beside = assertNotNull(projector.pointAtDepthOf(gx + 100f, gy, goal))
        val (bx, by) = assertProjected(projector, beside)
        assertTrue(abs(bx - (gx + 100f)) < 0.05f && abs(by - gy) < 0.05f, "$bx $by")
        assertTrue(abs(projector.depth - goalDepth) < 1e-9)
        assertNull(projector.pointAtDepthOf(10f, 10f, Vec3(0.0, -10.0, 0.0)), "behind the camera")
    }

    private fun assertProjected(
        projector: Projector,
        p: Vec3,
    ): Pair<Float, Float> {
        assertTrue(projector.project(p))
        return projector.x to projector.y
    }

    @Test
    fun approachMovesAtMostOneStep() {
        val next = approach(Vec3.ZERO, Vec3(1.0, 0.0, 0.0), 0.25)
        assertEquals(Vec3(0.25, 0.0, 0.0), next)
        assertEquals(Vec3(1.0, 0.0, 0.0), approach(Vec3(0.9, 0.0, 0.0), Vec3(1.0, 0.0, 0.0), 0.25))
    }

    // ---- Through the simulator and the live arm, as touch control drives it

    private var now = 1_000_000_000_000L
    private val clock = { now }
    private val link = SensorLink(clock)
    private val port =
        object : SensorPort {
            override fun source(): Source = link.source()

            override fun stats(): LinkStats = link.stats()

            override fun drain(): List<TimedFrame> = link.drain()

            override fun pushSimulated(
                upper: Quat,
                forearm: Quat?,
            ) = link.pushSimulated(FrameParser.encode(upper, forearm))

            override fun connect(
                source: Source,
                udpPort: Int,
            ) = link.reset(source, if (source == Source.SIMULATOR) LinkState.Simulated else LinkState.Idle)
        }

    private fun run(
        arm: LiveArm,
        seconds: Double,
    ) {
        repeat(Math.round(seconds / 0.02).toInt()) {
            now += 20_000_000L
            arm.tick()
        }
    }

    @Test
    fun theVirtualHandLandsWhereTheGameLooksForIt() {
        for (side in Side.entries) {
            val arm = LiveArm(port, "p1", side, clock)
            arm.connect(Source.SIMULATOR)
            arm.simRestPose()
            run(arm, 0.2)
            arm.startRestCapture()
            run(arm, 1.2)
            assertEquals(CalStep.FORWARD, arm.state.value.step)
            arm.simForwardPose()
            run(arm, 0.2)
            arm.startForwardCapture()
            run(arm, 1.2)
            assertTrue(arm.state.value.isCalibrated, "simulator calibration: ${arm.state.value.message}")
            for (raw in targets) {
                val target = Vec3(raw.x * side.sign, raw.y, raw.z)
                arm.simApplyState(reachState(target, side))
                run(arm, 0.3)
                val wrist = assertNotNull(arm.state.value.skeleton).wrist
                assertTrue((wrist - target).length() < 0.03, "$side $target -> $wrist")
            }
        }
    }
}
