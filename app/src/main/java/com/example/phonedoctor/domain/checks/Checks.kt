package com.example.phonedoctor.domain.checks

import kotlinx.serialization.Serializable

/** The six check screens (the charger benchmark lives in the Charging tab). */
enum class CheckModule(val title: String, val subtitle: String) {
    DRAIN("Battery & drain", "Load test, voltage sag, standby drain"),
    AUDIO("Audio, mic & haptics", "Speakers, microphone noise floor, vibration"),
    INPUT("Buttons, biometrics & ports", "Keys, fingerprint/face, charging port"),
    SYSTEM("Storage, RAM & thermal", "Disk speed, memory, heat under load"),
    NETWORK("Network & GPS", "Wi-Fi signal, GPS time to first fix"),
    SCREEN("Display, touch & sensors", "Dead pixels, touch grid, motion sensors"),
}

enum class CheckType(val title: String, val module: CheckModule?) {
    DRAIN_LOAD("Load & voltage sag", CheckModule.DRAIN),
    SPEAKERS("Speakers", CheckModule.AUDIO),
    MICROPHONE("Microphone", CheckModule.AUDIO),
    HAPTICS("Haptics", CheckModule.AUDIO),
    BUTTONS("Buttons", CheckModule.INPUT),
    BIOMETRICS("Biometrics", CheckModule.INPUT),
    PORTS("Charging port", CheckModule.INPUT),
    STORAGE("Storage & RAM", CheckModule.SYSTEM),
    THERMAL("Thermal load", CheckModule.SYSTEM),
    WIFI("Wi-Fi", CheckModule.NETWORK),
    GPS("GPS fix", CheckModule.NETWORK),
    DISPLAY("Display", CheckModule.SCREEN),
    TOUCH("Touch", CheckModule.SCREEN),
    SENSORS("Sensors", CheckModule.SCREEN),

    /** Written by the daily background worker (while charging); not a user-run check. */
    DAILY_SNAPSHOT("Daily snapshot", null);

    val isUserCheck: Boolean get() = module != null

    companion object {
        fun forModule(module: CheckModule): List<CheckType> = entries.filter { it.module == module }
    }
}

enum class CheckStatus(val rank: Int) {
    PASS(0), INFO(1), WARN(2), FAIL(3), SKIPPED(-1);

    companion object {
        /** The worst status in a list (used for module cards). */
        fun worst(statuses: Collection<CheckStatus>): CheckStatus? =
            statuses.filter { it != SKIPPED }.maxByOrNull { it.rank }
    }
}

/** Numeric results (nullable = unsupported on this device) plus human-readable facts. */
@Serializable
data class CheckMetrics(
    val values: Map<String, Double?> = emptyMap(),
    val labels: Map<String, String> = emptyMap(),
)

enum class Better { HIGHER, LOWER, NEUTRAL }

data class MetricDef(
    val key: String,
    val label: String,
    val unit: String,
    val better: Better,
    val decimals: Int = 1,
)

