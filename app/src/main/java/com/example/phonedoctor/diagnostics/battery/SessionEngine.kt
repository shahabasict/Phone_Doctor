package com.example.phonedoctor.diagnostics.battery

import com.example.phonedoctor.core.PdLog
import com.example.phonedoctor.data.local.ChargeSampleEntity
import com.example.phonedoctor.data.local.ChargingSessionEntity
import com.example.phonedoctor.data.repository.ChargingRepository
import com.example.phonedoctor.data.settings.EngineStateStore
import com.example.phonedoctor.data.settings.LastKnownSnapshot
import com.example.phonedoctor.data.settings.SettingsRepository
import com.example.phonedoctor.domain.battery.SessionStats
import com.example.phonedoctor.domain.model.BatteryReading
import com.example.phonedoctor.domain.model.ChargeStatus
import com.example.phonedoctor.domain.model.SessionEndReason
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** What the monitor should do after a sample. */
sealed interface SamplingDirective {
    data class Continue(val intervalMs: Long) : SamplingDirective

    /** Charging finished (FULL or a protection cap) but still plugged: stop sampling, keep the session open. */
    data object Pause : SamplingDirective

    /** Not plugged / no open session. */
    data object Stop : SamplingDirective
}

sealed interface ReconcileResult {
    data class Charging(val session: ChargingSessionEntity) : ReconcileResult
    data object Unplugged : ReconcileResult
}

/**
 * The charging-session state machine. Android-free apart from the repository, so it is
 * tested on the JVM (see SessionEngineTest). All public calls are serialised by a mutex.
 */
