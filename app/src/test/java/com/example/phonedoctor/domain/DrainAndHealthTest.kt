package com.example.phonedoctor.domain

import com.example.phonedoctor.domain.battery.CapacityTrend
import com.example.phonedoctor.domain.battery.ChargerComparison
import com.example.phonedoctor.domain.battery.DrainCalculator
import com.example.phonedoctor.domain.battery.SessionFacts
import com.example.phonedoctor.domain.checks.CheckStatus
import com.example.phonedoctor.domain.checks.CheckType
import com.example.phonedoctor.domain.health.HealthInputs
import com.example.phonedoctor.domain.health.HealthScoreCalculator
import com.example.phonedoctor.domain.model.BatteryEventType
import com.example.phonedoctor.domain.model.PlugType
import com.example.phonedoctor.domain.model.PowerEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class DrainAndHealthTest {
    private val utc = ZoneOffset.UTC
    private fun at(h: Int, m: Int = 0, day: Int = 1) = LocalDateTime.of(2026, 1, day, h, m).toInstant(utc).toEpochMilli()
    private fun ev(t: Long, level: Int, screenOn: Boolean, charging: Boolean = false, counter: Long? = null) =
        PowerEvent(t, if (screenOn) BatteryEventType.SCREEN_ON else BatteryEventType.SCREEN_OFF, level, counter, charging, screenOn)

    @Test fun screenOnAndOffRatesAreSeparated() {
        val events = listOf(
            ev(at(10), 80, true),
            ev(at(11), 72, false), // 1 h screen on: -8 %
            ev(at(13), 70, true), // 2 h screen off: -2 %
            ev(at(14), 63, false), // 1 h on: -7 %
        )
        val d = DrainCalculator.compute(events, utc)
        assertEquals(7.5, d.screenOnPctPerHour!!, 1e-9)
        assertEquals(1.0, d.screenOffPctPerHour!!, 1e-9)
        assertNull(d.overnightPctPerHour)
    }

    @Test fun chargingSegmentsAreExcluded() {
        val events = listOf(ev(at(10), 50, true), ev(at(11), 80, true, charging = true), ev(at(12), 79, false))
        val d = DrainCalculator.compute(events, utc)
        assertNull(d.screenOnPctPerHour)
    }

    @Test fun overnightIsDetected() {
        val events = listOf(ev(at(23), 60, false, counter = 3_000_000), ev(at(7, day = 2), 56, true, counter = 2_800_000))
        val d = DrainCalculator.compute(events, utc)
        assertEquals(0.5, d.overnightPctPerHour!!, 1e-9)
        assertEquals(25.0, d.screenOffMa!!, 1e-9) // 200 mAh over 8 h
    }

    @Test fun tooLittleDataGivesNull() {
        val d = DrainCalculator.compute(listOf(ev(at(10), 50, true), ev(at(10, 10), 49, false)), utc)
        assertNull(d.screenOnPctPerHour)
    }

    @Test fun healthScoreRenormalisesMissingComponents() {
        val onlyChecks = HealthScoreCalculator.compute(
            HealthInputs(null, emptyList(), null, null, mapOf(CheckType.SPEAKERS to CheckStatus.PASS, CheckType.TOUCH to CheckStatus.WARN)),
        )
        assertEquals(80, onlyChecks.score)
        assertEquals("Good", onlyChecks.grade)
        val none = HealthScoreCalculator.compute(HealthInputs(null, emptyList(), null, null, emptyMap()))
        assertNull(none.score)
    }

    @Test fun healthComponentsMapLinearly() {
        assertEquals(50, HealthScoreCalculator.capacity(0.80).score)
        assertEquals(100, HealthScoreCalculator.capacity(1.05).score)
        assertEquals(0, HealthScoreCalculator.capacity(0.5).score)
        assertEquals(100, HealthScoreCalculator.heat(listOf(33.0, 34.0)).score)
        assertEquals(50, HealthScoreCalculator.standby(1.75).score)
        assertEquals(0, HealthScoreCalculator.resistance(600.0).score)
    }

    @Test fun dailySnapshotDoesNotAffectChecksScore() {
        val c = HealthScoreCalculator.checks(mapOf(CheckType.DAILY_SNAPSHOT to CheckStatus.FAIL))
        assertNull(c.score)
    }

    @Test fun capacityTrendUsesMedianAndDesign() {
        val s = CapacityTrend.summarize(listOf(4800.0, 4700.0, 3000.0, 4750.0, 4650.0), 5000)
        assertEquals(4700.0, s.currentMah!!, 1e-9)
        assertEquals(0.94, s.ratio!!, 1e-9)
        val noDesign = CapacityTrend.summarize(listOf(5000.0, 4500.0), null)
        assertTrue(noDesign.ratio!! <= 1.0)
    }

    @Test fun chargerComparisonGroupsByProfileThenPlug() {
        val facts = listOf(
            SessionFacts(1, PlugType.AC, 1, 20.0, 18.0, 25.0, 50.0, 36.0),
            SessionFacts(1, PlugType.AC, 2, 22.0, 19.0, 26.0, 52.0, 37.0),
            SessionFacts(null, PlugType.USB, 3, null, 4.0, 5.0, 10.0, 30.0),
        )
        val stats = ChargerComparison.compute(facts)
        assertEquals(2, stats.size)
        assertEquals("p:1", stats[0].key)
        assertEquals(21.0, stats[0].typicalWatts!!, 1e-9)
        assertEquals(4.0, stats[1].typicalWatts!!, 1e-9) // falls back to avg watts
    }
}
