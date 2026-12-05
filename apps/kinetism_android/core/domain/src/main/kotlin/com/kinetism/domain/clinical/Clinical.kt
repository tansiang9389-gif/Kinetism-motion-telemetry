package com.kinetism.domain.clinical

import com.kinetism.domain.math.fmin
import com.kinetism.domain.math.roundHalfAway
import com.kinetism.domain.math.signum
import com.kinetism.domain.math.toRadians
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * MMT grading and the anthropometric load estimates shared with the Flutter phone app
 * (desktop `clinical.rs`; `Side`, `Movement` and `Muscle` are in Vocabulary.kt).
 *
 * Estimated forces are gravitational/inertial loads of the arm segments, not muscle
 * force. Automatic MMT grades are suggestions for physiotherapist review, not a
 * validated clinical score.
 */

const val STANDARD_GRAVITY: Double = 9.80665

val MMT_TITLES: List<String> = listOf("Zero", "Trace", "Poor", "Fair", "Good", "Normal")

/** Grades above 5 read as "Normal"; a negative grade (impossible for the desktop's `u8`) reads as "Zero". */
fun mmtTitle(grade: Int): String = MMT_TITLES[grade.coerceIn(0, 5)]

data class MmtResult(
    val grade: Int,
    val title: String,
    val rationale: String,
    /** Grade needs a physiotherapist decision (palpation for 0/1, resistance for 4/5). */
    val needsPhysioConfirmation: Boolean,
) {
    fun badge(): String = "Grade $grade / 5 ($title)"
}

private fun mmtResult(
    grade: Int,
    rationale: String,
    needsPhysioConfirmation: Boolean,
): MmtResult = MmtResult(grade, mmtTitle(grade), rationale, needsPhysioConfirmation)

/**
 * Elevation (deg) that counts as reaching the 90 deg test range, allowing for
 * sensor and placement tolerance.
 */
const val ABDUCTION_FULL_TEST_RANGE_DEG: Double = 80.0

/** Shoulder abduction against gravity (sitting): automatic grades 0-3 only. */
fun gradeShoulderAbduction(
    peakElevationDeg: Double,
    elbowFlexionDeg: Double?,
    planeDeg: Double?,
): MmtResult {
    val peak = if (peakElevationDeg.isFinite()) peakElevationDeg.coerceIn(0.0, 180.0) else 0.0
    val percent = fmin(peak / 90.0 * 100.0, 100.0)
    val result =
        when {
            peak < 5.0 -> {
                mmtResult(
                    0,
                    "No measurable abduction against gravity. Palpate the deltoid and supraspinatus to tell grade 0 from grade 1 (trace contraction).",
                    true,
                )
            }

            peak < 15.0 -> {
                mmtResult(1, "Flicker of abduction (${fmt(peak, 0)} deg) without functional range.", false)
            }

            peak < ABDUCTION_FULL_TEST_RANGE_DEG -> {
                mmtResult(
                    2,
                    "Partial range against gravity: ${fmt(peak, 0)} deg of the 90 deg test range (${fmt(percent, 0)}%).",
                    false,
                )
            }

            else -> {
                mmtResult(
                    3,
                    "Completes the test range against gravity (${fmt(peak, 0)} deg). Grades 4-5 need manual resistance: physiotherapist to confirm.",
                    true,
                )
            }
        }
    val rationale = StringBuilder(result.rationale)
    if (elbowFlexionDeg != null && elbowFlexionDeg > 30.0) {
        rationale.append(
            " Elbow was bent ${fmt(elbowFlexionDeg, 0)} deg (shorter lever); repeat with the elbow straight for a valid test.",
        )
    }
    if (planeDeg != null) {
        if (planeDeg > 40.0) {
            rationale.append(" Arm drifted forward into flexion (${fmt(planeDeg, 0)} deg from the side plane).")
        } else if (planeDeg < -30.0) {
            rationale.append(" Arm drifted behind the body (${fmt(-planeDeg, 0)} deg).")
        }
    }
    return result.copy(rationale = rationale.toString())
}

