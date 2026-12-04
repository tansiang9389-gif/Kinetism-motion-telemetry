package com.kinetism.domain.model

import com.kinetism.domain.clinical.Anthropometrics
import com.kinetism.domain.clinical.GradeModifier
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Muscle
import com.kinetism.domain.clinical.Side
import java.time.Instant
import kotlin.random.Random

/*
 * Patient, measurement and game records shared with the phone and desktop apps
 * (desktop `model.rs`).
 */

/** `source` of records written by the desktop app. */
const val SOURCE_DESKTOP: String = "kinetism-desktop"

/** `source` of records written by this Android app. */
const val SOURCE_ANDROID: String = "android"

data class Patient(
    val id: String,
    val name: String,
    val code: String,
    val arm: Anthropometrics?,
    val affectedSide: Side?,
    val updatedAt: Instant?,
)

enum class MmtSource(
    val key: String,
) {
    /** Suggested by the automatic grading. */
    AUTO("auto"),

    /** Confirmed or overridden by a physiotherapist. */
    PHYSIO("physio"),
}

data class MeasurementRecord(
    val id: String,
    val patientId: String,
    val patientName: String,
    val bodyPart: String,
    val movement: Movement,
    val side: Side?,
    val arm: Anthropometrics,
    val angleDegrees: Double,
    val peakAngleDegrees: Double?,
    val forceNewtons: Double,
    val torqueNm: Double?,
    val mmtGrade: Int,
    val mmtTitle: String,
    val mmtRationale: String,
    val mmtSource: MmtSource,
    val autoMmtGrade: Int?,
    /** + or - set by the physiotherapist, only for grades 2 to 4. */
    val mmtModifier: GradeModifier? = null,
    val attemptNumber: Int,
    val elbowFlexionDegrees: Double?,
    val planeDegrees: Double?,
    val recordedAt: Instant?,
    val source: String,
) {
    val muscles: List<Muscle>
        get() = movement.muscles

    fun badge(): String = "Grade $mmtGrade / 5 ($mmtTitle)"
}

