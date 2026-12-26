package com.example.phonedoctor.engine

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.phonedoctor.data.local.PhoneDoctorDatabase
import com.example.phonedoctor.data.repository.ChargingRepository
import com.example.phonedoctor.data.settings.EngineStateStore
import com.example.phonedoctor.data.settings.SettingsRepository
import com.example.phonedoctor.diagnostics.battery.ReconcileResult
import com.example.phonedoctor.diagnostics.battery.SamplingDirective
import com.example.phonedoctor.diagnostics.battery.SessionEngine
import com.example.phonedoctor.domain.model.BatteryReading
import com.example.phonedoctor.domain.model.ChargeStatus
import com.example.phonedoctor.domain.model.PlugType
import com.example.phonedoctor.domain.model.SessionEndReason
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Session state machine against a real (in-memory) Room database. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class SessionEngineTest {
    private lateinit var db: PhoneDoctorDatabase
    private lateinit var repo: ChargingRepository
    private lateinit var store: EngineStateStore
    private lateinit var engine: SessionEngine

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("engine", 0).edit().clear().commit()
        ctx.getSharedPreferences("settings", 0).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(ctx, PhoneDoctorDatabase::class.java).allowMainThreadQueries().build()
        repo = ChargingRepository(db) { 0L }
        store = EngineStateStore(ctx)
        engine = SessionEngine(repo, store, SettingsRepository(ctx))
    }

    @After fun tearDown() = db.close()

    private fun r(
        t: Long, level: Int, plug: PlugType = PlugType.AC, status: ChargeStatus = ChargeStatus.CHARGING,
        ma: Double? = 2000.0, counter: Long? = level * 50_000L, remaining: Long? = null,
    ) = BatteryReading(t * 1000, level, status, plug, 4000, ma, counter, 31.0, chargeTimeRemainingMs = remaining)

    @Test fun fullSessionLifecycle() = runBlocking {
        val s = engine.onPowerConnected(r(0, 20, remaining = 3_600_000))
        assertNotNull(s.predictedFullAt)
        val d1 = engine.onSample(r(5, 20), screenOn = true)
        assertEquals(SamplingDirective.Continue(5_000), d1)
        engine.onSample(r(700, 40), screenOn = false) // past the 10-minute fast phase
        val d2 = engine.onSample(r(1400, 60), screenOn = false)
        assertEquals(SamplingDirective.Continue(30_000), d2)
        val closed = engine.onPowerDisconnected(r(1500, 62, plug = PlugType.NONE, status = ChargeStatus.DISCHARGING))!!
        assertEquals(SessionEndReason.UNPLUGGED, closed.endReason)
        assertEquals(62, closed.endLevel)
        assertEquals(3, closed.sampleCount)
        assertEquals(8.0, closed.peakWatts!!, 1e-9)
        assertEquals(5000.0, closed.capacityEstimateMah!!, 1e-6) // counter = level * 50 000 µAh
        assertNull(repo.getOpen())
    }

    @Test fun disconnectIsIdempotent() = runBlocking {
        engine.onPowerConnected(r(0, 50))
        assertNotNull(engine.onPowerDisconnected(r(10, 50, plug = PlugType.NONE)))
        assertNull(engine.onPowerDisconnected(r(11, 50, plug = PlugType.NONE)))
    }

    @Test fun quickReplugReopensSameSession() = runBlocking {
        val s = engine.onPowerConnected(r(0, 50))
        engine.onPowerDisconnected(r(60, 51, plug = PlugType.NONE))
        val again = engine.onPowerConnected(r(70, 51))
        assertEquals(s.id, again.id)
        assertEquals(1, again.flapCount)
        val later = engine.onPowerDisconnected(r(100, 52, plug = PlugType.NONE))!!
        val fresh = engine.onPowerConnected(r(200, 52))
        assertTrue(fresh.id != later.id)
    }

    @Test fun chargingCapPausesSampling() = runBlocking {
        engine.onPowerConnected(r(0, 84))
        engine.onSample(r(5, 85, status = ChargeStatus.NOT_CHARGING), true)
        val d = engine.onSample(r(10, 85, status = ChargeStatus.NOT_CHARGING), true)
        assertEquals(SamplingDirective.Pause, d)
        assertEquals(85, repo.getOpen()!!.chargingStoppedAtLevel)
    }

    @Test fun sampleWhenUnpluggedStops() = runBlocking {
        engine.onPowerConnected(r(0, 50))
        assertEquals(SamplingDirective.Stop, engine.onSample(r(5, 50, plug = PlugType.NONE), true))
    }

    @Test fun reconcileClosesSessionWhenNowUnplugged() = runBlocking {
        engine.onPowerConnected(r(0, 30))
        engine.onSample(r(60, 35), true)
        // Process killed; later the phone is found unplugged.
        val fresh = SessionEngine(repo, store, SettingsRepository(ApplicationProvider.getApplicationContext()))
        val result = fresh.reconcile(r(5000, 33, plug = PlugType.NONE, status = ChargeStatus.DISCHARGING))
        assertEquals(ReconcileResult.Unplugged, result)
        val last = repo.getLastClosed()!!
        assertEquals(SessionEndReason.RECONCILED, last.endReason)
        assertTrue(last.approximate)
        assertEquals(35, last.endLevel)
        assertEquals(60_000L, last.endTime)
    }

    @Test fun reconcileDetectsReplugAfterLongGap() = runBlocking {
        val first = engine.onPowerConnected(r(0, 50))
        engine.onSample(r(60, 55), true)
        val result = engine.reconcile(r(60 * 60, 40)) // an hour later, lower level, plugged again
        result as ReconcileResult.Charging
        assertTrue(result.session.id != first.id)
        assertTrue(result.session.partialStart)
        assertEquals(SessionEndReason.RECONCILED, repo.getSession(first.id)!!.endReason)
    }

    @Test fun reconcileContinuesShortGap() = runBlocking {
        val first = engine.onPowerConnected(r(0, 50))
        engine.onSample(r(60, 52), true)
        val result = engine.reconcile(r(120, 53)) as ReconcileResult.Charging
        assertEquals(first.id, result.session.id)
    }

    @Test fun startingWhilePluggedOpensPartialSession() = runBlocking {
        val result = engine.reconcile(r(0, 70)) as ReconcileResult.Charging
        assertTrue(result.session.partialStart)
        assertEquals(70, result.session.startLevel)
    }
}
