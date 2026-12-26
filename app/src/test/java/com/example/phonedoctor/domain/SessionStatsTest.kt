package com.example.phonedoctor.domain

import com.example.phonedoctor.domain.battery.SessionStats
import com.example.phonedoctor.domain.model.ChargeStatus
import com.example.phonedoctor.domain.model.SamplePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SessionStatsTest {
    private fun p(sec: Long, level: Int, watts: Double?, temp: Double? = 30.0, status: ChargeStatus = ChargeStatus.CHARGING) =
        SamplePoint(sec * 1000, level, status, watts, watts?.times(250), temp)

    @Test fun timeWeightedMeanIgnoresGaps() {
        val pts = listOf(p(0, 20, 10.0), p(60, 21, 10.0), p(120, 22, 20.0), p(10_000, 60, 1000.0))
        // 0–60 s avg 10, 60–120 s avg 15, the 10 000 s gap is ignored.
        assertEquals(12.5, SessionStats.timeWeightedMean(pts) { it.watts }!!, 1e-9)
    }

    @Test fun typicalWattsOnlyUsesTwentyToSixtyPercent() {
        val pts = listOf(p(0, 10, 30.0), p(30, 15, 30.0), p(60, 20, 20.0), p(90, 40, 20.0), p(120, 60, 20.0), p(150, 80, 5.0))
        val s = SessionStats.compute(pts, 10, null, 80, null)
        assertEquals(20.0, s.typicalWatts!!, 1e-9)
        assertEquals(30.0, s.peakWatts!!, 1e-9)
    }

    @Test fun throttleEventDetectedOnSuddenDropBelowEightyPercent() {
        val pts = listOf(p(0, 30, 25.0), p(30, 32, 25.0), p(60, 34, 12.0), p(90, 35, 12.0), p(120, 37, 24.0))
        val markers = SessionStats.throttleMarkers(pts)
        assertEquals(listOf(60_000L), markers)
    }

    @Test fun taperNearFullIsNotThrottling() {
        val pts = listOf(p(0, 78, 20.0), p(30, 82, 20.0), p(60, 85, 8.0), p(90, 90, 5.0))
        assertEquals(0, SessionStats.throttleMarkers(pts).size)
    }

    @Test fun capacityEstimateNeedsTwentyPoints() {
        assertNull(SessionStats.capacityEstimate(40, 2_000_000, 55, 2_750_000))
        // 2 500 mAh added over 50 % → 5 000 mAh full
        assertEquals(5000.0, SessionStats.capacityEstimate(30, 1_500_000, 80, 4_000_000)!!, 1e-6)
    }

    @Test fun capacityEstimateRejectsNonsense() {
        assertNull(SessionStats.capacityEstimate(20, 1_000_000, 80, 900_000))
        assertNull(SessionStats.capacityEstimate(20, 1_000, 80, 2_000))
        assertNull(SessionStats.capacityEstimate(20, null, 80, 2_000_000))
    }

    @Test fun percentPerHour() {
        val pts = listOf(p(0, 20, 10.0), p(1800, 50, 10.0))
        assertEquals(60.0, SessionStats.pctPerHour(pts, 20)!!, 1e-9)
        assertNull(SessionStats.pctPerHour(listOf(p(0, 20, 10.0), p(60, 21, 10.0)), 20))
    }

    @Test fun dischargingSamplesDoNotCountAsPeak() {
        val pts = listOf(p(0, 50, -3.0, status = ChargeStatus.DISCHARGING), p(30, 50, 9.0), p(60, 51, 8.0))
        val s = SessionStats.compute(pts, 50, null, 51, null)
        assertEquals(9.0, s.peakWatts!!, 1e-9)
        assertNotNull(s.peakTempC)
    }
}
