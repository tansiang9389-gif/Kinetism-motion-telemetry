package com.kinetism.domain.clinical

import kotlin.math.ceil

/*
 * Clinical grade presentation, the replaceable grader interface, and the rule-based
 * exercise suggestion (desktop `grading.rs`).
 *
 * Three separate things never share a field: the clinician-confirmed MMT grade (with an
 * optional + or -), the provisional automatic estimate, and the exercise level. Grades
 * 0 and 1 stay distinct in the clinical record; only the exercise level groups them.
 * The thresholds themselves live in Clinical.kt and are unchanged.
 */

enum class GradeModifier(
    val key: String,
) {
    MINUS("minus"),
    PLUS("plus"),
    ;

    companion object {
        fun fromKey(key: String): GradeModifier? = entries.firstOrNull { it.key == key }
    }
}

/** The protocol used here defines + and - only for grades 2 to 4. */
fun allowsModifier(grade: Int): Boolean = grade in 2..4

/** "3+", "2-" or "4"; a modifier on a grade that cannot carry one is dropped. */
fun formatGrade(
    grade: Int,
    modifier: GradeModifier?,
): String = when {
    modifier == GradeModifier.PLUS && allowsModifier(grade) -> "$grade+"
    modifier == GradeModifier.MINUS && allowsModifier(grade) -> "$grade-"
    else -> grade.toString()
}

/**
 * Exercise level for a grade. Level 1 groups grades 0 and 1; it is a recommendation
 * bucket, not a clinical grade. Mirrors the database function.
 */
fun exerciseLevel(grade: Int): Int = when (grade) {
    0, 1 -> 1
    2 -> 2
    3 -> 3
    else -> 4
}

/**
 * What a grader looks at. Sensors cannot establish grade 0 versus 1 or 4 versus 5;
 * graders must say so through [MmtResult.needsPhysioConfirmation].
 */
data class GradingInput(
    val movement: Movement,
    val peakAngleDeg: Double,
    val elbowFlexionDeg: Double?,
    val planeDeg: Double?,
    val forceN: Double,
    val arm: Anthropometrics,
)

/**
 * A grader gives a provisional estimate. A future model-based grader plugs in here; it
 * must still be reviewed and confirmed by a physiotherapist.
 */
interface Grader {
    val name: String
    val version: String

    fun grade(input: GradingInput): MmtResult
}

/** The existing fixed-threshold rules (not clinically validated). */
object RuleBasedGrader : Grader {
    override val name: String = "rule_based"
    override val version: String = "rule-v1"

    override fun grade(input: GradingInput): MmtResult = when (input.movement) {
        Movement.SHOULDER_ABDUCTION -> gradeShoulderAbduction(input.peakAngleDeg, input.elbowFlexionDeg, input.planeDeg)
        Movement.ELBOW_FLEXION -> gradeElbowFlexion(input.peakAngleDeg, input.forceN, input.arm)
    }
}

/** The angles from [fromDeg] up to [toDeg] whose peak earns [grade]: one wedge of the live grade fan. */
data class GradeZone(
    val grade: Int,
    val fromDeg: Double,
    val toDeg: Double,
) {
    operator fun contains(angleDeg: Double): Boolean = angleDeg >= fromDeg && angleDeg < toDeg
}

/**
 * 0° to 180° split where [gradeAt] changes: which grade a peak at each angle earns, in order.
 * The grade is sampled every [stepDeg]; where it changes between two samples, the exact angle
 * of the change is found by bisection, so a zone holds exactly the angles graded alike (each
 * step is assumed to hold at most one change: the graders' thresholds are degrees apart).
 */
fun gradeZones(
    stepDeg: Double = 0.5,
    gradeAt: (angleDeg: Double) -> Int,
): List<GradeZone> {
    require(stepDeg > 0.0) { "stepDeg must be positive" }
    val zones = mutableListOf<GradeZone>()
    var start = 0.0
    var grade = gradeAt(0.0)
    var previous = 0.0
    val samples = ceil(180.0 / stepDeg).toInt()
    for (i in 1..samples) {
        val angle = minOf(i * stepDeg, 180.0)
        val next = gradeAt(angle)
        if (next != grade) {
            val edge = firstAngleNotGraded(grade, previous, angle, gradeAt)
            zones += GradeZone(grade, start, edge)
            start = edge
            grade = next
        }
        previous = angle
    }
    zones += GradeZone(grade, start, 180.0)
    return zones
}

/** The first angle after [below] (graded [grade]) and up to [atOrAbove] (graded otherwise) not graded [grade]. */
private fun firstAngleNotGraded(
    grade: Int,
    below: Double,
    atOrAbove: Double,
    gradeAt: (Double) -> Int,
): Double {
    var low = below
    var high = atOrAbove
    while (true) {
        val mid = (low + high) / 2.0
        // Stop once no double is left between the two.
        if (mid <= low || mid >= high) return high
        if (gradeAt(mid) == grade) low = mid else high = mid
    }
}

/** The zone [angleDeg] falls in, clamped to 0°–180° (180° belongs to the last zone); null when there is none. */
fun List<GradeZone>.zoneOf(angleDeg: Double): GradeZone? {
    if (isEmpty() || angleDeg.isNaN()) return null
    val angle = angleDeg.coerceIn(0.0, 180.0)
    return firstOrNull { angle in it } ?: last()
}

/** One suggested exercise, before a physiotherapist has seen it. */
data class SuggestedItem(
    val exerciseKey: String,
    val exerciseLevel: Int,
    val assistanceMode: String,
    val reps: Int,
    val caregiverRequired: Boolean,
    val caregiverInstructions: String,
)

private const val ASSISTED_INSTRUCTIONS = "The caregiver supports the arm and lets the patient do as much as they can. Stop if the patient reports pain."

/**
 * Only exercises that exist in the app are suggested. Level 2 also offers the tabletop
 * and supine reach games. Levels 3 and 4 have no dedicated games yet, so they get the
 * existing PNF game as an active exercise and the physiotherapist decides on anything
 * more. The app never suggests added weight or resistance.
 */
fun suggestItems(level: Int): List<SuggestedItem> {
    fun item(
        key: String,
        mode: String,
        caregiver: Boolean,
        text: String,
    ): SuggestedItem = SuggestedItem(
        exerciseKey = key,
        exerciseLevel = level,
        assistanceMode = mode,
        reps = 8,
        caregiverRequired = caregiver,
        caregiverInstructions = text,
    )

    return when (level) {
        0, 1 -> {
            listOf(
                item(
                    "pnf_d1",
                    "passive",
                    true,
                    "The caregiver moves the arm slowly through the pattern. Stop if the patient reports pain.",
                ),
            )
        }

        2 -> {
            listOf(
                item("pnf_d1", "active_assisted", true, ASSISTED_INSTRUCTIONS),
                item("pnf_d2", "active_assisted", true, ASSISTED_INSTRUCTIONS),
                item(
                    "tabletop_slide",
                    "active_assisted",
                    true,
                    "The arm rests on a table. The caregiver helps the hand slide only as much as needed. Stop if the patient reports pain.",
                ),
                item(
                    "supine_lift",
                    "active_assisted",
                    true,
                    "The patient lies on their back. The caregiver supports the arm and lets the patient lift as much as they can. Stop if the patient reports pain.",
                ),
            )
        }

        else -> {
            listOf(
                item("pnf_d1", "active", false, ""),
                item("pnf_d2", "active", false, ""),
                item("isometric_hold", "active", false, ""),
                item("antigravity_raise", "active", false, ""),
                item("functional_reach", "active", false, ""),
            )
        }
    }
}
