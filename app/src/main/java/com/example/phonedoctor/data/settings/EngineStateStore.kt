package com.example.phonedoctor.data.settings

import android.content.Context
import androidx.core.content.edit
import com.example.phonedoctor.domain.battery.CurrentNormalizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** Last state the monitor saw, used to repair sessions after the process was killed. */
@Serializable
data class LastKnownSnapshot(
    val timestamp: Long,
    val levelPct: Int,
    val plugged: Boolean,
    val chargeCounterUah: Long?,
    val openSessionId: Long?,
)

/** Internal engine state (not user settings): learned current calibration and the last known snapshot. */
@Singleton
class EngineStateStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("engine", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile private var cachedCalibration: CurrentNormalizer.Calibration? = null

    var calibration: CurrentNormalizer.Calibration
        get() = cachedCalibration ?: (
            prefs.getString(K_CAL, null)?.let { runCatching { json.decodeFromString<CurrentNormalizer.Calibration>(it) }.getOrNull() }
                ?: CurrentNormalizer.Calibration()
            ).also { cachedCalibration = it }
        set(value) {
            if (value == cachedCalibration) return
            cachedCalibration = value
            prefs.edit { putString(K_CAL, json.encodeToString(CurrentNormalizer.Calibration.serializer(), value)) }
        }

    var lastKnown: LastKnownSnapshot?
        get() = prefs.getString(K_LAST, null)?.let { runCatching { json.decodeFromString<LastKnownSnapshot>(it) }.getOrNull() }
        set(value) = prefs.edit {
            if (value == null) remove(K_LAST) else putString(K_LAST, json.encodeToString(LastKnownSnapshot.serializer(), value))
        }

    fun resetCalibration() {
        cachedCalibration = CurrentNormalizer.Calibration()
        prefs.edit { remove(K_CAL) }
    }

    private companion object {
        const val K_CAL = "calibration"
        const val K_LAST = "last_known"
    }
}
