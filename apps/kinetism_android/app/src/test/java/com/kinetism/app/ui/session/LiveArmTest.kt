package com.kinetism.app.ui.session

import com.kinetism.domain.clinical.Anthropometrics
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.kinematics.CalStep
import com.kinetism.domain.kinematics.SimArm
import com.kinetism.domain.math.Quat
import com.kinetism.domain.sensor.FrameParser
import com.kinetism.domain.sensor.LinkState
import com.kinetism.domain.sensor.LinkStats
import com.kinetism.domain.sensor.SensorFrame
import com.kinetism.domain.sensor.SensorLink
import com.kinetism.domain.sensor.Source
import com.kinetism.domain.sensor.TimedFrame
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The live arm driven through a plain [SensorLink] and a fake monotonic clock (no Android). */
class LiveArmTest {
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
            ) {
                val state =
                    when (source) {
                        Source.NONE -> LinkState.Idle
                        Source.BLUETOOTH -> LinkState.Scanning
                        Source.WIFI -> LinkState.Listening("UDP $udpPort")
                        Source.SIMULATOR -> LinkState.Simulated
                    }
                link.reset(source, state)
            }
        }

    private val arm = LiveArm(port, "p1", Side.RIGHT, clock)

    /** Ticks every 20 ms for [seconds], as a 50 Hz display would. */
    private fun run(seconds: Double) {
        repeat(Math.round(seconds / 0.02).toInt()) {
            now += 20_000_000L
            arm.tick()
        }
    }

    private fun near(
        actual: Double?,
        expected: Double,
        tolerance: Double = 1.0,
    ) = actual != null && abs(actual - expected) < tolerance

    private fun calibrateSimulator() {
        arm.connect(Source.SIMULATOR)
        arm.simRestPose()
        run(0.2)
        arm.startRestCapture()
        run(1.2)
        assertEquals(CalStep.FORWARD, arm.state.value.step, "rest pose captured")
        arm.simForwardPose()
        run(0.2)
        arm.startForwardCapture()
        run(1.2)
        assertTrue(arm.state.value.isCalibrated, "forward pose completes calibration: ${arm.state.value.message}")
    }

    /** Wi-Fi frames carry the upper-arm sensor only, from board [sender]. */
    private fun wifiFrames(
        sim: SimArm,
        sender: String,
        seconds: Double,
    ) {
        repeat(Math.round(seconds / 0.04).toInt()) {
            now += 40_000_000L
            link.followWifi(sender)
            link.push(Source.WIFI, SensorFrame(upper = sim.quats().first, forearm = null))
            arm.tick()
        }
    }

    private fun calibrateWifi(
        sim: SimArm,
        sender: String,
    ) {
        sim.elevationDeg = 0.0
        sim.planeDeg = 0.0
        arm.startRestCapture()
        wifiFrames(sim, sender, 1.0)
        sim.elevationDeg = 60.0
        sim.planeDeg = 90.0
        arm.startForwardCapture()
        wifiFrames(sim, sender, 1.0)
        assertTrue(arm.state.value.isCalibrated, "Wi-Fi calibration: ${arm.state.value.message}")
    }

    @Test
    fun theSimulatorStreamsAboutTwentyFiveFramesASecondThroughTheParser() {
        arm.connect(Source.SIMULATOR)
        run(1.0)
        val packets = link.stats().packets
        assertTrue(packets in 24..26, "about 25 frames/s, got $packets")
        assertEquals(0L, link.stats().invalidPackets)
        assertTrue(arm.state.value.simulated, "simulator data is labelled")
        assertTrue(arm.state.value.hasLiveData)
    }

    @Test
    fun noDegreesBeforeTheCalibrationIsDone() {
        fun assertNoDegrees(phase: String) {
            val state = arm.state.value
            assertFalse(state.isCalibrated, phase)
            assertNull(state.current(Movement.SHOULDER_ABDUCTION), "no shoulder angle $phase")
            assertNull(state.current(Movement.ELBOW_FLEXION), "no elbow angle $phase")
            assertEquals(0.0, state.peakElevationDeg, "no peak $phase")
            assertTrue(state.trace(Movement.SHOULDER_ABDUCTION).isEmpty(), "no angle trace $phase")
            assertNull(state.skeleton, "no 3D arm $phase")
        }
        arm.connect(Source.SIMULATOR)
        arm.simSetAngles(elevationDeg = 80.0, planeDeg = 0.0)
        run(0.5)
        assertTrue(arm.state.value.hasLiveData, "the sensor streams")
        assertNoDegrees("before calibration")

        arm.simRestPose()
        run(0.2)
        arm.startRestCapture()
        run(1.2)
        assertEquals(CalStep.FORWARD, arm.state.value.step, "rest pose captured")
        arm.simSetAngles(elevationDeg = 45.0, planeDeg = 0.0)
        run(0.5)
        assertNoDegrees("with only the rest pose")

        arm.simForwardPose()
        run(0.2)
        arm.startForwardCapture()
        run(1.2)
        assertTrue(arm.state.value.isCalibrated, "both poses captured: ${arm.state.value.message}")
        arm.simSetAngles(elevationDeg = 80.0, planeDeg = 0.0)
        run(0.5)
        val shoulder = arm.state.value.current(Movement.SHOULDER_ABDUCTION)
        assertTrue(near(shoulder, 80.0), "calibrated, the degrees work: $shoulder")
    }

    @Test
    fun aSimulatedAttemptHasItsPeakPostureRangeOfMotionAndTrace() {
        calibrateSimulator()
        arm.simSetAngles(elevationDeg = 0.0, planeDeg = 0.0)
        run(0.3)
        arm.resetPeaks()
        arm.simSetAngles(elevationDeg = 85.0, planeDeg = 30.0)
        run(0.5)
        arm.simSetAngles(elevationDeg = 30.0, planeDeg = 0.0)
        run(0.5)
        val state = arm.state.value
        assertTrue(near(state.peakElevationDeg, 85.0), "peak ${state.peakElevationDeg}")
        assertTrue(near(state.peakPose?.planeDeg, 30.0), "the peak keeps its own posture: ${state.peakPose?.planeDeg}")
        assertTrue(near(state.current(Movement.SHOULDER_ABDUCTION), 30.0))
        assertTrue(near(state.rangeOfMotion(Movement.SHOULDER_ABDUCTION), 85.0), "from rest to the peak")
        val trace = state.trace(Movement.SHOULDER_ABDUCTION)
        assertTrue(trace.isNotEmpty() && trace.all { it.first <= 0.0 && it.first >= -15.0 }, "seconds before now")
        assertTrue(near(trace.last().second, 30.0))
        assertTrue(near(arm.attemptDurationSeconds(), 1.0, 0.05), "the attempt started at the reset")
    }

    @Test
    fun theLiveMmtEstimateIsTheGradeOfTheAttemptsPeak() {
        calibrateSimulator()
        arm.simSetAngles(elevationDeg = 0.0, planeDeg = 0.0)
        run(0.3)
        arm.resetPeaks()

        fun live() = gradeAttempt(arm.state.value.attempt(Movement.SHOULDER_ABDUCTION, Anthropometrics())).grade
        assertEquals(0, live(), "nothing lifted yet")
        arm.simSetAngles(elevationDeg = 45.0, planeDeg = 0.0)
        run(0.5)
        assertEquals(2, live(), "part of the range against gravity")
        arm.simSetAngles(elevationDeg = 88.0, planeDeg = 0.0)
        run(0.5)
        assertEquals(3, live(), "the test range against gravity")
        arm.simSetAngles(elevationDeg = 20.0, planeDeg = 0.0)
        run(0.5)
        assertEquals(3, live(), "lowering the arm keeps the grade of the peak")
        arm.resetPeaks()
        run(0.1)
        assertEquals(2, live(), "Start again grades a new attempt from where the arm is")
    }

    @Test
    fun connectingAnotherSourceOrStoppingTheSimulatorDropsTheCalibration() {
        calibrateSimulator()
        arm.disconnect()
        assertFalse(arm.state.value.isCalibrated, "nothing the simulator produced outlives it")
        assertTrue(arm.state.value.notice?.contains("simulator stopped") == true, "${arm.state.value.notice}")
        assertEquals(Source.NONE, arm.state.value.source)

        arm.connect(Source.WIFI)
        val sim = SimArm(Side.RIGHT)
        calibrateWifi(sim, "10.0.0.2")
        assertTrue(arm.state.value.forearmMissing, "one IMU: no forearm")
        arm.disconnect()
        assertTrue(arm.state.value.isCalibrated, "disconnecting a real sensor keeps its calibration")
        arm.connect(Source.WIFI)
        assertFalse(arm.state.value.isCalibrated, "any new connection needs a new calibration")
        assertTrue(arm.state.value.notice?.contains("calibrate again") == true)
    }

    @Test
    fun anotherWifiBoardTakingOverForcesRecalibration() = runTest {
        val events = mutableListOf<LiveArmEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { arm.events.toList(events) }
        arm.connect(Source.WIFI)
        val sim = SimArm(Side.RIGHT)
        calibrateWifi(sim, "10.0.0.2")
        val before = arm.state.value
        wifiFrames(sim, "10.0.0.2", 0.2)
        assertTrue(arm.state.value.isCalibrated, "the same board keeps the calibration")
        now += 40_000_000L
        link.followWifi("10.0.0.3")
        link.push(Source.WIFI, SensorFrame(upper = sim.quats().first, forearm = null))
        arm.tick()
        val state = arm.state.value
        assertFalse(state.isCalibrated)
        val reason = "New Wi-Fi sensor 10.0.0.3: please recalibrate."
        assertEquals(reason, state.notice)
        assertTrue(state.history.isEmpty() && before.history.isNotEmpty(), "the old trace means nothing now")
        assertEquals(listOf(LiveArmEvent.CalibrationDiscarded(reason)), events.filterIsInstance<LiveArmEvent.CalibrationDiscarded>())
    }

    @Test
    fun anotherSideRecalibratesAndTurnsTheVirtualArm() {
        calibrateSimulator()
        arm.setSide(Side.RIGHT)
        assertTrue(arm.state.value.isCalibrated, "the same side changes nothing")
        arm.setSide(Side.LEFT)
        assertFalse(arm.state.value.isCalibrated)
        assertEquals(Side.LEFT, arm.state.value.side)
        assertEquals(Side.LEFT, arm.simArm.side)
        assertEquals(CalStep.REST, arm.state.value.step)
    }

    @Test
    fun framesResumingAfterAGapAreReportedAndALongPauseDropsTheBacklog() {
        calibrateSimulator()
        val resumed = arm.state.value.resumedCount
        now += 500_000_000L
        arm.tick()
        assertEquals(resumed + 1, arm.state.value.resumedCount, "half a second without frames is a gap")

        arm.connect(Source.WIFI)
        val sim = SimArm(Side.RIGHT)
        repeat(5) {
            now += 40_000_000L
            link.followWifi("10.0.0.2")
            link.push(Source.WIFI, SensorFrame(upper = sim.quats().first, forearm = null))
        }
        now += 3_000_000_000L
        arm.tick()
        assertFalse(arm.state.value.hasLiveData, "frames that waited while nobody tracked are dropped")
        wifiFrames(sim, "10.0.0.2", 0.2)
        assertTrue(arm.state.value.hasLiveData)
    }

    @Test
    fun simulatorControlsClampToTheVirtualArmsRange() {
        arm.simSetAngles(elevationDeg = 200.0, planeDeg = -90.0, elbowDeg = 170.0)
        val sim = arm.state.value.sim
        assertEquals(180.0, sim.elevationDeg)
        assertEquals(LiveArm.SIM_PLANE_MIN, sim.planeDeg)
        assertEquals(LiveArm.SIM_ELBOW_MAX, sim.elbowDeg)
        arm.simSetHandTarget(0.0, -1.0)
        assertTrue(near(arm.state.value.sim.elevationDeg, 0.0, 3.0), "hand straight down: arm at rest")
        arm.simForwardPose()
        assertEquals(SimSnapshot(60.0, 90.0, 0.0), arm.state.value.sim)
    }
}
