package com.example.phonedoctor.diagnostics.battery

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.example.phonedoctor.core.PdLog
import com.example.phonedoctor.data.repository.ChargingRepository
import com.example.phonedoctor.data.repository.EventRepository
import com.example.phonedoctor.data.settings.SettingsRepository
import com.example.phonedoctor.domain.model.BatteryEventType
import com.example.phonedoctor.domain.model.BatteryReading
import com.example.phonedoctor.domain.model.ChargeStatus
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/**
 * Battery budget (the core design rule):
 *  - On battery: no timers, no alarms, no held wake locks. Only screen on/off and plug-in
 *    broadcasts are received, each writing one row under a wake lock of at most 5 s.
 *  - While charging: samples every 5 s (first 10 min) then every 30 s under a partial wake
 *    lock. Power comes from the charger. Sampling stops as soon as charging finishes (FULL or
 *    a protection cap) and the wake lock is released immediately on unplug.
 */
@AndroidEntryPoint
class ChargingMonitorService : Service() {

    @Inject lateinit var sampler: BatterySampler
    @Inject lateinit var engine: SessionEngine
    @Inject lateinit var events: EventRepository
    @Inject lateinit var charging: ChargingRepository
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var notifications: MonitorNotifications

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var power: PowerManager
    private var chargeWakeLock: PowerManager.WakeLock? = null
    private var samplingJob: Job? = null
    @Volatile private var batteryReceiverRegistered = false
    @Volatile private var currentSessionId: Long? = null
    private var lastNotificationAt = 0L
    private val heatAlertedSessions = mutableSetOf<Long>()

