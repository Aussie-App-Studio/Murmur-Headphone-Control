package com.murmur.headphonecontrol.protocol

import kotlinx.serialization.Serializable

@Serializable
enum class HeadphoneFormFactor {
    OVER_EAR,
    EARBUDS
}

data class BatteryBaseline(
    val ancHours: Double,
    val offHours: Double,
    val highDspAncHours: Double,
    val highDspOffHours: Double
) {
    val ancDrainPerHour: Double get() = 100.0 / ancHours
    val offDrainPerHour: Double get() = 100.0 / offHours
    val highDspAncDrainPerHour: Double get() = 100.0 / highDspAncHours
    val highDspOffDrainPerHour: Double get() = 100.0 / highDspOffHours
}

data class SonyDeviceProfile(
    val displayFamily: String,
    val formFactor: HeadphoneFormFactor,
    val batteryBaseline: BatteryBaseline
)

object SonyModelCatalog {
    val DEFAULT_OVER_EAR_BASELINE = BatteryBaseline(
        ancHours = 30.0,
        offHours = 40.0,
        highDspAncHours = 23.0,
        highDspOffHours = 31.0
    )

    val DEFAULT_EARBUDS_BASELINE = BatteryBaseline(
        ancHours = 8.0,
        offHours = 11.0,
        highDspAncHours = 6.0,
        highDspOffHours = 8.5
    )