/** Arm measurements used for load estimates (same inputs and defaults as the phone app). */
data class Anthropometrics(
    val bicepCm: Double = 29.0,
    val forearmCm: Double = 24.5,
    val armLengthCm: Double = 55.0,
) {
    /** `null` when every measurement is in range, otherwise the message to show (Rust `Err`). */
    fun validate(): String? = checkRange(bicepCm, 10.0, 65.0, "a bicep circumference")
        ?: checkRange(forearmCm, 10.0, 55.0, "a forearm circumference")
        ?: checkRange(armLengthCm, 15.0, 95.0, "an arm length")

    private fun bicepAreaCm2(): Double = bicepCm * bicepCm / (4.0 * PI)

    private fun forearmAreaCm2(): Double = forearmCm * forearmCm / (4.0 * PI)

    /** Frustum volume x soft-tissue density (1.05 g/cm^3). */
    fun totalArmMassKg(): Double {
        val a1 = bicepAreaCm2()
        val a2 = forearmAreaCm2()
        val volume = armLengthCm / 3.0 * (a1 + a2 + sqrt(a1 * a2))
        return volume * 1.05 / 1000.0
    }

    /** Forearm-and-hand share of the arm mass; 1.2 kg when the arm has no size. */
    fun effectiveMovingMassKg(): Double {
        val a1 = bicepAreaCm2()
        val a2 = forearmAreaCm2()
        val sum = a1 + a2
        if (sum <= 0.0) return 1.2
        val distalShare = (0.45 + 0.35 * (a2 / sum)).coerceIn(0.40, 0.75)
        return (totalArmMassKg() * distalShare).coerceIn(0.25, 8.0)
    }

    /** Port of the phone app's `calculateForceNewtons` (elbow flexion model). */
    fun elbowForceNewtons(
        angleDeg: Double,
        accelG: Double,
    ): Double {
        val angle = if (angleDeg.isFinite()) angleDeg.coerceIn(0.0, 180.0) else 0.0
        val accel = if (accelG.isFinite() && accelG >= 0.0) accelG else 0.0
        val mass = effectiveMovingMassKg()
        val radians = angle.coerceIn(12.0, 160.0).toRadians()
        val posture = 0.55 + 0.45 * abs(sin(radians))
        val flexionLoad = 1.0 + 0.38 * (angle / 145.0)
        val lever = (armLengthCm / 55.0).coerceIn(0.55, 1.65)
        val bicepLeverage = (bicepCm / 28.0).coerceIn(0.65, 1.60)
        val gravity = mass * STANDARD_GRAVITY * posture * flexionLoad * lever
        val dynamic = mass * accel * STANDARD_GRAVITY * lever * bicepLeverage
        return round1(gravity + dynamic)
    }

    /** Whole-arm weight component perpendicular to the arm at [elevationDeg]. */
    fun shoulderLoadNewtons(elevationDeg: Double): Double {
        val e = elevationDeg.coerceIn(0.0, 180.0).toRadians()
        return round1(totalArmMassKg() * STANDARD_GRAVITY * sin(e))
    }

    /** Gravitational torque about the shoulder (centre of mass at 44% of arm length). */
    fun shoulderTorqueNm(elevationDeg: Double): Double = round1(shoulderLoadNewtons(elevationDeg) * armLengthCm * 0.01 * 0.44)
}

private fun checkRange(
    value: Double,
    lo: Double,
    hi: Double,
    name: String,
): String? = if (value.isFinite() && value >= lo && value <= hi) {
    null
} else {
    "Enter $name between ${fmt(lo, 0)} and ${fmt(hi, 0)} cm."
}

/** Default accelerometer intensity used by the phone app when only quaternions are streamed. */
const val PHONE_APP_DEFAULT_ACCEL_G: Double = 0.22

/** Port of the phone app's `MmtAssessment.evaluate` for elbow flexion. */
fun gradeElbowFlexion(
    angleDeg: Double,
    forceN: Double,
    arm: Anthropometrics,
): MmtResult {
    val angle = if (angleDeg.isFinite()) angleDeg.coerceIn(0.0, 180.0) else 0.0
    val force = if (forceN.isFinite() && forceN >= 0.0) forceN else 0.0
    val baseline = arm.effectiveMovingMassKg() * STANDARD_GRAVITY
    val ratio = if (baseline > 0.0) force / baseline else 0.0
    val a = fmt(angle, 1)
    val f = fmt(force, 1)
    return when {
        angle < 10.0 && force < 2.0 -> mmtResult(0, "No measurable joint excursion or active force output detected.", true)
        angle < 35.0 || ratio < 0.45 -> mmtResult(1, "Trace muscle activation ($a deg, $f N) without functional excursion.", false)
        angle < 75.0 || ratio < 0.80 -> mmtResult(2, "Partial range of motion ($a deg) with gravity-assisted force ($f N).", false)
        angle < 105.0 || ratio < 1.12 -> mmtResult(3, "Holds target position against gravity ($a deg, $f N) without added resistance.", false)
        angle < 128.0 || ratio < 1.38 -> mmtResult(4, "Full functional range ($a deg) with moderate force capacity ($f N).", false)
        else -> mmtResult(5, "Full range of motion ($a deg) with strong peak force output ($f N).", false)
    }
}