@Singleton
class SessionEngine @Inject constructor(
    private val repo: ChargingRepository,
    private val store: EngineStateStore,
    private val settings: SettingsRepository,
) {
    companion object {
        /** Replugging within this time after an unplug reopens the same session (loose cable / port). */
        const val FLAP_MERGE_MS = 15_000L
        /** Use the fast sampling interval for this long after plug-in, to catch peak power. */
        const val FAST_PHASE_MS = 10 * 60_000L
        /** A gap longer than this in an open session means we were not running for a while. */
        const val STALE_GAP_MS = 15 * 60_000L
        /** Consecutive FULL/NOT_CHARGING samples before we pause sampling. */
        const val DONE_CONFIRMATIONS = 2
        /** Android's estimate is only taken from the first samples of a session. */
        const val PREDICTION_SAMPLE_LIMIT = 12
    }

    private val mutex = Mutex()
    private var doneStreak = 0

    suspend fun onPowerConnected(r: BatteryReading, partialStart: Boolean = false): ChargingSessionEntity = mutex.withLock {
        repo.getOpen()?.let { return it }
        val last = repo.getLastClosed()
        val lastEnd = last?.endTime
        if (last != null && lastEnd != null && last.endReason == SessionEndReason.UNPLUGGED &&
            r.timestamp - lastEnd in 0..FLAP_MERGE_MS
        ) {
            val reopened = last.copy(
                endTime = null, endLevel = null, endChargeCounterUah = null, endReason = null,
                flapCount = last.flapCount + 1,
            )
            repo.updateSession(reopened)
            remember(r, reopened.id)
            PdLog.i("session_reopen", "id" to reopened.id, "flaps" to reopened.flapCount)
            return reopened
        }
        openLocked(r, partialStart)
    }

    suspend fun onSample(r: BatteryReading, screenOn: Boolean): SamplingDirective = mutex.withLock {
        if (!r.isPlugged) return SamplingDirective.Stop
        val session = repo.getOpen() ?: return SamplingDirective.Stop
        repo.insertSample(
            ChargeSampleEntity(
                sessionId = session.id,
                timestamp = r.timestamp,
                levelPct = r.levelPct,
                status = r.status,
                voltageMv = r.voltageMv,
                currentMa = r.currentMa,
                watts = r.watts,
                tempC = r.tempC,
                screenOn = screenOn,
            ),
        )
        val done = r.status == ChargeStatus.FULL || r.status == ChargeStatus.NOT_CHARGING
        doneStreak = if (done) doneStreak + 1 else 0

        var updated = session.copy(
            sampleCount = session.sampleCount + 1,
            lastSampleAt = r.timestamp,
            peakWatts = maxOfNullable(session.peakWatts, r.watts?.takeIf { r.isCharging && it > 0 }),
            peakTempC = maxOfNullable(session.peakTempC, r.tempC),
            predictedFullAt = session.predictedFullAt
                ?: r.chargeTimeRemainingMs?.takeIf { session.sampleCount < PREDICTION_SAMPLE_LIMIT }?.let { r.timestamp + it },
        )
        if (updated.reachedFullAt == null && (r.status == ChargeStatus.FULL || r.levelPct >= 100)) {
            updated = updated.copy(reachedFullAt = r.timestamp)
        }
        if (doneStreak >= DONE_CONFIRMATIONS && updated.chargingStoppedAtLevel == null) {
            updated = updated.copy(chargingStoppedAtLevel = r.levelPct)
        }
        repo.updateSession(updated)
        remember(r, session.id)

        if (doneStreak >= DONE_CONFIRMATIONS) return SamplingDirective.Pause
        val s = settings.current
        val fast = r.timestamp - session.startTime < FAST_PHASE_MS
        SamplingDirective.Continue((if (fast) s.fastSampleSec else s.slowSampleSec).coerceAtLeast(1) * 1000L)
    }

    /** Closes the open session. Idempotent: returns null when nothing was open. */
    suspend fun onPowerDisconnected(r: BatteryReading): ChargingSessionEntity? = mutex.withLock {
        val session = repo.getOpen() ?: return null
        val closed = finalizeLocked(session, r.timestamp, r.levelPct, r.chargeCounterUah, SessionEndReason.UNPLUGGED, session.approximate)
        remember(r, null)
        doneStreak = 0
        closed
    }

    /**
     * Called whenever the monitor starts. Repairs anything that happened while the process was
     * not running (OEM kill, reboot, monitor disabled) using the last sample / last known snapshot.
     */
    suspend fun reconcile(r: BatteryReading): ReconcileResult = mutex.withLock {
        val opens = repo.getAllOpen().sortedBy { it.startTime }
        opens.dropLast(1).forEach { closeApproxLocked(it) }
        val open = opens.lastOrNull()
        if (open != null) {
            val last = repo.lastSample(open.id)
            val lastSeenAt = last?.timestamp ?: open.startTime
            val lastLevel = last?.levelPct ?: open.startLevel
            val gap = r.timestamp - lastSeenAt
            when {
                !r.isPlugged -> {
                    closeApproxLocked(open)
                    remember(r, null)
                    return ReconcileResult.Unplugged
                }
                gap > STALE_GAP_MS && r.levelPct < lastLevel -> {
                    // Level dropped while we were away: it was unplugged and plugged in again.
                    closeApproxLocked(open)
                    return ReconcileResult.Charging(openLocked(r, partialStart = true))
                }
                else -> {
                    val kept = if (gap > STALE_GAP_MS) open.copy(approximate = true).also { repo.updateSession(it) } else open
                    remember(r, kept.id)
                    PdLog.i("session_resume", "id" to kept.id, "gapSec" to gap / 1000)
                    return ReconcileResult.Charging(kept)
                }
            }
        }
        if (r.isPlugged) ReconcileResult.Charging(openLocked(r, partialStart = true))
        else {
            remember(r, null)
            ReconcileResult.Unplugged
        }
    }

    // ---- internals (caller holds the mutex) ----

    private suspend fun openLocked(r: BatteryReading, partialStart: Boolean): ChargingSessionEntity {
        val s = ChargingSessionEntity(
            startTime = r.timestamp,
            startLevel = r.levelPct,
            startChargeCounterUah = r.chargeCounterUah,
            plugType = r.plugType,
            predictedFullAt = r.chargeTimeRemainingMs?.let { r.timestamp + it },
            partialStart = partialStart,
        )
        val id = repo.insertSession(s)
        doneStreak = 0
        remember(r, id)
        PdLog.i("session_open", "id" to id, "plug" to r.plugType, "level" to r.levelPct, "partial" to partialStart)
        return s.copy(id = id)
    }

    private suspend fun closeApproxLocked(open: ChargingSessionEntity) {
        val last = repo.lastSample(open.id)
        val snap = store.lastKnown?.takeIf { it.openSessionId == open.id }
        val endTime = maxOf(last?.timestamp ?: open.startTime, snap?.timestamp ?: 0L)
        val endLevel = when {
            snap != null && snap.timestamp >= (last?.timestamp ?: 0L) -> snap.levelPct
            last != null -> last.levelPct
            else -> open.startLevel
        }
        val endCounter = snap?.chargeCounterUah
        finalizeLocked(open, endTime, endLevel, endCounter, SessionEndReason.RECONCILED, approximate = true)
    }

    private suspend fun finalizeLocked(
        session: ChargingSessionEntity,
        endTime: Long,
        endLevel: Int,
        endCounter: Long?,
        reason: SessionEndReason,
        approximate: Boolean,
    ): ChargingSessionEntity {
        val points = repo.samplesFor(session.id).map { it.toPoint() }
        val sum = SessionStats.compute(points, session.startLevel, session.startChargeCounterUah, endLevel, endCounter)
        val closed = session.copy(
            endTime = endTime,
            endLevel = endLevel,
            endChargeCounterUah = endCounter,
            endReason = reason,
            approximate = approximate,
            peakWatts = sum.peakWatts ?: session.peakWatts,
            avgWatts = sum.avgWatts,
            typicalWatts = sum.typicalWatts,
            peakTempC = sum.peakTempC ?: session.peakTempC,
            avgPctPerHour = sum.avgPctPerHour,
            throttleEvents = sum.throttleEvents,
            capacityEstimateMah = sum.capacityEstimateMah,
        )
        repo.updateSession(closed)
        PdLog.i(
            "session_close", "id" to closed.id, "reason" to reason, "gained" to closed.levelGained,
            "samples" to closed.sampleCount, "peakW" to closed.peakWatts, "approx" to approximate,
        )
        return closed
    }

    private fun remember(r: BatteryReading, openSessionId: Long?) {
        store.lastKnown = LastKnownSnapshot(r.timestamp, r.levelPct, r.isPlugged, r.chargeCounterUah, openSessionId)
    }

    private fun maxOfNullable(a: Double?, b: Double?): Double? = when {
        a == null -> b
        b == null -> a
        else -> maxOf(a, b)
    }
}