    private val entries: List<Pair<List<String>, SonyDeviceProfile>> = listOf(
        // Over-ear models
        listOf("WH-1000XM6", "WH1000XM6") to SonyDeviceProfile(
            displayFamily = "WH-1000XM6",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(30.0, 40.0, 24.0, 32.0)
        ),
        listOf("WH-1000XM5", "WH1000XM5") to SonyDeviceProfile(
            displayFamily = "WH-1000XM5",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = DEFAULT_OVER_EAR_BASELINE
        ),
        listOf("WH-1000XM4", "WH1000XM4") to SonyDeviceProfile(
            displayFamily = "WH-1000XM4",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(30.0, 38.0, 22.0, 30.0)
        ),
        listOf("ULT WEAR", "WH-ULT900N", "WHULT900N") to SonyDeviceProfile(
            displayFamily = "ULT WEAR",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(30.0, 50.0, 23.0, 38.0)
        ),
        listOf("WH-CH720N", "WHCH720N") to SonyDeviceProfile(
            displayFamily = "WH-CH720N",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(35.0, 50.0, 30.0, 42.0)
        ),
        listOf("WH-CH520", "WHCH520") to SonyDeviceProfile(
            displayFamily = "WH-CH520",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(50.0, 50.0, 45.0, 45.0)
        ),
        listOf("WH-XB910N", "WHXB910N") to SonyDeviceProfile(
            displayFamily = "WH-XB910N",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(30.0, 50.0, 22.0, 36.0)
        ),
        // V1 Over-ear models
        listOf("WH-1000XM3", "WH1000XM3") to SonyDeviceProfile(
            displayFamily = "WH-1000XM3",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(30.0, 38.0, 22.0, 30.0)
        ),
        listOf("WH-1000XM2", "WH1000XM2") to SonyDeviceProfile(
            displayFamily = "WH-1000XM2",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(30.0, 40.0, 22.0, 30.0)
        ),
        listOf("MDR-1000X", "MDR1000X") to SonyDeviceProfile(
            displayFamily = "MDR-1000X",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(20.0, 22.0, 16.0, 18.0)
        ),
        listOf("WH-H900N", "WHH900N", "H.EAR ON 2") to SonyDeviceProfile(
            displayFamily = "WH-H900N",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(28.0, 34.0, 22.0, 28.0)
        ),
        listOf("WH-XB900N", "WHXB900N") to SonyDeviceProfile(
            displayFamily = "WH-XB900N",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(30.0, 35.0, 24.0, 30.0)
        ),
        // Earbuds models
        listOf("WF-1000XM5", "WF1000XM5") to SonyDeviceProfile(
            displayFamily = "WF-1000XM5",
            formFactor = HeadphoneFormFactor.EARBUDS,
            batteryBaseline = BatteryBaseline(8.0, 12.0, 6.0, 9.0)
        ),
        listOf("WF-1000XM4", "WF1000XM4") to SonyDeviceProfile(
            displayFamily = "WF-1000XM4",
            formFactor = HeadphoneFormFactor.EARBUDS,
            batteryBaseline = BatteryBaseline(8.0, 12.0, 5.5, 8.5)
        ),
        listOf("WF-1000XM3", "WF1000XM3") to SonyDeviceProfile(
            displayFamily = "WF-1000XM3",
            formFactor = HeadphoneFormFactor.EARBUDS,
            batteryBaseline = BatteryBaseline(6.0, 8.0, 5.0, 7.0)
        ),
        listOf("WI-1000XM2", "WI1000XM2", "WI-1000X", "WI1000X") to SonyDeviceProfile(
            displayFamily = "WI-1000X",
            formFactor = HeadphoneFormFactor.EARBUDS,
            batteryBaseline = BatteryBaseline(10.0, 14.0, 8.0, 11.0)
        ),
        listOf("LINKBUDS S", "WF-LS900N", "WFLS900N", "LINKBUDS FIT", "WF-LS910N", "WFLS910N") to SonyDeviceProfile(
            displayFamily = "LinkBuds S",
            formFactor = HeadphoneFormFactor.EARBUDS,
            batteryBaseline = BatteryBaseline(6.0, 9.0, 4.5, 7.0)
        ),
        listOf("WF-C700N", "WFC700N", "WF-C710N", "WFC710N") to SonyDeviceProfile(
            displayFamily = "WF-C700N",
            formFactor = HeadphoneFormFactor.EARBUDS,
            batteryBaseline = BatteryBaseline(7.5, 10.0, 6.0, 8.5)
        ),
        listOf("WF-C500", "WFC500", "WF-C510", "WFC510") to SonyDeviceProfile(
            displayFamily = "WF-C500",
            formFactor = HeadphoneFormFactor.EARBUDS,
            batteryBaseline = BatteryBaseline(10.0, 10.0, 8.5, 8.5)
        ),
        // Bose Over-Ear & Earbuds
        listOf("QC ULTRA EARBUDS", "QUIETCOMFORT ULTRA EARBUDS", "QC EARBUDS", "QUIETCOMFORT EARBUDS") to SonyDeviceProfile(
            displayFamily = "Bose QC Earbuds",
            formFactor = HeadphoneFormFactor.EARBUDS,
            batteryBaseline = BatteryBaseline(6.0, 8.0, 5.5, 7.5)
        ),
        listOf("QC ULTRA", "QUIETCOMFORT ULTRA") to SonyDeviceProfile(
            displayFamily = "Bose QC Ultra",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(24.0, 30.0, 18.0, 24.0)
        ),
        listOf("QC45", "QUIETCOMFORT 45", "QUIETCOMFORT HEADPHONES", "BOSE QC") to SonyDeviceProfile(
            displayFamily = "Bose QuietComfort",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(24.0, 28.0, 22.0, 26.0)
        ),
        listOf("QC35", "QUIETCOMFORT 35") to SonyDeviceProfile(
            displayFamily = "Bose QC35",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(20.0, 40.0, 18.0, 36.0)
        ),
        listOf("NC 700", "NC700", "NOISE CANCELLING HEADPHONES 700") to SonyDeviceProfile(
            displayFamily = "Bose NC 700",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(20.0, 24.0, 18.0, 22.0)
        ),
        // Anker Soundcore Over-Ear & Earbuds
        listOf("SPACE Q45", "SOUNDCORE Q45") to SonyDeviceProfile(
            displayFamily = "Soundcore Space Q45",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(50.0, 65.0, 35.0, 45.0)
        ),
        listOf("SPACE ONE") to SonyDeviceProfile(
            displayFamily = "Soundcore Space One",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(40.0, 55.0, 30.0, 42.0)
        ),
        listOf("LIFE Q30", "LIFE Q35", "Q30", "Q35") to SonyDeviceProfile(
            displayFamily = "Soundcore Life Q30",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(40.0, 60.0, 32.0, 48.0)
        ),
        listOf("LIBERTY 4", "SPACE A40") to SonyDeviceProfile(
            displayFamily = "Soundcore Earbuds",
            formFactor = HeadphoneFormFactor.EARBUDS,
            batteryBaseline = BatteryBaseline(8.0, 10.0, 6.0, 8.0)
        ),
        // Samsung Galaxy Buds
        listOf("GALAXY BUDS2 PRO", "BUDS2 PRO") to SonyDeviceProfile(
            displayFamily = "Galaxy Buds2 Pro",
            formFactor = HeadphoneFormFactor.EARBUDS,
            batteryBaseline = BatteryBaseline(5.0, 8.0, 4.5, 7.0)
        ),
        listOf("GALAXY BUDS2", "BUDS2") to SonyDeviceProfile(
            displayFamily = "Galaxy Buds2",
            formFactor = HeadphoneFormFactor.EARBUDS,
            batteryBaseline = BatteryBaseline(5.0, 7.5, 4.5, 7.0)
        ),
        listOf("GALAXY BUDS PRO", "BUDS PRO") to SonyDeviceProfile(
            displayFamily = "Galaxy Buds Pro",
            formFactor = HeadphoneFormFactor.EARBUDS,
            batteryBaseline = BatteryBaseline(5.0, 8.0, 4.5, 7.0)
        ),
        listOf("GALAXY BUDS FE", "BUDS FE") to SonyDeviceProfile(
            displayFamily = "Galaxy Buds FE",
            formFactor = HeadphoneFormFactor.EARBUDS,
            batteryBaseline = BatteryBaseline(6.0, 8.5, 5.5, 8.0)
        ),
        listOf("GALAXY BUDS LIVE", "BUDS LIVE") to SonyDeviceProfile(
            displayFamily = "Galaxy Buds Live",
            formFactor = HeadphoneFormFactor.EARBUDS,
            batteryBaseline = BatteryBaseline(6.0, 8.0, 5.5, 7.5)
        ),
        listOf("GALAXY BUDS+", "BUDS+") to SonyDeviceProfile(
            displayFamily = "Galaxy Buds+",
            formFactor = HeadphoneFormFactor.EARBUDS,
            batteryBaseline = BatteryBaseline(11.0, 11.0, 10.0, 10.0)
        ),
        // Apple AirPods
        listOf("AIRPODS MAX") to SonyDeviceProfile(
            displayFamily = "AirPods Max",
            formFactor = HeadphoneFormFactor.OVER_EAR,
            batteryBaseline = BatteryBaseline(20.0, 20.0, 18.0, 18.0)
        ),
        listOf("AIRPODS PRO 3", "AIRPODS PRO 2", "AIRPODS PRO") to SonyDeviceProfile(
            displayFamily = "AirPods Pro",
            formFactor = HeadphoneFormFactor.EARBUDS,
            batteryBaseline = BatteryBaseline(6.0, 7.0, 5.5, 6.5)
        ),
        listOf("AIRPODS 4", "AIRPODS 3", "AIRPODS") to SonyDeviceProfile(
            displayFamily = "AirPods",
            formFactor = HeadphoneFormFactor.EARBUDS,
            batteryBaseline = BatteryBaseline(5.0, 6.0, 4.5, 5.5)
        )
    )

    fun resolve(modelName: String, hasDualBattery: Boolean = false): SonyDeviceProfile {
        val upper = modelName.trim().uppercase()
        for ((aliases, profile) in entries) {
            if (aliases.any { upper.contains(it) }) {
                return profile
            }
        }
        val looksLikeEarbuds = hasDualBattery ||
            upper.startsWith("WF-") ||
            upper.startsWith("WF") ||
            upper.contains("LINKBUDS") ||
            upper.contains("AIRPODS") ||
            upper.contains("FREEBUDS") ||
            upper.contains("EARBUDS") ||
            upper.contains("BUDS") ||
            upper.contains("PODS") ||
            upper.contains("TWS")
        return if (looksLikeEarbuds) {
            SonyDeviceProfile(
                displayFamily = modelName.ifBlank { "Wireless Earbuds" },
                formFactor = HeadphoneFormFactor.EARBUDS,
                batteryBaseline = DEFAULT_EARBUDS_BASELINE
            )
        } else {
            SonyDeviceProfile(
                displayFamily = modelName.ifBlank { "Bluetooth Headphones" },
                formFactor = HeadphoneFormFactor.OVER_EAR,
                batteryBaseline = DEFAULT_OVER_EAR_BASELINE
            )
        }
    }
}
