package com.example.phonedoctor.domain

import com.example.phonedoctor.domain.battery.CurrentNormalizer
import com.example.phonedoctor.domain.battery.CurrentNormalizer.Calibration
import com.example.phonedoctor.domain.battery.CurrentSign
import com.example.phonedoctor.domain.battery.CurrentUnit
import com.example.phonedoctor.domain.model.ChargeStatus
import com.example.phonedoctor.domain.model.PlugType
import com.example.phonedoctor.domain.model.RawBatteryState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CurrentNormalizerTest {
    private fun raw(
        current: Int?, status: ChargeStatus = ChargeStatus.CHARGING, plug: PlugType = PlugType.AC, level: Int = 50,
        voltage: Int? = 4000, counter: Int? = 2_500_000, temp: Int? = 300,
    ) = RawBatteryState(0, level, status, plug, voltage, current, counter, temp, null, null, "Good", "Li-ion")

    private fun learnAll(vararg r: RawBatteryState): Calibration = r.fold(Calibration()) { c, x -> CurrentNormalizer.learn(c, x) }

    @Test fun microampsAreDetectedAndConverted() {
        val cal = learnAll(*Array(8) { raw(1_800_000) })
        assertEquals(CurrentUnit.MICROAMPS, cal.decidedUnit)
        val r = CurrentNormalizer.normalize(raw(1_800_000), CurrentNormalizer.effectiveUnit(cal, CurrentUnit.AUTO), false)
        assertEquals(1800.0, r.currentMa!!, 0.001)
        assertEquals(7.2, r.watts!!, 0.001)
    }

    @Test fun milliampsAreDetected() {
        val cal = learnAll(*Array(8) { raw(1800) })
        assertEquals(CurrentUnit.MILLIAMPS, cal.decidedUnit)
        val r = CurrentNormalizer.normalize(raw(1800), CurrentNormalizer.effectiveUnit(cal, CurrentUnit.AUTO), false)
        assertEquals(1800.0, r.currentMa!!, 0.001)
    }

    @Test fun nearlyFullChargingSamplesDoNotDecideUnits() {
        // Trickle current near 100 % is tiny in µA and would be misread as mA.
        val cal = learnAll(*Array(10) { raw(15_000, level = 97) })
        assertNull(cal.decidedUnit)
    }

    @Test fun invertedSignIsLearnedFromChargingAndDischarging() {
        val charging = Array(4) { raw(-1_500_000) }
        val discharging = Array(4) { raw(400_000, status = ChargeStatus.DISCHARGING, plug = PlugType.NONE) }
        val cal = learnAll(*charging, *discharging)
        assertTrue(CurrentNormalizer.effectiveInverted(cal, CurrentSign.AUTO))
        val r = CurrentNormalizer.normalize(raw(-1_500_000), CurrentUnit.MICROAMPS, inverted = true)
        assertEquals(1500.0, r.currentMa!!, 0.001)
    }

    @Test fun normalSignStaysNormal() {
        val cal = learnAll(*Array(6) { raw(1_000_000) })
        assertFalse(CurrentNormalizer.effectiveInverted(cal, CurrentSign.AUTO))
    }

    @Test fun overridesWin() {
        val cal = learnAll(*Array(8) { raw(1_800_000) })
        assertEquals(CurrentUnit.MILLIAMPS, CurrentNormalizer.effectiveUnit(cal, CurrentUnit.MILLIAMPS))
        assertTrue(CurrentNormalizer.effectiveInverted(cal, CurrentSign.INVERTED))
        assertFalse(CurrentNormalizer.effectiveInverted(cal.copy(signDisagree = 30), CurrentSign.NORMAL))
    }

    @Test fun voltsAndMilliampHoursAreRescaled() {
        val r = CurrentNormalizer.normalize(raw(1_000_000, voltage = 4, counter = 2500), CurrentUnit.MICROAMPS, false)
        assertEquals(4000, r.voltageMv)
        assertEquals(2_500_000L, r.chargeCounterUah)
    }

    @Test fun unsupportedValuesBecomeNull() {
        val r = CurrentNormalizer.normalize(raw(null, voltage = null, counter = null, temp = 2000), CurrentUnit.MICROAMPS, false)
        assertNull(r.currentMa)
        assertNull(r.watts)
        assertNull(r.chargeCounterUah)
        assertNull(r.tempC)
    }

    @Test fun settledCalibrationStopsChanging() {
        var cal = learnAll(*Array(8) { raw(1_800_000) })
        repeat(60) { cal = CurrentNormalizer.learn(cal, raw(1_800_000)) }
        assertTrue(cal.isSettled)
        assertEquals(cal, CurrentNormalizer.learn(cal, raw(-5)))
    }
}
