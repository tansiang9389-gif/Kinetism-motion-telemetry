package com.kinetism.domain.game.pnf3d

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.kinematics.ArmState
import com.kinetism.domain.kinematics.JointLimits
import com.kinetism.domain.kinematics.JointPose
import com.kinetism.domain.kinematics.RotationDirection
import com.kinetism.domain.kinematics.reversedKeys
import com.kinetism.domain.kinematics.segmentPointDistance
import com.kinetism.domain.kinematics.track
import com.kinetism.domain.math.Vec3
import com.kinetism.domain.math.fmax
import com.kinetism.domain.math.fmin
import kotlin.math.floor

/*
 * 3D PNF diagonals: therapist-configurable patterns (desktop `pnf3d.rs`; the scoring state
 * machine is in Round3d.kt).
 *
 * The reference patterns are draft starting points for physiotherapist review, not clinical
 * prescriptions. Each is a pair of joint-space poses (shoulder plane, elevation and axial
 * rotation, elbow, forearm rotation, see ArmPose3d.kt); the movement between them is a
 * joint-space interpolation (quaternion slerp for the shoulder), and the wrist path is the
 * forward kinematics of that motion. Every value that matters clinically (range, tolerance,
 * expected forearm rotation and its limits, assistance, difficulty) is a setting. Not every
 * patient can complete a textbook pattern, so the individual reach is a setting too.
 *
 * Spatial movement and forearm rotation are scored as two separate components. Neither is an
 * MMT grade, and nothing here is saved.
 */

const val ZONE_ENTER: Double = 0.14

/** Seconds the wrist must stay in the start zone before a rep begins. */
const val START_DWELL: Double = 0.25

const val SWIPE_TIMEOUT: Double = 30.0

/** Share of swipe frames that may lack a rotation reading before the rep is not scored. */
const val MAX_MISSING_ROTATION: Double = 0.25

private const val TRAJECTORY_SAMPLES = 48

