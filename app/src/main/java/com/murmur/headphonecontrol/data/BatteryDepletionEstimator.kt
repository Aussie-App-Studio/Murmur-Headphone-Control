package com.murmur.headphonecontrol.data

import com.murmur.headphonecontrol.protocol.BatteryBaseline
import com.murmur.headphonecontrol.protocol.SonyModelCatalog

/**
 * Mode-Aware, Step-Transition-Anchored Battery Depletion Estimator.
 *
 * - Seeds with model-specific hardware baselines from [SonyModelCatalog]
 *   scaled by [HeadphoneAge.capacityMultiplier].
 * - Anchors drain intervals strictly when battery% steps downward within a
 *   continuous non-charging listening session, updating an EWMA (alpha = 0.25).
 */
object BatteryDepletionEstimator {

    private const val EWMA_ALPHA = 0.25
    private const val MIN_STEP_MINUTES = 12.0
    private const val MAX_CONTINUOUS_GAP_MS = 6L * 60 * 60 * 1000 // 6h max gap for one session
    private const val CALIBRATION_TARGET_TRANSITIONS = 3

    fun baselineDrainPerHour(
        ncActive: Boolean,
        highPowerDsp: Boolean,
        age: HeadphoneAge,
        baseline: BatteryBaseline = SonyModelCatalog.DEFAULT_OVER_EAR_BASELINE
    ): Double {
        val baseNewCell = when {
            ncActive && highPowerDsp -> baseline.highDspAncDrainPerHour
            ncActive && !highPowerDsp -> baseline.ancDrainPerHour
            !ncActive && highPowerDsp -> baseline.highDspOffDrainPerHour
            else -> baseline.offDrainPerHour
        }
        return baseNewCell / age.capacityMultiplier
    }

    fun project(
        currentLevel: Int?,
        isCharging: Boolean,
        ncActive: Boolean,
        highPowerDsp: Boolean,
        age: HeadphoneAge,
        samples: List<BatterySample>,
        nowMs: Long,
        baseline: BatteryBaseline = SonyModelCatalog.DEFAULT_OVER_EAR_BASELINE
    ): BatteryProjection {
        val buckets = mutableMapOf<Pair<Boolean, Boolean>, Double>()
        var validTransitions = 0
        val maxSaneDrain = maxOf(14.0, (baseline.highDspAncDrainPerHour / age.capacityMultiplier) * 2.5)

        if (samples.size >= 2) {
            var anchor = samples.first()
            for (i in 1 until samples.size) {
                val curr = samples[i]
                val gapMs = curr.timestampMs - samples[i - 1].timestampMs

                // Reset anchor on charging, battery increase, or long disconnected gap
                if (curr.isCharging || anchor.isCharging || curr.level > anchor.level || gapMs > MAX_CONTINUOUS_GAP_MS || gapMs < 0) {
                    anchor = curr
                    continue
                }

                // Commit segment when battery% steps downward
                if (curr.level < anchor.level) {
                    val elapsedMinutes = (curr.timestampMs - anchor.timestampMs) / 60_000.0
                    if (elapsedMinutes >= MIN_STEP_MINUTES) {
                        val elapsedHours = elapsedMinutes / 60.0
                        val rate = (anchor.level - curr.level) / elapsedHours
                        if (rate in 0.5..maxSaneDrain) {
                            val key = anchor.ncActive to anchor.highPowerDsp
                            val prior = buckets[key] ?: baselineDrainPerHour(anchor.ncActive, anchor.highPowerDsp, age, baseline)
                            buckets[key] = EWMA_ALPHA * rate + (1.0 - EWMA_ALPHA) * prior
                            validTransitions++
                        }
                    }
                    anchor = curr
                }
            }
        }

        val activeKey = ncActive to highPowerDsp
        val activeDrain = buckets[activeKey] ?: baselineDrainPerHour(ncActive, highPowerDsp, age, baseline)
        val isCalibrated = validTransitions >= CALIBRATION_TARGET_TRANSITIONS
        val progress = (validTransitions.toFloat() / CALIBRATION_TARGET_TRANSITIONS.toFloat()).coerceIn(0f, 1f)

        if (currentLevel == null || isCharging || currentLevel <= 0) {
            return BatteryProjection(
                remainingMinutes = null,
                estimatedEmptyAtMs = null,
                drainRatePerHour = activeDrain,
                isCalibrated = isCalibrated,
                validTransitions = validTransitions,
                calibrationProgress = progress
            )
        }

        val remainingHours = currentLevel.toDouble() / activeDrain
        val remainingMinutes = (remainingHours * 60.0).toInt().coerceAtLeast(1)
        val emptyAt = nowMs + remainingMinutes * 60_000L

        return BatteryProjection(
            remainingMinutes = remainingMinutes,
            estimatedEmptyAtMs = emptyAt,
            drainRatePerHour = activeDrain,
            isCalibrated = isCalibrated,
            validTransitions = validTransitions,
            calibrationProgress = progress
        )
    }
}
