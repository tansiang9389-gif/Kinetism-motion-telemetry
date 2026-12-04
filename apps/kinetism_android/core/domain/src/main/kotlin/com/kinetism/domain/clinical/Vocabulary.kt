package com.kinetism.domain.clinical

/** Arm side (desktop `clinical::Side`). The desktop default is [RIGHT]. */
enum class Side(
    val key: String,
    val label: String,
    val sign: Double,
) {
    LEFT("left", "Left", -1.0),
    RIGHT("right", "Right", 1.0),
    ;

    fun other(): Side = if (this == LEFT) RIGHT else LEFT

    companion object {
        val DEFAULT = RIGHT

        fun fromKey(key: String): Side? = when (key.trim().lowercase()) {
            "left", "l" -> LEFT
            "right", "r" -> RIGHT
            else -> null
        }
    }
}

/** Measured movement (desktop `clinical::Movement`). */
enum class Movement(
    val key: String,
    val label: String,
    /** Value of the phone app's `bodyPart` field. */
    val bodyPart: String,
    /** Typical full active range (AAOS reference values). */
    val normalRangeDeg: Double,
) {
    SHOULDER_ABDUCTION("shoulder_abduction", "Shoulder abduction", "Shoulder", 180.0),
    ELBOW_FLEXION("elbow_flexion", "Elbow flexion", "Arm", 150.0),
    ;

    val muscles: List<Muscle>
        get() =
            when (this) {
                SHOULDER_ABDUCTION -> listOf(Muscle.MIDDLE_DELTOID, Muscle.SUPRASPINATUS)
                ELBOW_FLEXION -> listOf(Muscle.BICEPS_BRACHII)
            }

    companion object {
        fun fromKey(key: String): Movement? = entries.firstOrNull { it.key == key }

        /** Records written by the phone app have no `movement`; infer it from `bodyPart`. */
        fun infer(
            movement: String?,
            bodyPart: String,
        ): Movement = movement?.let(::fromKey)
            ?: if (bodyPart.equals("shoulder", ignoreCase = true)) SHOULDER_ABDUCTION else ELBOW_FLEXION
    }
}

/** Muscles shown on the body map (desktop `clinical::Muscle`, same order). */
enum class Muscle(
    val key: String,
    val label: String,
) {
    MIDDLE_DELTOID("middle_deltoid", "Middle deltoid"),
    SUPRASPINATUS("supraspinatus", "Supraspinatus"),
    ANTERIOR_DELTOID("anterior_deltoid", "Anterior deltoid"),
    PECTORALIS_MAJOR("pectoralis_major_clavicular", "Pectoralis major (clavicular)"),
    INFRASPINATUS("infraspinatus", "Infraspinatus"),
    BICEPS_BRACHII("biceps_brachii", "Biceps brachii"),
    ;

    /** Measurement that produces an MMT grade for this muscle, if any. */
    fun gradedBy(): Movement? = Movement.entries.firstOrNull { this in it.muscles }

    companion object {
        fun fromKey(key: String): Muscle? = entries.firstOrNull { it.key == key }
    }
}