enum class PnfPattern(
    val label: String,
) {
    D1_FLEXION("D1 flexion"),
    D1_EXTENSION("D1 extension"),
    D2_FLEXION("D2 flexion"),
    D2_EXTENSION("D2 extension"),
    ;

    fun isFlexion(): Boolean = this == D1_FLEXION || this == D2_FLEXION

    /**
     * Forearm rotation usually paired with the pattern (flexion with supination, extension
     * with pronation). A starting suggestion only.
     */
    fun suggestedRotation(): RotationDirection = if (isFlexion()) RotationDirection.SUPINATION else RotationDirection.PRONATION

    /**
     * Draft shoulder poses `(start, end)` in the direction of this pattern, for the right arm
     * (the left arm uses the same numbers, mirrored).
     *
     * Shoulder components, as in PNF:
     * - D1 flexion: flexion, adduction, external rotation
     * - D1 extension: extension, abduction, internal rotation
     * - D2 flexion: flexion, abduction, external rotation
     * - D2 extension: extension, adduction, internal rotation
     *
     * "Plane" is the plane of elevation: 0 = abduction side, 90 = forward, larger = across the
     * body. The elbow and forearm are separate trajectories on the same time parameter (see
     * [elbowKeys] and [pronationKeys]); these poses carry no elbow or forearm angle.
     */
    fun referencePoses(): Pair<JointPose, JointPose> {
        fun pose(
            planeDeg: Double,
            elevationDeg: Double,
            axialDeg: Double,
        ) = JointPose(planeDeg = planeDeg, elevationDeg = elevationDeg, axialDeg = axialDeg, elbowDeg = 0.0, pronationDeg = 0.0)
        val (lengthened, shortened) =
            when (this) {
                // Arm down and out beside the same hip, internally rotated; ends across the face
                // toward the opposite shoulder, externally rotated.
                D1_FLEXION, D1_EXTENSION -> Pair(pose(10.0, 30.0, -40.0), pose(125.0, 120.0, 40.0))
                // Arm down and across toward the opposite hip, internally rotated; ends up and
                // out above the same shoulder, externally rotated.
                D2_FLEXION, D2_EXTENSION -> Pair(pose(150.0, 35.0, -40.0), pose(30.0, 135.0, 40.0))
            }
        return if (isFlexion()) Pair(lengthened, shortened) else Pair(shortened, lengthened)
    }

    /**
     * Example elbow-flexion trajectory `(time 0..1, degrees)` that goes with the shoulder
     * movement. Unvalidated simulation example for physiotherapist review.
     * - D1 flexion: the hand comes up and across toward the opposite shoulder and face, so the
     *   elbow flexes from nearly straight to a moderate bend and eases slightly at the end (a
     *   deeper bend with this much external rotation folds the forearm back to the same side).
     * - D2 flexion ("drawing a sword"): the elbow starts bent near the opposite hip, bends a
     *   little further as the hand clears the body, then straightens as the arm reaches up and out.
     * - Extensions play the same trajectory backwards in time.
     */
    fun elbowKeys(): List<Pair<Double, Double>> {
        val flexion =
            when (this) {
                D1_FLEXION, D1_EXTENSION -> listOf(0.0 to 10.0, 0.5 to 50.0, 1.0 to 40.0)
                D2_FLEXION, D2_EXTENSION -> listOf(0.0 to 45.0, 0.5 to 85.0, 1.0 to 5.0)
            }
        return if (isFlexion()) flexion else reversedKeys(flexion)
    }

    /**
     * Example forearm rotation trajectory `(time 0..1, degrees, pronation positive)`. Flexion
     * supinates, extension pronates. Unvalidated simulation example for physiotherapist review.
     */
    fun pronationKeys(): List<Pair<Double, Double>> {
        val flexion =
            when (this) {
                D1_FLEXION, D1_EXTENSION -> listOf(0.0 to 25.0, 0.5 to -5.0, 1.0 to -45.0)
                D2_FLEXION, D2_EXTENSION -> listOf(0.0 to 20.0, 0.5 to -20.0, 1.0 to -50.0)
            }
        return if (isFlexion()) flexion else reversedKeys(flexion)
    }

    companion object {
        val ALL: List<PnfPattern> = listOf(D1_FLEXION, D1_EXTENSION, D2_FLEXION, D2_EXTENSION)
    }
}

/** How the elbow behaves during a pattern. */
enum class ElbowMode(
    val label: String,
) {
    /** Held at [PnfConfig.elbowDeg] (0 = a straight-arm pattern). */
    STRAIGHT("Straight / held"),

    /** The pattern's example elbow trajectory, coordinated with the shoulder. */
    COORDINATED("Coordinated example"),
    ;

    companion object {
        val ALL: List<ElbowMode> = listOf(COORDINATED, STRAIGHT)
    }
}

enum class Assistance(
    val label: String,
) {
    OFF("None"),

    /** Show the guide path and direction arrows. */
    GUIDE("Guide path"),

    /** Guide plus wider fruit and tolerance. */
    ASSISTED("Guide + wider targets"),
    ;

    fun showsGuide(): Boolean = this != OFF

    internal fun widening(): Double = if (this == ASSISTED) 1.5 else 1.0

    companion object {
        val ALL: List<Assistance> = listOf(OFF, GUIDE, ASSISTED)
    }
}

enum class Difficulty(
    val label: String,
) {
    EASY("Easy"),
    NORMAL("Normal"),
    HARD("Hard"),
    ;

    internal fun fruitRadius(): Double = when (this) {
        EASY -> 0.15
        NORMAL -> 0.11
        HARD -> 0.08
    }

    internal fun fruitCount(): Int = when (this) {
        EASY -> 3
        NORMAL -> 4
        HARD -> 5
    }

    companion object {
        val ALL: List<Difficulty> = listOf(EASY, NORMAL, HARD)
    }
}

