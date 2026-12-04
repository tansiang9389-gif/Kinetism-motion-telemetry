package com.kinetism.domain.sim

import com.kinetism.domain.game.pnf3d.PnfConfig
import com.kinetism.domain.game.pnf3d.PnfPattern
import com.kinetism.domain.kinematics.ArmState
import com.kinetism.domain.kinematics.JointPose
import com.kinetism.domain.math.remEuclid
import kotlin.math.PI
import kotlin.math.sin

/*
 * Scripted simulator scenarios for the 3D game (desktop `scenarios.rs`): synchronized upper-arm
 * and forearm motion for elbow, shoulder, forearm-rotation and PNF patterns, including incorrect
 * movements and sensor problems.
 *
 * Scenarios are pure functions of time, so they are easy to test and the simulator just samples
 * them. Diagonal scenarios play the joint-space reference motion of the pnf3d package: shoulder
 * (slerp), elbow and forearm rotation as three separate trajectories on one shared time
 * parameter, so the simulated arm moves like an arm: no inverse kinematics. Everything they
 * drive is simulated data: the app marks it as practice and never saves it as a patient
 * measurement.
 */

/** Seconds for one repetition of a scenario. */
const val CYCLE_SECONDS: Double = 8.0

enum class LinkQuality {
    GOOD,

    /** No packets at all. */
    SILENT,

    /** Packets carry only the upper arm. */
    FOREARM_MISSING,

    /** Small orientation noise and occasional corrupt packets. */
    NOISY,
}

/** The simulated arm at one instant, plus the state of the link. */
data class ScenarioPose(
    val state: ArmState,
    val quality: LinkQuality,
)

enum class Scenario(
    val label: String,
) {
    ELBOW_FLEX_EXT("Elbow flexion / extension"),
    SHOULDER_ABDUCTION("Shoulder abduction"),
    SHOULDER_FLEXION("Shoulder flexion"),
    FOREARM_ROTATION("Forearm rotation"),
    D1_FLEXION("D1 flexion"),
    D1_EXTENSION("D1 extension"),
    D2_FLEXION("D2 flexion"),
    D2_EXTENSION("D2 extension"),

    /** D2 flexion with the forearm held neutral (shoulder and elbow only). */
    D2_NO_ROTATION("D2 flexion, forearm held neutral"),

    /** D2 flexion that stops about halfway. */
    INCOMPLETE_D2("Incomplete D2 (stops halfway)"),

    /** The D1 diagonal while D2 is asked for. */
    WRONG_DIAGONAL("Wrong diagonal (D1 instead of D2)"),

    /** All packets stop for a moment mid-movement. */
    SENSOR_DROPOUT("Sensor dropout"),

    /** Only the forearm sensor stops reporting. */
    FOREARM_DROPOUT("Forearm sensor dropout"),

    /** Jitter and corrupt packets. */
    NOISY_LINK("Noisy link"),
    ;

    private fun qualityAt(phase: Double): LinkQuality = when {
        this == SENSOR_DROPOUT && phase >= 2.0 && phase < 3.5 -> LinkQuality.SILENT
        this == FOREARM_DROPOUT && phase >= 2.0 && phase < 3.5 -> LinkQuality.FOREARM_MISSING
        this == NOISY_LINK -> LinkQuality.NOISY
        else -> LinkQuality.GOOD
    }

    /** The pattern the scenario is meant to be played against. */
    fun targetPattern(): PnfPattern = when (this) {
        D1_FLEXION -> PnfPattern.D1_FLEXION
        D1_EXTENSION -> PnfPattern.D1_EXTENSION
        D2_EXTENSION -> PnfPattern.D2_EXTENSION
        else -> PnfPattern.D2_FLEXION
    }

    /**
     * Pose [t] seconds into the scenario (it repeats every [CYCLE_SECONDS]). Diagonal scenarios
     * walk the movement the therapist configured (reach, start shift, held elbow), so a
     * simulated patient matches any setting.
     */
    fun sampleFor(
        config: PnfConfig,
        t: Double,
    ): ScenarioPose {
        val side = config.side
        val phase = if (t.isFinite()) t.remEuclid(CYCLE_SECONDS) else 0.0
        val s = cycleProgress(phase)

        fun joints(pose: JointPose): ArmState = pose.state(side)

        fun pattern(
            pattern: PnfPattern,
            progress: Double,
            rotate: Boolean,
        ): ArmState = config.copy(pattern = pattern).referenceState(progress, rotate)
        val state =
            when (this) {
                ELBOW_FLEX_EXT -> {
                    joints(JointPose.REST.copy(elbowDeg = 120.0 * s))
                }

                SHOULDER_ABDUCTION -> {
                    joints(JointPose.REST.copy(elevationDeg = 120.0 * s))
                }

                SHOULDER_FLEXION -> {
                    joints(JointPose.REST.copy(planeDeg = 90.0, elevationDeg = 120.0 * s))
                }

                FOREARM_ROTATION -> {
                    // Arm held forward: sweep supination then pronation.
                    val sweep = sin((phase / CYCLE_SECONDS) * (2.0 * PI))
                    joints(JointPose.REST.copy(planeDeg = 90.0, elevationDeg = 60.0, pronationDeg = 70.0 * sweep))
                }

                D1_FLEXION -> {
                    pattern(PnfPattern.D1_FLEXION, s, true)
                }

                D1_EXTENSION -> {
                    pattern(PnfPattern.D1_EXTENSION, s, true)
                }

                D2_EXTENSION -> {
                    pattern(PnfPattern.D2_EXTENSION, s, true)
                }

                D2_NO_ROTATION -> {
                    pattern(PnfPattern.D2_FLEXION, s, false)
                }

                INCOMPLETE_D2 -> {
                    pattern(PnfPattern.D2_FLEXION, s * 0.55, true)
                }

                WRONG_DIAGONAL -> {
                    pattern(PnfPattern.D1_FLEXION, s, true)
                }

                D2_FLEXION, SENSOR_DROPOUT, FOREARM_DROPOUT, NOISY_LINK -> {
                    pattern(PnfPattern.D2_FLEXION, s, true)
                }
            }
        return ScenarioPose(state, qualityAt(phase))
    }

    companion object {
        val ALL: List<Scenario> =
            listOf(
                D2_FLEXION,
                D2_NO_ROTATION,
                D2_EXTENSION,
                D1_FLEXION,
                D1_EXTENSION,
                FOREARM_ROTATION,
                ELBOW_FLEX_EXT,
                SHOULDER_ABDUCTION,
                SHOULDER_FLEXION,
                INCOMPLETE_D2,
                WRONG_DIAGONAL,
                SENSOR_DROPOUT,
                FOREARM_DROPOUT,
                NOISY_LINK,
            )
    }
}

private fun smoothstep(x: Double): Double {
    val c = x.coerceIn(0.0, 1.0)
    return c * c * (3.0 - 2.0 * c)
}

/** 0 at the start position, 1 at the end: hold, move out, hold, move back, hold. */
fun cycleProgress(phase: Double): Double = when {
    phase < 1.0 -> 0.0
    phase < 4.0 -> smoothstep((phase - 1.0) / 3.0)
    phase < 4.5 -> 1.0
    phase < 7.5 -> 1.0 - smoothstep((phase - 4.5) / 3.0)
    else -> 0.0
}