/** Game levels; the declaration order is the desktop sort order (same as [index]). */
enum class GameLevel(
    val key: String,
    val index: Int,
    val title: String,
    val short: String,
) {
    APPLE_TRACE("apple_trace", 0, "Level 0 - Draw the Apple", "L0 Apple"),
    PNF_D1("pnf_d1", 1, "Level 1 - PNF D1 Slice", "L1 D1"),
    PNF_D2("pnf_d2", 2, "Level 2 - PNF D2 Slice", "L2 D2"),

    /** Level 2 reach game: sliding on a table (gravity reduced). */
    TABLETOP("tabletop_slide", 3, "Level 2 - Tabletop Sliding", "L2 Table"),

    /** Level 2 reach game: lifting the arm while lying on the back. */
    SUPINE("supine_lift", 4, "Level 2 - Supine Lift", "L2 Supine"),

    /** Level 3 game: hold the arm still on a target (time held, not force). */
    ISOMETRIC("isometric_hold", 5, "Level 3 - Isometric Hold", "L3 Hold"),

    /** Level 3 game: lift the arm out to the side against gravity. */
    ANTI_GRAVITY("antigravity_raise", 6, "Level 3 - Anti-Gravity Raise", "L3 Raise"),

    /** Level 3 game: everyday arm positions (no finger or grip tasks). */
    FUNCTIONAL("functional_reach", 7, "Level 3 - Functional Reach", "L3 Daily"),
    ;

    val description: String
        get() =
            when (this) {
                APPLE_TRACE -> {
                    "Trace the apple outline in the air with your hand. Finish the outline to slice the apple!"
                }

                PNF_D1 -> {
                    "D1 flexion: swipe from the same-side hip up across your face to the opposite ear, slicing the fruit. Return to the basket at the hip."
                }

                PNF_D2 -> {
                    "D2 flexion: swipe from the opposite hip up and out above your shoulder (like drawing a sword), slicing the fruit. Return to the basket."
                }

                TABLETOP -> {
                    "Rest your arm on a table and slide your hand to each glowing target, forward then out to the side. Hold on each target for a moment."
                }

                ISOMETRIC -> {
                    "Move your arm to the glowing target and hold it still for several seconds. This measures how long you can hold the position. It does not measure strength."
                }

                ANTI_GRAVITY -> {
                    "Sitting up, lift your arm out to the side to each glowing target against gravity, hold, then lower it."
                }

                FUNCTIONAL -> {
                    "Move your arm to everyday positions: reach forward, hand to mouth, reach across to your other shoulder, rest in your lap. Only the arm position is measured."
                }

                SUPINE -> {
                    "Lie on your back. Lift your arm forward to each glowing target, then lower it. Hold on each target for a moment. Calibrate while lying down."
                }
            }

    val muscles: List<Muscle>
        get() =
            when (this) {
                APPLE_TRACE -> listOf(Muscle.MIDDLE_DELTOID, Muscle.ANTERIOR_DELTOID, Muscle.SUPRASPINATUS)
                PNF_D1 -> listOf(Muscle.ANTERIOR_DELTOID, Muscle.PECTORALIS_MAJOR)
                PNF_D2 -> listOf(Muscle.MIDDLE_DELTOID, Muscle.SUPRASPINATUS, Muscle.INFRASPINATUS)
                TABLETOP -> listOf(Muscle.MIDDLE_DELTOID, Muscle.ANTERIOR_DELTOID)
                SUPINE -> listOf(Muscle.ANTERIOR_DELTOID, Muscle.PECTORALIS_MAJOR)
                ISOMETRIC -> listOf(Muscle.MIDDLE_DELTOID, Muscle.SUPRASPINATUS)
                ANTI_GRAVITY -> listOf(Muscle.MIDDLE_DELTOID, Muscle.SUPRASPINATUS, Muscle.ANTERIOR_DELTOID)
                FUNCTIONAL -> listOf(Muscle.ANTERIOR_DELTOID, Muscle.BICEPS_BRACHII)
            }

    /** Reach and active (level 3) games: played when a physiotherapist's plan says so. */
    fun isReach(): Boolean = this in REACH || this in ACTIVE

    fun next(): GameLevel? = when (this) {
        APPLE_TRACE -> PNF_D1
        PNF_D1 -> PNF_D2
        PNF_D2, TABLETOP, SUPINE, ISOMETRIC, ANTI_GRAVITY, FUNCTIONAL -> null
    }

    fun previous(): GameLevel? = when (this) {
        APPLE_TRACE, TABLETOP, SUPINE, ISOMETRIC, ANTI_GRAVITY, FUNCTIONAL -> null
        PNF_D1 -> APPLE_TRACE
        PNF_D2 -> PNF_D1
    }

    companion object {
        /**
         * The fruit levels that unlock one another (not every level: that is [entries]).
         * The reach games are not part of that chain: a physiotherapist's plan decides
         * when they are played.
         */
        val ALL: List<GameLevel> = listOf(APPLE_TRACE, PNF_D1, PNF_D2)
        val REACH: List<GameLevel> = listOf(TABLETOP, SUPINE)

        /** Level 3 games; levels 4 and 5 use the same games. */
        val ACTIVE: List<GameLevel> = listOf(ISOMETRIC, ANTI_GRAVITY, FUNCTIONAL)

        fun fromKey(key: String): GameLevel? = (ALL + REACH + ACTIVE).firstOrNull { it.key == key }

        fun fromIndex(i: Long): GameLevel? = (ALL + REACH + ACTIVE).firstOrNull { it.index.toLong() == i }
    }
}

data class GameSession(
    val id: String,
    val patientId: String,
    val patientName: String,
    val side: Side,
    val level: GameLevel,
    val scorePercent: Double,
    val points: Long,
    val stars: Int,
    val reps: Int,
    val cleanReps: Int,
    val bombsHit: Int,
    val maxCombo: Int,
    val accuracyPercent: Double,
    val completionPercent: Double,
    val durationSeconds: Double,
    val maxElevationDeg: Double,
    val recordedAt: Instant?,
    val source: String,
    /**
     * The approved plan item this round was played against. Only sessions with one are
     * uploaded: the database refuses any other.
     */
    val planItemId: String? = null,
    val assistanceMode: String? = null,
)

/** Score needed on a level to unlock the next one. */
const val UNLOCK_SCORE_PERCENT: Double = 80.0

/** `prefix-<creation time in µs since the epoch>-<4 random lowercase hex digits>`. */
fun newId(prefix: String): String {
    val now = Instant.now()
    val micros = now.epochSecond * 1_000_000L + now.nano / 1_000
    val suffix = Random.nextInt(0x1_0000).toString(16).padStart(4, '0')
    return "$prefix-$micros-$suffix"
}
