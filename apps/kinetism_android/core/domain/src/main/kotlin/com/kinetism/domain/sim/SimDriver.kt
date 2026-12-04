package com.kinetism.domain.sim

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.game.pnf3d.PnfConfig
import com.kinetism.domain.kinematics.ArmState
import com.kinetism.domain.kinematics.SimArm
import com.kinetism.domain.math.FastRand
import com.kinetism.domain.math.Pt
import com.kinetism.domain.math.Quat
import com.kinetism.domain.math.Vec3
import kotlin.random.Random

/*
 * Simulated `Physio_A` sensor for demos without hardware (desktop `sim.rs`). Generates real
 * quaternion packets from a virtual arm at the firmware rate; the app feeds them through the
 * same text parser and calibration pipeline as Bluetooth data.
 */

/** Seconds between packets: the firmware's 20 Hz. */
private const val PACKET_INTERVAL = 0.05

/** Orientation noise (rad) added to every packet of a noisy link. */
private const val NOISE_RAD = 0.012

/** Share of packets replaced by garbage on a noisy link. */
private const val GARBAGE_CHANCE = 0.04

/** The corrupt payload a noisy link sends instead of a packet (three values instead of eight). */
const val CORRUPT_PACKET: String = "1,2,3"

sealed class SimInput {
    /** Elevation / plane / elbow sliders. */
    data object Sliders : SimInput()

    /** Hand follows a target point (pointer or autopilot), in the 2D game's coordinates. */
    data class HandTarget(
        val point: Pt,
    ) : SimInput()

    /** A scripted 3D scenario (see [SimDriver.startScenario]). */
    data object Scenario : SimInput()
}

/**
 * The simulated arm and its packet clock. Time only advances through [tick]'s `dt`; the
 * receiving link stamps arrival times itself. [seed] fixes the noisy link's randomness (the
 * desktop seeds it randomly).
 */
class SimDriver(
    side: Side,
    seed: Long? = null,
) {
    var arm: SimArm = SimArm(side)
        private set
    var input: SimInput = SimInput.Sliders
    private var accum = 0.0
    private var scenario: RunningScenario? = null

    /** The joint state the running scenario last simulated (ground truth, not a measurement). */
    private var lastTruth: ArmState? = null
    private var quality = LinkQuality.GOOD
    private val rng = FastRand(seed ?: Random.nextLong())

    private class RunningScenario(
        val scenario: Scenario,
        val config: PnfConfig,
        var t: Double,
    )

    /** True while a scripted scenario is loaded (desktop test access to the private field). */
    internal fun hasScenario(): Boolean = scenario != null

    /**
     * Play a scripted scenario from its start. [config] fixes the diagonal the simulated patient
     * walks (the therapist's reach and start offset).
     */
    fun startScenario(
        scenario: Scenario,
        config: PnfConfig,
    ) {
        this.scenario = RunningScenario(scenario, config, 0.0)
        input = SimInput.Scenario
    }

    /** What the running scenario simulated last. For debugging and tests; the app itself only ever sees the sensor packets. */
    fun truth(): ArmState? = lastTruth

    fun stopScenario() {
        scenario = null
        lastTruth = null
        arm.clearScriptedShoulder()
        quality = LinkQuality.GOOD
        if (input == SimInput.Scenario) {
            input = SimInput.Sliders
        }
    }

    private fun noisy(q: Quat): Quat {
        val x = rng.f64() - 0.5
        val y = rng.f64() - 0.5
        val z = rng.f64() - 0.5
        val angle = (rng.f64() - 0.5) * 2.0 * NOISE_RAD
        return (Quat.fromAxisAngle(Vec3(x, y, z), angle) * q).normalized() ?: q
    }

    fun setSide(side: Side) {
        if (arm.side != side) {
            val next = SimArm(side)
            next.elevationDeg = arm.elevationDeg
            next.planeDeg = arm.planeDeg
            next.elbowDeg = arm.elbowDeg
            next.pronationDeg = arm.pronationDeg
            next.axialDeg = arm.axialDeg
            arm = next
        }
    }

    fun restPose() {
        input = SimInput.Sliders
        arm.elevationDeg = 0.0
        arm.planeDeg = 0.0
        arm.elbowDeg = 0.0
        arm.pronationDeg = 0.0
        arm.axialDeg = 0.0
        arm.clearScriptedShoulder()
        stopScenario()
    }

    fun forwardPose() {
        input = SimInput.Sliders
        arm.elevationDeg = 60.0
        arm.planeDeg = 90.0
        arm.elbowDeg = 0.0
        arm.pronationDeg = 0.0
        arm.axialDeg = 0.0
        arm.clearScriptedShoulder()
        stopScenario()
    }

    /**
     * Advance [dt] seconds and emit the packets due at the firmware rate (20 Hz). Each packet
     * goes to [emit] as `(upper, forearm)`; `forearm` is `null` when only the upper-arm sensor
     * reports. The app encodes it with `FrameParser.encode` and pushes it through its text
     * parser, like the desktop. A noisy link also sends [CORRUPT_PACKET] to [onCorrupt] in
     * place of some packets.
     */
    fun tick(
        dt: Double,
        onCorrupt: (payload: String) -> Unit = {},
        emit: (upper: Quat, forearm: Quat?) -> Unit,
    ) {
        val target = input
        if (target is SimInput.HandTarget) {
            arm.setHandTarget(target.point.x, target.point.y)
        }
        val running = scenario
        if (input == SimInput.Scenario && running != null) {
            running.t += dt
            val pose = running.scenario.sampleFor(running.config, running.t)
            arm.applyState(pose.state)
            lastTruth = pose.state
            quality = pose.quality
        }
        accum += dt
        while (accum >= PACKET_INTERVAL) {
            accum -= PACKET_INTERVAL
            val (u, f) = arm.quats()
            when (quality) {
                LinkQuality.GOOD -> emit(u, f)
                LinkQuality.SILENT -> Unit
                LinkQuality.FOREARM_MISSING -> emit(u, null)
                LinkQuality.NOISY -> {
                    if (rng.f64() < GARBAGE_CHANCE) {
                        onCorrupt(CORRUPT_PACKET)
                    } else {
                        val nu = noisy(u)
                        val nf = noisy(f)
                        emit(nu, nf)
                    }
                }
            }
        }
    }
}
