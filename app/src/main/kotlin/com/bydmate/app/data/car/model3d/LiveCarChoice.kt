package com.bydmate.app.data.car.model3d

import android.content.Context
import android.content.SharedPreferences
import com.bydmate.app.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What became of the 3D car since the app started. */
enum class LiveCarState { WAITING, SHOWN, FAILED }

/**
 * Whether the car may be drawn in 3D. A crash in the graphics driver takes the whole app with it, so
 * every start leaves a mark that only a car that got onto the screen, or an orderly end, wipes away.
 * After [MAX_CRASHES] marks in a row this version of the app stays with the pictures.
 */
class LiveCarChoice(private val prefs: SharedPreferences, private val version: Int) {

    private val _wanted = MutableStateFlow(prefs.getBoolean(KEY_WANTED, true))
    val wanted: StateFlow<Boolean> = _wanted.asStateFlow()

    private val _state = MutableStateFlow(if (crashes() < MAX_CRASHES) LiveCarState.WAITING else LiveCarState.FAILED)
    val state: StateFlow<LiveCarState> = _state.asStateFlow()

    /** Turning it on again is also asking for another try. */
    fun setWanted(wanted: Boolean) {
        prefs.edit().putBoolean(KEY_WANTED, wanted).remove(KEY_CRASHES).apply()
        _state.value = LiveCarState.WAITING
        _wanted.value = wanted
    }

    /** Written to the storage before it returns: a crash right after it must find the mark there. */
    fun starting() {
        prefs.edit().putInt(KEY_VERSION, version).putInt(KEY_CRASHES, crashes() + 1).commit()
    }

    fun shown() {
        endedWell()
        _state.value = LiveCarState.SHOWN
    }

    /** It did not work, but the app is still running: pictures until the next start. */
    fun failed() {
        endedWell()
        _state.value = LiveCarState.FAILED
    }

    fun endedWell() = prefs.edit().remove(KEY_CRASHES).apply()

    private fun crashes(): Int = if (prefs.getInt(KEY_VERSION, 0) == version) prefs.getInt(KEY_CRASHES, 0) else 0

    companion object {
        const val MAX_CRASHES = 2
        private const val KEY_WANTED = "wanted"
        private const val KEY_VERSION = "version"
        private const val KEY_CRASHES = "crashes"

        @Volatile
        private var shared: LiveCarChoice? = null

        fun get(context: Context): LiveCarChoice = shared ?: synchronized(this) {
            shared ?: LiveCarChoice(
                context.applicationContext.getSharedPreferences("live_car", Context.MODE_PRIVATE),
                BuildConfig.VERSION_CODE,
            ).also { shared = it }
        }
    }
}
