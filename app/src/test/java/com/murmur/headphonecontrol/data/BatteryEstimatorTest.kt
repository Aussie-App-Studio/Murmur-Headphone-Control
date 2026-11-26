package com.murmur.headphonecontrol.data

import com.murmur.headphonecontrol.protocol.HeadphoneFormFactor
import com.murmur.headphonecontrol.protocol.SonyModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryEstimatorTest {

    @Test
    fun `age selector scales baseline drain rate`() {
        val newRate = BatteryDepletionEstimator.baselineDrainPerHour(
            ncActive = true, highPowerDsp = false, age = HeadphoneAge.NEW_UNDER_1Y
        )
        val oldRate = BatteryDepletionEstimator.baselineDrainPerHour(
            ncActive = true, highPowerDsp = false, age = HeadphoneAge.HEAVY_3Y_PLUS
        )
        assertEquals(3.33, newRate, 0.05)
        assertTrue(oldRate > newRate)
    }

    @Test
    fun `step-transition anchoring learns drain rate and completes calibration`() {
        val t0 = 1_700_000_000_000L
        val hour = 3_600_000L
        // Simulate 3 downward steps at ~5%/hr (e.g. 90 -> 85 -> 80 -> 75 over 3 hours)
        val samples = listOf(
            BatterySample(t0, 90, isCharging = false, ncActive = true, highPowerDsp = false),
            BatterySample(t0 + hour, 85, isCharging = false, ncActive = true, highPowerDsp = false),
            BatterySample(t0 + 2 * hour, 80, isCharging = false, ncActive = true, highPowerDsp = false),
            BatterySample(t0 + 3 * hour, 75, isCharging = false, ncActive = true, highPowerDsp = false)
        )

        val proj = BatteryDepletionEstimator.project(
            currentLevel = 75,
            isCharging = false,
            ncActive = true,
            highPowerDsp = false,
            age = HeadphoneAge.NEW_UNDER_1Y,
            samples = samples,
            nowMs = t0 + 3 * hour
        )

        assertTrue(proj.isCalibrated)
        assertEquals(3, proj.validTransitions)
        assertEquals(1.0f, proj.calibrationProgress, 0.01f)
        // EWMA started at 3.33 and moved toward 5.0 over 3 steps -> ~4.30%/hr
        assertTrue(proj.drainRatePerHour > 3.8 && proj.drainRatePerHour < 4.8)
        assertNotNull(proj.remainingMinutes)
    }

    @Test
    fun `charging and huge gaps reset anchor without corrupting drain rate`() {
        val t0 = 1_700_000_000_000L
        val hour = 3_600_000L
        val samples = listOf(
            BatterySample(t0, 80, isCharging = false, ncActive = true, highPowerDsp = false),
            BatterySample(t0 + hour, 95, isCharging = true, ncActive = true, highPowerDsp = false),
            BatterySample(t0 + 10 * hour, 70, isCharging = false, ncActive = true, highPowerDsp = false)
        )

        val proj = BatteryDepletionEstimator.project(
            currentLevel = 70,
            isCharging = false,
            ncActive = true,
            highPowerDsp = false,
            age = HeadphoneAge.NEW_UNDER_1Y,
            samples = samples,
            nowMs = t0 + 10 * hour
        )

        assertFalse(proj.isCalibrated)
        assertEquals(0, proj.validTransitions)
        assertEquals(3.33, proj.drainRatePerHour, 0.05)
    }

    @Test
    fun `earbuds baseline scales drain rate and accepts higher discharge rates`() {
        val wfProfile = SonyModelCatalog.resolve("WF-1000XM5", hasDualBattery = true)
        assertEquals(HeadphoneFormFactor.EARBUDS, wfProfile.formFactor)

        val baselineDrain = BatteryDepletionEstimator.baselineDrainPerHour(
            ncActive = true,
            highPowerDsp = false,
            age = HeadphoneAge.NEW_UNDER_1Y,
            baseline = wfProfile.batteryBaseline
        )
        assertEquals(12.5, baselineDrain, 0.05) // 100 / 8h

        val t0 = 1_700_000_000_000L
        val halfHour = 1_800_000L
        // Earbuds draining ~16%/hr (8% per 30min) -> must not be filtered out by over-ear cap
        val samples = listOf(
            BatterySample(t0, 90, isCharging = false, ncActive = true, highPowerDsp = false, deviceAddress = "AA:BB:CC:11:22:55"),
            BatterySample(t0 + halfHour, 82, isCharging = false, ncActive = true, highPowerDsp = false, deviceAddress = "AA:BB:CC:11:22:55"),
            BatterySample(t0 + 2 * halfHour, 74, isCharging = false, ncActive = true, highPowerDsp = false, deviceAddress = "AA:BB:CC:11:22:55"),
            BatterySample(t0 + 3 * halfHour, 66, isCharging = false, ncActive = true, highPowerDsp = false, deviceAddress = "AA:BB:CC:11:22:55")
        )

        val proj = BatteryDepletionEstimator.project(
            currentLevel = 66,
            isCharging = false,
            ncActive = true,
            highPowerDsp = false,
            age = HeadphoneAge.NEW_UNDER_1Y,
            samples = samples,
            nowMs = t0 + 3 * halfHour,
            baseline = wfProfile.batteryBaseline
        )

        assertTrue(proj.isCalibrated)
        assertEquals(3, proj.validTransitions)
        assertTrue(proj.drainRatePerHour > 13.5)
    }

    @Test
    fun `V1 WH-1000XM3 and WF-1000XM3 catalog baselines integrate with estimator`() {
        val xm3Profile = SonyModelCatalog.resolve("WH-1000XM3")
        assertEquals(HeadphoneFormFactor.OVER_EAR, xm3Profile.formFactor)
        val xm3AncDrain = BatteryDepletionEstimator.baselineDrainPerHour(
            ncActive = true,
            highPowerDsp = false,
            age = HeadphoneAge.NEW_UNDER_1Y,
            baseline = xm3Profile.batteryBaseline
        )
        assertEquals(100.0 / 30.0, xm3AncDrain, 0.05)

        val xm3OffDrain = BatteryDepletionEstimator.baselineDrainPerHour(
            ncActive = false,
            highPowerDsp = false,
            age = HeadphoneAge.NEW_UNDER_1Y,
            baseline = xm3Profile.batteryBaseline
        )
        assertEquals(100.0 / 38.0, xm3OffDrain, 0.05)

        val wf3Profile = SonyModelCatalog.resolve("WF-1000XM3", hasDualBattery = true)
        assertEquals(HeadphoneFormFactor.EARBUDS, wf3Profile.formFactor)
        val wf3AncDrain = BatteryDepletionEstimator.baselineDrainPerHour(
            ncActive = true,
            highPowerDsp = false,
            age = HeadphoneAge.NEW_UNDER_1Y,
            baseline = wf3Profile.batteryBaseline
        )
        assertEquals(100.0 / 6.0, wf3AncDrain, 0.05)

        val t0 = 1_700_000_000_000L
        val halfHour = 1_800_000L
        val wf3Samples = listOf(
            BatterySample(t0, 90, isCharging = false, ncActive = true, highPowerDsp = false, deviceAddress = "AA:BB:CC:11:22:31"),
            BatterySample(t0 + halfHour, 81, isCharging = false, ncActive = true, highPowerDsp = false, deviceAddress = "AA:BB:CC:11:22:31"),
            BatterySample(t0 + 2 * halfHour, 72, isCharging = false, ncActive = true, highPowerDsp = false, deviceAddress = "AA:BB:CC:11:22:31"),
            BatterySample(t0 + 3 * halfHour, 63, isCharging = false, ncActive = true, highPowerDsp = false, deviceAddress = "AA:BB:CC:11:22:31")
        )
        val wf3Proj = BatteryDepletionEstimator.project(
            currentLevel = 63,
            isCharging = false,
            ncActive = true,
            highPowerDsp = false,
            age = HeadphoneAge.NEW_UNDER_1Y,
            samples = wf3Samples,
            nowMs = t0 + 3 * halfHour,
            baseline = wf3Profile.batteryBaseline
        )
        assertTrue(wf3Proj.isCalibrated)
        assertEquals(3, wf3Proj.validTransitions)
        assertTrue(wf3Proj.drainRatePerHour > 16.5)
        assertNotNull(wf3Proj.remainingMinutes)
    }
}
