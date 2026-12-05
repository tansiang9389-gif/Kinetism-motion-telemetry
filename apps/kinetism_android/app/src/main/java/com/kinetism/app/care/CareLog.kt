package com.kinetism.app.care

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/**
 * The caregiver's ticks for Today's massages, kept on this phone only: nothing is sent to the
 * physiotherapist. One entry per patient, day and massage; a week of days is kept. The demo
 * keeps its ticks in memory, and signing out clears them.
 */
class CareLog private constructor(
    private val prefs: SharedPreferences?,
) {
    private val entries = MutableStateFlow(read())

    /** The massages of [patientId] ticked on [day]: 1 is the massage after the first exercise. */
    fun massagesDone(
        patientId: String,
        day: LocalDate,
    ): Flow<Set<Int>> = entries.map { massages(it, patientId, day) }

    fun setMassageDone(
        patientId: String,
        day: LocalDate,
        massage: Int,
        done: Boolean,
    ) {
        val oldest = day.minusDays(KEEP_DAYS - 1)
        val kept = entries.value.filterTo(mutableSetOf()) { entry -> dayOf(entry)?.let { !it.isBefore(oldest) } == true }
        val key = "$patientId|$day|$massage"
        if (done) kept += key else kept -= key
        entries.value = kept
        prefs?.edit { putStringSet(KEY, kept) }
    }

    fun clear() {
        entries.value = emptySet()
        prefs?.edit { clear() }
    }

    /** A damaged file (a value of another type) reads as no ticks. */
    private fun read(): Set<String> = try {
        prefs?.getStringSet(KEY, null)?.toSet()
    } catch (e: ClassCastException) {
        null
    } ?: emptySet()

    companion object {
        const val FILE = "kinetism-care-log"
        private const val KEY = "massages"
        private const val KEEP_DAYS = 7L

        fun onPhone(context: Context): CareLog = CareLog(context.getSharedPreferences(FILE, Context.MODE_PRIVATE))

        fun inMemory(): CareLog = CareLog(null)

        private fun massages(
            entries: Set<String>,
            patientId: String,
            day: LocalDate,
        ): Set<Int> = entries.mapNotNullTo(mutableSetOf()) { entry ->
            val parts = entry.split('|')
            if (parts.size == 3 && parts[0] == patientId && parts[1] == day.toString()) parts[2].toIntOrNull() else null
        }

        private fun dayOf(entry: String): LocalDate? = entry.split('|').getOrNull(1)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    }
}