/** Optional forearm-rotation requirement. The limits are the therapist's, not universal. */
data class RotationRule(
    /** Pronation or supination (never NEUTRAL). */
    val expected: RotationDirection,
    /** Smallest rotation toward [expected] that counts, in degrees. */
    val minDeg: Double,
    /** Largest permitted rotation toward [expected], in degrees. */
    val maxDeg: Double,
) {
    companion object {
        /** Wide placeholder limits for the physiotherapist to adjust per patient. */
        fun placeholder(expected: RotationDirection): RotationRule = RotationRule(expected, 20.0, 120.0)
    }
}

/**
 * A 3D PNF round's settings. `PnfConfig(pattern, side)` is the desktop `PnfConfig::new`;
 * override any default with named arguments or [copy].
 */
data class PnfConfig(
    val pattern: PnfPattern,
    val side: Side,
    /** Shift of the start pose: (plane of elevation, elevation) in degrees. */
    val startShiftDeg: Pair<Double, Double> = Pair(0.0, 0.0),
    /** Elbow behaviour: held, or the pattern's coordinated example trajectory. */
    val elbowMode: ElbowMode = ElbowMode.COORDINATED,
    /** Elbow flexion held in [ElbowMode.STRAIGHT] (0 = straight arm). */
    val elbowDeg: Double = 0.0,
    /** Share of the template path the patient can reach (0.4-1.0). */
    val reach: Double = 0.9,
    /** How far the wrist may stray from the path, arm lengths. */
    val tolerance: Double = 0.14,
    /** `null`: forearm rotation is not assessed. */
    val rotation: RotationRule? = null,
    val assistance: Assistance = Assistance.GUIDE,
    val difficulty: Difficulty = Difficulty.NORMAL,
    val reps: Int = 5,
) {
    /**
     * Switch on rotation assessment with the pattern's usual direction and wide placeholder
     * limits for the therapist to adjust.
     */
    fun withSuggestedRotation(): PnfConfig = copy(rotation = RotationRule(pattern.suggestedRotation(), 20.0, 120.0))

    /** Clamp every setting into a usable range. */
    fun sanitized(): PnfConfig {
        fun finite(
            v: Double,
            fallback: Double,
        ) = if (v.isFinite()) v else fallback
        val rule =
            rotation?.let { r ->
                val expected = if (r.expected == RotationDirection.NEUTRAL) pattern.suggestedRotation() else r.expected
                val minDeg = finite(r.minDeg, 20.0).coerceIn(1.0, 170.0)
                RotationRule(expected, minDeg, finite(r.maxDeg, 120.0).coerceIn(minDeg, 180.0))
            }
        return copy(
            reach = finite(reach, 0.9).coerceIn(0.4, 1.0),
            tolerance = finite(tolerance, 0.14).coerceIn(0.05, 0.4),
            reps = reps.coerceIn(1, 20),
            startShiftDeg =
            Pair(
                finite(startShiftDeg.first, 0.0).coerceIn(-30.0, 30.0),
                finite(startShiftDeg.second, 0.0).coerceIn(-30.0, 30.0),
            ),
            elbowDeg = finite(elbowDeg, 0.0).coerceIn(0.0, JointLimits.DEFAULT.elbow.second),
            rotation = rule,
        )
    }

    /**
     * The arm at [progress] (0 = start, 1 = the end of the whole pattern), scaled by the
     * individual reach. One shared time parameter drives three separate joint trajectories: the
     * shoulder (quaternion slerp between the two shoulder poses), the elbow and the forearm
     * rotation. The wrist is not placed anywhere: it is wherever forward kinematics puts it.
     * `withRotation = false` holds the forearm neutral (a spatial-only movement).
     */
    fun referenceState(
        progress: Double,
        withRotation: Boolean,
    ): ArmState {
        val cfg = sanitized()
        val limits = JointLimits.DEFAULT
        val (template, templateEnd) = cfg.pattern.referencePoses()
        val shifted =
            template.copy(
                planeDeg = template.planeDeg + cfg.startShiftDeg.first,
                elevationDeg = template.elevationDeg + cfg.startShiftDeg.second,
            )
        val start = limits.clamp(shifted)
        val end = limits.clamp(templateEnd)
        val u = progress.coerceIn(0.0, 1.0) * cfg.reach
        val elbow =
            when (cfg.elbowMode) {
                ElbowMode.STRAIGHT -> cfg.elbowDeg
                ElbowMode.COORDINATED -> track(cfg.pattern.elbowKeys(), u)
            }
        val pronation = if (withRotation) track(cfg.pattern.pronationKeys(), u) else 0.0
        val limited = limits.clamp(JointPose.REST.copy(elbowDeg = elbow, pronationDeg = pronation))
        return ArmState(
            humerus = start.humerus(cfg.side).slerp(end.humerus(cfg.side), u),
            elbowDeg = limited.elbowDeg,
            pronationDeg = limited.pronationDeg,
        )
    }

    internal fun toleranceEffective(): Double = tolerance * assistance.widening()

    internal fun fruitRadiusEffective(): Double = difficulty.fruitRadius() * assistance.widening()
}

