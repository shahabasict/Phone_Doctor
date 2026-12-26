package com.example.phonedoctor.domain.model

enum class ChargeStatus {
    CHARGING, DISCHARGING, NOT_CHARGING, FULL, UNKNOWN;

    companion object {
        /** Maps android.os.BatteryManager.BATTERY_STATUS_* values. */
        fun fromAndroid(value: Int): ChargeStatus = when (value) {
            2 -> CHARGING
            3 -> DISCHARGING
            4 -> NOT_CHARGING
            5 -> FULL
            else -> UNKNOWN
        }
    }
}

enum class PlugType {
    NONE, AC, USB, WIRELESS, DOCK;

    val isPlugged: Boolean get() = this != NONE

    val label: String
        get() = when (this) {
            NONE -> "Battery"
            AC -> "Wall (AC)"
            USB -> "USB"
            WIRELESS -> "Wireless"
            DOCK -> "Dock"
        }

    companion object {
        /** Maps the BatteryManager.EXTRA_PLUGGED bit field. */
        fun fromAndroid(value: Int): PlugType = when {
            (value and 4) != 0 -> WIRELESS
            (value and 1) != 0 -> AC
            (value and 2) != 0 -> USB
            (value and 8) != 0 -> DOCK
            else -> NONE
        }
    }
}

/** Values exactly as the OS reports them, before unit/sign normalisation. */
data class RawBatteryState(
    val timestamp: Long,
    val levelPct: Int,
    val status: ChargeStatus,
    val plugType: PlugType,
    /** EXTRA_VOLTAGE: normally mV, some devices report volts. */
    val voltageRaw: Int?,
    /** BATTERY_PROPERTY_CURRENT_NOW: normally µA, some devices report mA or flip the sign. */
    val currentNowRaw: Int?,
    /** BATTERY_PROPERTY_CHARGE_COUNTER: normally µAh. */
    val chargeCounterRaw: Int?,
    /** EXTRA_TEMPERATURE in tenths of a degree C. */
    val tempTenths: Int?,
    val cycleCount: Int?,
    val chargeTimeRemainingMs: Long?,
    val health: String,
    val technology: String?,
)

/** Normalised battery reading used everywhere in the app. Unsupported values are null. */
data class BatteryReading(
    val timestamp: Long,
    val levelPct: Int,
    val status: ChargeStatus,
    val plugType: PlugType,
    val voltageMv: Int?,
    /** Positive = current flowing into the battery, negative = out of it. */
    val currentMa: Double?,
    val chargeCounterUah: Long?,
    val tempC: Double?,
    val cycleCount: Int? = null,
    val chargeTimeRemainingMs: Long? = null,
    val health: String = "Unknown",
    val technology: String? = null,
) {
    /** Power into (+) or out of (−) the battery. Not the wall power: phone usage and losses are not included. */
    val watts: Double?
        get() = if (voltageMv != null && currentMa != null) voltageMv / 1000.0 * currentMa / 1000.0 else null

    val isPlugged: Boolean get() = plugType.isPlugged
    val isCharging: Boolean get() = status == ChargeStatus.CHARGING
}

enum class SessionEndReason { UNPLUGGED, RECONCILED }

enum class BatteryEventType { SCREEN_ON, SCREEN_OFF, POWER_CONNECTED, POWER_DISCONNECTED, BOOT, SERVICE_START }

/** Minimal event view used by the drain calculator. */
data class PowerEvent(
    val timestamp: Long,
    val type: BatteryEventType,
    val levelPct: Int,
    val chargeCounterUah: Long?,
    val charging: Boolean,
    val screenOn: Boolean,
)

/** Minimal sample view used by session statistics and charts. */
data class SamplePoint(
    val timestamp: Long,
    val levelPct: Int,
    val status: ChargeStatus,
    val watts: Double?,
    val currentMa: Double?,
    val tempC: Double?,
)