    /** Always registered: these broadcasts only arrive when something already woke the phone. */
    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> onPowerConnected()
                Intent.ACTION_POWER_DISCONNECTED -> onPowerDisconnected()
                Intent.ACTION_SCREEN_ON -> recordScreen(true)
                Intent.ACTION_SCREEN_OFF -> recordScreen(false)
            }
        }
    }

    /** Registered only while plugged in (it fires often): resumes sampling and backs up unplug detection. */
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            val status = ChargeStatus.fromAndroid(intent.getIntExtra(BatteryManager.EXTRA_STATUS, 1))
            if (plugged == 0) {
                onPowerDisconnected()
            } else if (status == ChargeStatus.CHARGING && samplingJob?.isActive != true) {
                startSampling("resume")
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        power = getSystemService(PowerManager::class.java)
        if (!startInForeground("Starting…")) return
        running.value = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(this, stateReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        PdLog.i("monitor_start", "sdk" to Build.VERSION.SDK_INT)
        scope.launch {
            withEventWakeLock {
                val r = sampler.read()
                events.record(BatteryEventType.SERVICE_START, r, power.isInteractive)
                when (val result = engine.reconcile(r)) {
                    is ReconcileResult.Charging -> {
                        currentSessionId = result.session.id
                        registerBatteryReceiver()
                        startSampling("start")
                    }
                    ReconcileResult.Unplugged -> updateNotification(r, force = true)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Re-assert foreground state on every start request (required after startForegroundService).
        startInForeground(lastText)
        if (intent?.getStringExtra(EXTRA_REASON) == REASON_BOOT) {
            scope.launch { withEventWakeLock { events.record(BatteryEventType.BOOT, sampler.read(), power.isInteractive) } }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        PdLog.i("monitor_stop")
        running.value = false
        runCatching { unregisterReceiver(stateReceiver) }
        unregisterBatteryReceiver()
        samplingJob?.cancel()
        releaseChargeWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    // ---- event handlers ----

    private fun onPowerConnected() = scope.launch {
        withEventWakeLock {
            var r = sampler.read()
            if (!r.isPlugged) { // sticky intent can lag the broadcast by a moment
                delay(700)
                r = sampler.read()
            }
            events.record(BatteryEventType.POWER_CONNECTED, r, power.isInteractive, charging = true)
            val session = engine.onPowerConnected(r)
            currentSessionId = session.id
            registerBatteryReceiver()
            if (settings.current.askTagOnPlug && session.chargerProfileId == null && session.flapCount == 0) {
                notifications.postTagPrompt(session.id, session.plugType, charging.recentProfiles(3))
            }
            startSampling("connected")
        }
    }

    private fun onPowerDisconnected() = scope.launch {
        withEventWakeLock {
            samplingJob?.cancel()
            handleUnplug(sampler.read())
        }
    }

    private fun recordScreen(on: Boolean) = scope.launch {
        withEventWakeLock {
            val r = sampler.read(learn = false)
            events.record(if (on) BatteryEventType.SCREEN_ON else BatteryEventType.SCREEN_OFF, r, screenOn = on)
        }
    }

    private suspend fun handleUnplug(r: BatteryReading) {
        val closed = engine.onPowerDisconnected(r)
        if (closed != null) {
            events.record(BatteryEventType.POWER_DISCONNECTED, r, power.isInteractive, charging = false)
            notifications.cancelTagPrompt(closed.id)
        }
        currentSessionId = null
        unregisterBatteryReceiver()
        releaseChargeWakeLock()
        updateNotification(r, force = true)
    }

    // ---- sampling loop (only while charging) ----

    /** Synchronized: the battery receiver (main thread) and plug handler (worker thread) can race here. */
    @Synchronized
    private fun startSampling(reason: String) {
        if (samplingJob?.isActive == true) return
        samplingJob = scope.launch {
            PdLog.i("sampling_start", "reason" to reason)
            try {
                while (isActive) {
                    acquireChargeWakeLock(60_000)
                    val r = sampler.read()
                    if (!r.isPlugged) {
                        handleUnplug(r)
                        break
                    }
                    val directive = engine.onSample(r, power.isInteractive)
                    PdLog.d("sample", "level" to r.levelPct, "status" to r.status, "w" to r.watts, "ma" to r.currentMa, "t" to r.tempC)
                    checkHeat(r)
                    when (directive) {
                        is SamplingDirective.Continue -> {
                            updateNotification(r, force = false)
                            acquireChargeWakeLock(directive.intervalMs + 15_000)
                            delay(directive.intervalMs)
                        }
                        SamplingDirective.Pause -> {
                            PdLog.i("sampling_pause", "level" to r.levelPct, "status" to r.status)
                            updateNotification(r, force = true)
                            break
                        }
                        SamplingDirective.Stop -> break
                    }
                }
            } finally {
                releaseChargeWakeLock()
            }
        }
    }

    private fun checkHeat(r: BatteryReading) {
        val s = settings.current
        val t = r.tempC ?: return
        val sid = currentSessionId ?: return
        if (s.heatAlerts && t >= s.heatAlertC && heatAlertedSessions.add(sid)) {
            notifications.postHeatAlert(t)
            PdLog.i("heat_alert", "temp" to t, "session" to sid)
        }
    }

    // ---- notification ----

    private var lastText = "Idle · uses no battery while unplugged"

    private fun updateNotification(r: BatteryReading, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotificationAt < NOTIFICATION_MIN_INTERVAL_MS) return
        lastNotificationAt = now
        lastText = when {
            !r.isPlugged -> "Idle · uses no battery while unplugged"
            r.status == ChargeStatus.CHARGING -> buildString {
                append("Charging · ${r.levelPct}%")
                r.watts?.let { append(String.format(Locale.US, " · %.1f W", it)) }
                r.tempC?.let { append(String.format(Locale.US, " · %.1f °C", it)) }
            }
            r.status == ChargeStatus.FULL || r.levelPct >= 100 -> "Plugged in · fully charged"
            else -> "Plugged in · charging paused at ${r.levelPct}%"
        }
        notifications.updateMonitor(lastText)
    }

    private fun startInForeground(text: String): Boolean = try {
        val n = notifications.monitorNotification(text)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(MonitorNotifications.ID_MONITOR, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(MonitorNotifications.ID_MONITOR, n)
        }
        true
    } catch (e: Exception) {
        PdLog.w("monitor_fg_failed", "error" to e.javaClass.simpleName, "msg" to e.message)
        stopSelf()
        false
    }

    // ---- receivers & wake locks ----

    private fun registerBatteryReceiver() {
        if (batteryReceiverRegistered) return
        batteryReceiverRegistered = true
        ContextCompat.registerReceiver(
            this, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        PdLog.i("battery_receiver", "registered" to true)
    }

    private fun unregisterBatteryReceiver() {
        if (!batteryReceiverRegistered) return
        batteryReceiverRegistered = false
        runCatching { unregisterReceiver(batteryReceiver) }
        PdLog.i("battery_receiver", "registered" to false)
    }

    @Synchronized
    private fun acquireChargeWakeLock(timeoutMs: Long) {
        val wl = chargeWakeLock ?: power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKELOCK_CHARGING)
            .apply { setReferenceCounted(false) }
            .also { chargeWakeLock = it }
        val wasHeld = wl.isHeld
        wl.acquire(timeoutMs)
        if (!wasHeld) PdLog.i("wakelock", "held" to true)
    }

    @Synchronized
    private fun releaseChargeWakeLock() {
        val wl = chargeWakeLock ?: return
        if (wl.isHeld) {
            wl.release()
            PdLog.i("wakelock", "held" to false)
        }
    }

    /** Short, bounded wake lock so a DB write triggered by a broadcast can finish before the CPU sleeps. */
    private suspend fun withEventWakeLock(block: suspend () -> Unit) {
        val wl = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKELOCK_EVENT)
        wl.acquire(5_000)
        try {
            block()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            PdLog.w("monitor_error", "error" to e.javaClass.simpleName, "msg" to e.message)
        } finally {
            if (wl.isHeld) wl.release()
        }
    }

    companion object {
        const val EXTRA_REASON = "reason"
        const val REASON_APP = "app"
        const val REASON_BOOT = "boot"
        const val REASON_UPDATED = "updated"
        const val WAKELOCK_CHARGING = "PhoneDoctor:charging"
        const val WAKELOCK_EVENT = "PhoneDoctor:event"
        private const val NOTIFICATION_MIN_INTERVAL_MS = 30_000L

        private val running = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = running.asStateFlow()

        fun start(context: Context, reason: String) {
            val intent = Intent(context, ChargingMonitorService::class.java).putExtra(EXTRA_REASON, reason)
            try {
                ContextCompat.startForegroundService(context, intent)
                PdLog.i("monitor_start_request", "reason" to reason)
            } catch (e: Exception) {
                // e.g. ForegroundServiceStartNotAllowedException when started from the background
                PdLog.w("monitor_start_failed", "reason" to reason, "error" to e.javaClass.simpleName)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ChargingMonitorService::class.java))
        }
    }
}
