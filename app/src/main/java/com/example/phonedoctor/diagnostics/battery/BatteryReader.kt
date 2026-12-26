package com.example.phonedoctor.diagnostics.battery

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.phonedoctor.core.Clock
import com.example.phonedoctor.data.settings.EngineStateStore
import com.example.phonedoctor.data.settings.SettingsRepository
import com.example.phonedoctor.domain.battery.CurrentNormalizer
import com.example.phonedoctor.domain.model.BatteryReading
import com.example.phonedoctor.domain.model.ChargeStatus
import com.example.phonedoctor.domain.model.PlugType
import com.example.phonedoctor.domain.model.RawBatteryState
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Reads battery values exactly as the OS reports them. Interface so tests can supply fakes. */
interface RawBatteryReader {
    fun readRaw(): RawBatteryState
}

/**
 * One read = the sticky ACTION_BATTERY_CHANGED intent (level, status, plug, voltage, temp)
 * + BatteryManager properties (current, charge counter). Cheap: no receiver stays registered.
 */
class AndroidBatteryReader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: Clock,
) : RawBatteryReader {
    private val bm: BatteryManager = context.getSystemService(BatteryManager::class.java)

    override fun readRaw(): RawBatteryState {
        val intent = ContextCompat.registerReceiver(
            context, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        return fromIntent(intent)
    }

    fun fromIntent(intent: Intent?): RawBatteryState {
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val cycle = if (Build.VERSION.SDK_INT >= 34) {
            intent?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)?.takeIf { it >= 0 }
        } else null
        val chargeTime = if (Build.VERSION.SDK_INT >= 28) bm.computeChargeTimeRemaining().takeIf { it > 0 } else null
        return RawBatteryState(
            timestamp = clock.now(),
            levelPct = pct.coerceIn(0, 100),
            status = ChargeStatus.fromAndroid(intent?.getIntExtra(BatteryManager.EXTRA_STATUS, 1) ?: 1),
            plugType = PlugType.fromAndroid(intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0),
            voltageRaw = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)?.takeIf { it > 0 },
            currentNowRaw = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).validOrNull(),
            chargeCounterRaw = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER).validOrNull()?.takeIf { it > 0 },
            tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.validOrNull(),
            cycleCount = cycle,
            chargeTimeRemainingMs = chargeTime,
            health = healthLabel(intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, 1) ?: 1),
            technology = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY),
        )
    }

    private fun Int.validOrNull(): Int? = takeIf { it != Int.MIN_VALUE && it != Int.MAX_VALUE }

    private fun healthLabel(v: Int) = when (v) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
        BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
        BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failure"
        BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
        else -> "Unknown"
    }
}

/** Raw read + learned/overridden normalisation = the BatteryReading the rest of the app uses. */
@Singleton
class BatterySampler @Inject constructor(
    private val reader: RawBatteryReader,
    private val store: EngineStateStore,
    private val settings: SettingsRepository,
) {
    fun read(learn: Boolean = true): BatteryReading {
        val raw = reader.readRaw()
        if (learn) store.calibration = CurrentNormalizer.learn(store.calibration, raw)
        val cal = store.calibration
        val s = settings.current
        return CurrentNormalizer.normalize(
            raw,
            CurrentNormalizer.effectiveUnit(cal, s.currentUnit),
            CurrentNormalizer.effectiveInverted(cal, s.currentSign),
        )
    }

    /** Human summary of what was auto-detected, for Settings. */
    fun calibrationSummary(): String {
        val cal = store.calibration
        val unit = when (cal.decidedUnit) {
            null -> "units: learning (${cal.unitSamples.size}/8)"
            else -> "units: ${if (cal.decidedUnit.name == "MILLIAMPS") "mA" else "µA"}"
        }
        val n = cal.signAgree + cal.signDisagree
        val sign = if (n < 6) "sign: learning ($n/6)" else if (cal.signDisagree > cal.signAgree) "sign: inverted" else "sign: normal"
        return "Detected $unit, $sign"
    }
}