/** Rust `(v * 10.0).round() / 10.0`. */
internal fun round1(v: Double): Double = (v * 10.0).roundHalfAway() / 10.0

/**
 * Rust `format!("{:.N}", v)`: the exact binary value rounded half to even, with the
 * sign of negative values (including -0.0) kept. `String.format` rounds half up instead.
 */
private fun fmt(
    value: Double,
    decimals: Int,
): String {
    if (value.isNaN()) return "NaN"
    if (value.isInfinite()) return if (value > 0.0) "inf" else "-inf"
    val digits = BigDecimal(abs(value)).setScale(decimals, RoundingMode.HALF_EVEN).toPlainString()
    return if (value.signum() < 0.0) "-$digits" else digits
}

/** Draft recovery guidance per MMT grade. Must be reviewed by a physiotherapist. */
data class Guideline(
    val focus: String,
    val activities: List<String>,
    val nextGoal: String,
    val patientMessage: String,
)

/** Grades above 5 get the grade-5 guidance (a negative grade gets the grade-0 guidance, like [mmtTitle]). */
fun guideline(grade: Int): Guideline = when (grade.coerceIn(0, 5)) {
    0 -> {
        Guideline(
            focus = "Elicit a first contraction",
            activities =
            listOf(
                "Caregiver-assisted passive range of motion, 10 slow repetitions, twice daily",
                "Supported positioning of the arm to protect the shoulder",
                "Mirror therapy or imagining the movement while the physio taps the muscle",
            ),
            nextGoal = "Grade 1: a visible or palpable flicker of contraction",
            patientMessage = "Your helper moves the arm for you. Watch and imagine lifting it.",
        )
    }

    1 -> {
        Guideline(
            focus = "Turn the flicker into movement",
            activities =
            listOf(
                "Active-assisted lifts with the caregiver supporting the elbow",
                "Gravity-minimised slides: arm on a table with a towel, slide out to the side",
                "Short holds: try to keep the arm where the helper places it for 3 seconds",
            ),
            nextGoal = "Grade 2: move through range with gravity minimised",
            patientMessage = "Slide your arm on the table. Every small movement counts!",
        )
    }

    2 -> {
        Guideline(
            focus = "Build range against gravity",
            activities =
            listOf(
                "Game Level 0 - draw the apple, small size, 3 apples per session",
                "Table slides progressing to lifting the arm off the table",
                "Active lifts out to the side as high as comfortable, 2 x 10",
            ),
            nextGoal = "Grade 3: lift the arm out to the side to shoulder height (90 deg)",
            patientMessage = "Draw apples in the air and lift a little higher each day.",
        )
    }

    3 -> {
        Guideline(
            focus = "Control and endurance through full range",
            activities =
            listOf(
                "Game Levels 1-2 - PNF D1 and D2 fruit slicing, 8 repetitions",
                "Hold the arm at shoulder height for 5-10 seconds",
                "Slow lowering (eccentric control) from shoulder height",
            ),
            nextGoal = "Grade 4: hold against light resistance (physiotherapist to test)",
            patientMessage = "Great lifting! Slice the fruit along the diagonal and hold at the top.",
        )
    }

    4 -> {
        Guideline(
            focus = "Progressive strengthening",
            activities =
            listOf(
                "Light resistance band in D1/D2 patterns as prescribed",
                "Functional reaching: shelves, combing hair, dressing",
                "Increase repetitions before increasing resistance",
            ),
            nextGoal = "Grade 5: hold against strong resistance (physiotherapist to test)",
            patientMessage = "Your arm is getting strong. Keep up daily practice.",
        )
    }

    else -> {
        Guideline(
            focus = "Maintain strength and function",
            activities =
            listOf(
                "Daily functional use of the arm",
                "Endurance sets in PNF patterns",
                "Keep the game streak going for coordination",
            ),
            nextGoal = "Maintain grade 5 and full function",
            patientMessage = "Excellent! Keep the arm active every day.",
        )
    }
}