/**
 * The wrist path of a pattern: forward kinematics of the joint-space reference motion,
 * sampled. The simulator walks the same motion, so the game's path and the simulated wrist
 * are the same positions by construction.
 */
class Trajectory private constructor(
    private val points: List<Vec3>,
) {
    val start: Vec3 = points[0]
    val end: Vec3 = points[TRAJECTORY_SAMPLES]

    fun point(t: Double): Vec3 {
        val x = t.coerceIn(0.0, 1.0) * TRAJECTORY_SAMPLES.toDouble()
        val i = minOf(floor(x).toInt(), TRAJECTORY_SAMPLES - 1)
        val f = x - i.toDouble()
        return points[i] + (points[i + 1] - points[i]).scale(f)
    }

    fun tangent(t: Double): Vec3 {
        val x = t.coerceIn(0.0, 1.0) * TRAJECTORY_SAMPLES.toDouble()
        val i = minOf(floor(x).toInt(), TRAJECTORY_SAMPLES - 1)
        return (points[i + 1] - points[i]).normalized() ?: Vec3.Y
    }

    /** Distance from [p] to the path. */
    fun distance(p: Vec3): Double = (0 until TRAJECTORY_SAMPLES).fold(Double.POSITIVE_INFINITY) { m, i ->
        fmin(m, segmentPointDistance(points[i], points[i + 1], p))
    }

    /** Progress (0..1) of the path point nearest to [p]. */
    fun nearestProgress(p: Vec3): Double {
        var bestDistance = Double.POSITIVE_INFINITY
        var bestProgress = 0.0
        for (i in 0 until TRAJECTORY_SAMPLES) {
            val a = points[i]
            val ab = points[i + 1] - a
            val len2 = fmax(ab.dot(ab), 1e-12)
            val f = ((p - a).dot(ab) / len2).coerceIn(0.0, 1.0)
            val d = (p - (a + ab.scale(f))).length()
            if (d < bestDistance) {
                bestDistance = d
                bestProgress = (i.toDouble() + f) / TRAJECTORY_SAMPLES.toDouble()
            }
        }
        return bestProgress
    }

    /** Farthest distance of any path point from the shoulder (desktop test helper). */
    internal fun maxRadius(): Double = points.fold(0.0) { m, p -> fmax(m, p.length()) }

    companion object {
        fun fromConfig(cfg: PnfConfig): Trajectory {
            val c = cfg.sanitized()
            return Trajectory(
                (0..TRAJECTORY_SAMPLES).map { i ->
                    c.referenceState(i.toDouble() / TRAJECTORY_SAMPLES.toDouble(), false).skeleton(c.side).wrist
                },
            )
        }
    }
}
