package com.kinetism.domain.sim

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.game.pnf3d.PnfConfig
import com.kinetism.domain.game.pnf3d.PnfPattern
import com.kinetism.domain.math.Pt
import com.kinetism.domain.sensor.FrameParser
import com.kinetism.domain.sensor.LinkState
import com.kinetism.domain.sensor.SensorLink
import com.kinetism.domain.sensor.Source
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/*
 * The desktop tests drive a real SensorHub; here the simulator's callbacks feed the domain port
 * of the hub's shared state (SensorLink) through the same text parser, as the app does.
 * `start_simulation` / `disconnect` are SensorLink.reset with the same source and state.
 */
class SimDriverTest {
    private fun SimDriver.tickInto(
        link: SensorLink,
        dt: Double,
    ) = tick(dt, onCorrupt = { link.pushSimulated(it) }) { upper, forearm -> link.pushSimulated(FrameParser.encode(upper, forearm)) }

    private fun startSimulation(link: SensorLink) = link.reset(Source.SIMULATOR, LinkState.Simulated)

    @Test
    fun simulatorStreamsThroughTheHubUntilTheSourceChanges() {
        val link = SensorLink { 0L }
        val sim = SimDriver(Side.RIGHT, seed = 1L)
        sim.tickInto(link, 0.2)
        assertTrue(link.drain().isEmpty(), "packets are dropped until the simulator is the source")

        startSimulation(link)
        assertEquals(Pair(Source.SIMULATOR, LinkState.Simulated), Pair(link.source(), link.state()))
        sim.tickInto(link, 0.12)
        val frames = link.drain()
        assertEquals(2, frames.size, "20 Hz: two packets in 120 ms")
        assertTrue(frames.all { it.frame.upper != null && it.frame.forearm != null }, "both segments are simulated")
        sim.tickInto(link, 0.01)
        assertTrue(link.drain().isEmpty(), "partial intervals carry over")
        sim.tickInto(link, 0.04)
        assertEquals(1, link.drain().size)
        assertEquals(3L, link.stats().packets)

        sim.input = SimInput.HandTarget(Pt(3.0, 4.0))
        sim.tickInto(link, 0.01)
        // The desktop copies the arm (`let far = sim.arm`); here only its elevation is needed.
        val farElevation = sim.arm.elevationDeg
        sim.arm.setHandTarget(0.6, 0.8)
        assertTrue(abs(farElevation - sim.arm.elevationDeg) < 1e-9, "targets out of reach clamp to the arm's length")
        assertTrue(farElevation in 140.0..145.0, "hand up and out: $farElevation")

        sim.forwardPose()
        assertEquals(SimInput.Sliders, sim.input, "presets take over from the mouse")
        sim.arm.elbowDeg = 35.0
        sim.setSide(Side.LEFT)
        assertEquals(Side.LEFT, sim.arm.side)
        assertEquals(
            Triple(60.0, 90.0, 35.0),
            Triple(sim.arm.elevationDeg, sim.arm.planeDeg, sim.arm.elbowDeg),
            "switching arms keeps the slider pose",
        )
        sim.restPose()
        assertEquals(Triple(0.0, 0.0, 0.0), Triple(sim.arm.elevationDeg, sim.arm.planeDeg, sim.arm.elbowDeg))

        link.pushSimulated(CORRUPT_PACKET)
        val stats = link.stats()
        assertEquals(1L, stats.invalidPackets)
        assertEquals("expected 8 values, got 3", stats.lastInvalid)

        link.reset(Source.NONE, LinkState.Idle)
        assertEquals(Pair(Source.NONE, LinkState.Idle), Pair(link.source(), link.state()))
        assertEquals(0L, link.stats().packets, "stats restart when the source changes")
        sim.tickInto(link, 0.2)
        assertTrue(link.drain().isEmpty(), "late simulator packets are ignored after disconnecting")
        startSimulation(link)
        sim.tickInto(link, 0.06)
        assertEquals(1, link.drain().size, "simulation resumes cleanly")
    }

    @Test
    fun scenariosDriveBothSegmentsAndDegradeTheLinkOnPurpose() {
        val link = SensorLink { 0L }
        startSimulation(link)
        val config = PnfConfig(PnfPattern.D2_FLEXION, Side.RIGHT)
        val sim = SimDriver(Side.RIGHT, seed = 7L)

        sim.startScenario(Scenario.D2_FLEXION, config)
        assertEquals(SimInput.Scenario, sim.input)
        // Hold at the start for a second, then move: the arm follows the script.
        repeat(30) { sim.tickInto(link, 0.1) }
        val frames = link.drain()
        assertTrue(frames.all { it.frame.forearm != null })
        assertNotNull(sim.arm.humerus, "the scripted shoulder is driven")
        assertTrue(sim.arm.pronationDeg != 0.0, "forearm rotation is simulated")

        // The sensor dropout scenario goes silent mid-movement and then recovers.
        sim.startScenario(Scenario.SENSOR_DROPOUT, config)
        val counts = mutableListOf<Int>()
        repeat(80) {
            sim.tickInto(link, 0.1)
            counts += link.drain().size
        }
        assertTrue(0 in counts, "packets stop: $counts")
        assertTrue((counts.lastOrNull() ?: 0) > 0 || counts.takeLast(3).any { it > 0 })

        // Forearm dropout sends upper-arm-only packets.
        sim.startScenario(Scenario.FOREARM_DROPOUT, config)
        var onlyUpper = false
        repeat(80) {
            sim.tickInto(link, 0.1)
            onlyUpper = onlyUpper || link.drain().any { it.frame.upper != null && it.frame.forearm == null }
        }
        assertTrue(onlyUpper, "forearm packets stop while the upper arm continues")

        // A noisy link produces valid but jittery packets and some invalid ones.
        sim.startScenario(Scenario.NOISY_LINK, config)
        repeat(400) { sim.tickInto(link, 0.05) }
        val stats = link.stats()
        assertTrue(stats.invalidPackets > 0, "corrupt packets are counted")
        assertTrue(stats.packets > stats.invalidPackets)

        // Presets and stopping hand control back to the sliders and clear the noise.
        sim.restPose()
        assertEquals(SimInput.Sliders, sim.input)
        assertEquals(0.0, sim.arm.pronationDeg)
        assertFalse(sim.hasScenario(), "presets end the script")
    }

    @Test
    fun switchingArmsKeepsTheForearmRotation() {
        val sim = SimDriver(Side.RIGHT)
        sim.arm.pronationDeg = 33.0
        sim.setSide(Side.LEFT)
        assertEquals(33.0, sim.arm.pronationDeg)
    }
}
