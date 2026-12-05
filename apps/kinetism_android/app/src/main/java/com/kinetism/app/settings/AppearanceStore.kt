package com.kinetism.app.settings

import android.content.Context
import androidx.core.content.edit
import com.kinetism.ui.theme.Appearance
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Which edge of the patient's screens carries the opt-in line for one-sided neglect. */
enum class EdgeLine(
    val key: String,
    val label: String,
) {
    OFF("off", "Off"),
    LEFT("left", "Left edge"),
    RIGHT("right", "Right edge"),
    ;

    companion object {
        fun fromKey(key: String?): EdgeLine = entries.firstOrNull { it.key == key } ?: OFF
    }
}

data class AppearancePrefs(
    val appearance: Appearance = Appearance.SYSTEM,
    val edgeLine: EdgeLine = EdgeLine.OFF,
)

/**
 * How the app looks on this phone (not patient data). Kept in SharedPreferences rather than the
 * DataStore settings so the activity reads it synchronously before its first frame, and the
 * chosen mode never flashes the other one.
 */
class AppearanceStore(
    context: Context,
) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())

    val prefsFlow: StateFlow<AppearancePrefs> = state.asStateFlow()

    fun current(): AppearancePrefs = state.value

    fun setAppearance(appearance: Appearance) {
        prefs.edit { putString(KEY_APPEARANCE, appearance.key) }
        state.update { it.copy(appearance = appearance) }
    }

    fun setEdgeLine(edgeLine: EdgeLine) {
        prefs.edit { putString(KEY_EDGE_LINE, edgeLine.key) }
        state.update { it.copy(edgeLine = edgeLine) }
    }

    private fun read(): AppearancePrefs = AppearancePrefs(Appearance.fromKey(string(KEY_APPEARANCE)), EdgeLine.fromKey(string(KEY_EDGE_LINE)))

    /** A stored value of another type (a damaged file) reads as unset: follow the phone, no line. */
    private fun string(key: String): String? = try {
        prefs.getString(key, null)
    } catch (e: ClassCastException) {
        null
    }

    companion object {
        const val FILE = "kinetism-appearance"
        private const val KEY_APPEARANCE = "appearance"
        private const val KEY_EDGE_LINE = "edge_line"
    }
}