/** Display metadata for each check's metrics, used by result cards, diffs and trend charts. */
object CheckDefinitions {
    private val defs: Map<CheckType, List<MetricDef>> = mapOf(
        CheckType.DRAIN_LOAD to listOf(
            MetricDef("resistance_mohm", "Internal resistance", "mΩ", Better.LOWER, 0),
            MetricDef("sag_mv", "Voltage sag", "mV", Better.LOWER, 0),
            MetricDef("baseline_ma", "Idle current", "mA", Better.LOWER, 0),
            MetricDef("load_ma", "Load current", "mA", Better.NEUTRAL, 0),
            MetricDef("load_drain_pct_h", "Drain under load", "%/h", Better.LOWER, 1),
        ),
        CheckType.SPEAKERS to listOf(
            MetricDef("score", "Passed", "%", Better.HIGHER, 0),
            MetricDef("volume_pct", "Media volume", "%", Better.NEUTRAL, 0),
        ),
        CheckType.MICROPHONE to listOf(
            MetricDef("floor_dbfs", "Noise floor", "dBFS", Better.LOWER, 1),
            MetricDef("avg_dbfs", "Average level", "dBFS", Better.LOWER, 1),
            MetricDef("speech_peak_dbfs", "Voice peak", "dBFS", Better.HIGHER, 1),
        ),
        CheckType.HAPTICS to listOf(
            MetricDef("score", "Passed", "%", Better.HIGHER, 0),
        ),
        CheckType.BUTTONS to listOf(
            MetricDef("score", "Passed", "%", Better.HIGHER, 0),
            MetricDef("vol_up", "Volume up presses", "", Better.NEUTRAL, 0),
            MetricDef("vol_down", "Volume down presses", "", Better.NEUTRAL, 0),
        ),
        CheckType.BIOMETRICS to listOf(
            MetricDef("score", "Passed", "%", Better.HIGHER, 0),
        ),
        CheckType.PORTS to listOf(
            MetricDef("wiggle_disconnects", "Drops during wiggle", "", Better.LOWER, 0),
            MetricDef("flaps_30d", "Connection flaps (30 d)", "", Better.LOWER, 0),
            MetricDef("connects_30d", "Plug-ins (30 d)", "", Better.NEUTRAL, 0),
            MetricDef("handshake_s", "Time to start charging", "s", Better.LOWER, 1),
        ),
        CheckType.STORAGE to listOf(
            MetricDef("seq_write_mbps", "Sequential write", "MB/s", Better.HIGHER, 0),
            MetricDef("seq_read_mbps", "Sequential read (cached)", "MB/s", Better.HIGHER, 0),
            MetricDef("rand_write_iops", "Random 4K write", "IOPS", Better.HIGHER, 0),
            MetricDef("rand_read_iops", "Random 4K read", "IOPS", Better.HIGHER, 0),
            MetricDef("storage_used_pct", "Storage used", "%", Better.NEUTRAL, 0),
            MetricDef("ram_avail_pct", "RAM available", "%", Better.NEUTRAL, 0),
        ),
        CheckType.THERMAL to listOf(
            MetricDef("temp_rise_c", "Battery temp rise", "°C", Better.LOWER, 1),
            MetricDef("peak_temp_c", "Peak battery temp", "°C", Better.LOWER, 1),
            MetricDef("throughput_drop_pct", "CPU slowdown", "%", Better.LOWER, 0),
            MetricDef("max_thermal_status", "Max thermal status", "", Better.LOWER, 0),
        ),
        CheckType.WIFI to listOf(
            MetricDef("rssi_dbm", "Signal", "dBm", Better.HIGHER, 0),
            MetricDef("rssi_std", "Signal variation", "dB", Better.LOWER, 1),
            MetricDef("link_mbps", "Link speed", "Mbps", Better.HIGHER, 0),
            MetricDef("freq_mhz", "Frequency", "MHz", Better.NEUTRAL, 0),
        ),
        CheckType.GPS to listOf(
            MetricDef("ttff_s", "Time to first fix", "s", Better.LOWER, 1),
            MetricDef("best_acc_m", "Best accuracy", "m", Better.LOWER, 1),
            MetricDef("median_acc_m", "Median accuracy", "m", Better.LOWER, 1),
            MetricDef("sats_used", "Satellites used", "", Better.HIGHER, 0),
            MetricDef("avg_cn0", "Avg signal (C/N0)", "dB-Hz", Better.HIGHER, 1),
        ),
        CheckType.DISPLAY to listOf(
            MetricDef("score", "Passed", "%", Better.HIGHER, 0),
        ),
        CheckType.TOUCH to listOf(
            MetricDef("coverage_pct", "Grid covered", "%", Better.HIGHER, 0),
            MetricDef("max_pointers", "Max fingers", "", Better.HIGHER, 0),
            MetricDef("duration_s", "Time taken", "s", Better.LOWER, 0),
        ),
        CheckType.SENSORS to listOf(
            MetricDef("score", "Passed", "%", Better.HIGHER, 0),
            MetricDef("accel_noise", "Accelerometer noise", "m/s²", Better.LOWER, 3),
            MetricDef("accel_mag_err", "Gravity error", "m/s²", Better.LOWER, 2),
            MetricDef("gyro_bias", "Gyroscope bias", "rad/s", Better.LOWER, 3),
            MetricDef("mag_field_ut", "Magnetic field", "µT", Better.NEUTRAL, 1),
        ),
        CheckType.DAILY_SNAPSHOT to listOf(
            MetricDef("storage_free_gb", "Free storage", "GB", Better.HIGHER, 1),
            MetricDef("ram_avail_pct", "RAM available", "%", Better.NEUTRAL, 0),
            MetricDef("battery_temp_c", "Battery temp", "°C", Better.LOWER, 1),
            MetricDef("cycle_count", "Charge cycles", "", Better.NEUTRAL, 0),
            MetricDef("thermal_status", "Thermal status", "", Better.LOWER, 0),
        ),
    )

    fun metrics(type: CheckType): List<MetricDef> = defs[type].orEmpty()

    /** First metric = the one shown in trend charts. */
    fun primary(type: CheckType): MetricDef? = defs[type]?.firstOrNull()

    /** Human words for Android's thermal status levels (PowerManager.THERMAL_STATUS_*). */
    fun thermalStatusLabel(status: Int?): String = when (status) {
        null -> "Unsupported"
        0 -> "None"
        1 -> "Light"
        2 -> "Moderate"
        3 -> "Severe"
        4 -> "Critical"
        5 -> "Emergency"
        6 -> "Shutdown"
        else -> "Unknown"
    }
}
