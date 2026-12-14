package com.example.domain.analyzer

import com.example.domain.model.NearbyWifiAp
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiSignalQuality
import kotlin.math.abs

data class BandChannelAnalysis(
    val band: WifiBand,
    val isSupported: Boolean,
    val accessPoints: List<NearbyWifiAp>,
    val channelsToPlot: List<Int>,
    val networksPerChannel: Map<Int, Int>,
    val strongCompetingSignals: List<NearbyWifiAp>,
    val estimatedOverlapCount: Int,
    val estimatedOverlapNotes: List<String>,
    val suggestedChannel: Int?,
    val suggestionReason: String,
    val disclaimer: String,
)

object WifiChannelAnalyzer {

    private val standard24NonOverlapping = listOf(1, 6, 11)
    private val standard5GhzNonDfs = listOf(36, 40, 44, 48, 149, 153, 157, 161, 165)
    private val standard6GhzPsc = listOf(5, 21, 37, 53, 69, 85, 101)

    fun classifySignalQuality(rssiDbm: Int?): WifiSignalQuality = when {
        rssiDbm == null -> WifiSignalQuality.UNAVAILABLE
        rssiDbm >= -55 -> WifiSignalQuality.EXCELLENT
        rssiDbm >= -67 -> WifiSignalQuality.GOOD
        rssiDbm >= -78 -> WifiSignalQuality.FAIR
        else -> WifiSignalQuality.WEAK
    }

    fun analyzeBand(
        band: WifiBand,
        allAccessPoints: List<NearbyWifiAp>,
        is6GHzSupported: Boolean,
        connectedBssid: String? = null,
    ): BandChannelAnalysis {
        val bandAps = allAccessPoints
            .filter { it.band == band }
            .sortedByDescending { it.rssiDbm }

        if (band == WifiBand.BAND_6_GHZ && !is6GHzSupported && bandAps.isEmpty()) {
            return BandChannelAnalysis(
                band = band,
                isSupported = false,
                accessPoints = emptyList(),
                channelsToPlot = emptyList(),
                networksPerChannel = emptyMap(),
                strongCompetingSignals = emptyList(),
                estimatedOverlapCount = 0,
                estimatedOverlapNotes = emptyList(),
                suggestedChannel = null,
                suggestionReason = "6 GHz Wi-Fi is not supported by this device hardware or Android API.",
                disclaimer = "Only bands supported by your device and returned by Android Wi-Fi scan APIs are analyzed.",
            )
        }

        val networksPerChannel = bandAps
            .mapNotNull { it.channel }
            .groupingBy { it }
            .eachCount()
            .toSortedMap()

        val channelsToPlot = when (band) {
            WifiBand.BAND_2_4_GHZ -> (1..14).toList()
            WifiBand.BAND_5_GHZ, WifiBand.BAND_6_GHZ -> networksPerChannel.keys.toList()
            WifiBand.UNKNOWN -> emptyList()
        }

        val strongCompeting = bandAps.filter { ap ->
            ap.rssiDbm >= -65 &&
                (connectedBssid.isNullOrBlank() || !ap.bssid.equals(connectedBssid, ignoreCase = true))
        }

        val (overlapCount, overlapNotes) = computeEstimatedOverlaps(band, bandAps)
        val (suggestedChannel, suggestionReason) = computeSuggestedChannel(band, bandAps)

        return BandChannelAnalysis(
            band = band,
            isSupported = true,
            accessPoints = bandAps,
            channelsToPlot = channelsToPlot,
            networksPerChannel = networksPerChannel,
            strongCompetingSignals = strongCompeting,
            estimatedOverlapCount = overlapCount,
            estimatedOverlapNotes = overlapNotes,
            suggestedChannel = suggestedChannel,
            suggestionReason = suggestionReason,
            disclaimer = "Estimated Channel Overlap is inferred solely from detected AP center frequencies and reported channel widths. ISP Radar does not measure airtime utilization, cannot change router channels automatically, and does not guarantee speed improvements.",
        )
    }

    private fun computeEstimatedOverlaps(
        band: WifiBand,
        bandAps: List<NearbyWifiAp>,
    ): Pair<Int, List<String>> {
        if (bandAps.size < 2) return 0 to emptyList()

        val overlappingApIndices = mutableSetOf<Int>()
        val notes = mutableListOf<String>()

        for (i in bandAps.indices) {
            for (j in i + 1 until bandAps.size) {
                val a = bandAps[i]
                val b = bandAps[j]
                if (apsOverlap(band, a, b)) {
                    overlappingApIndices += i
                    overlappingApIndices += j
                    if (notes.size < 5) {
                        val chA = a.channel?.toString() ?: "${a.frequencyMhz} MHz"
                        val chB = b.channel?.toString() ?: "${b.frequencyMhz} MHz"
                        notes += "${a.ssid} (Ch $chA) ↔ ${b.ssid} (Ch $chB)"
                    }
                }
            }
        }
        return overlappingApIndices.size to notes
    }

    private fun apsOverlap(band: WifiBand, a: NearbyWifiAp, b: NearbyWifiAp): Boolean {
        val halfA = (a.channelWidthMhz ?: 20) / 2.0
        val halfB = (b.channelWidthMhz ?: 20) / 2.0
        return when (band) {
            WifiBand.BAND_2_4_GHZ -> {
                // Nominal 2.4 GHz DSSS/OFDM 20-22 MHz channels overlap when center separation < (halfA + halfB)
                abs(a.frequencyMhz - b.frequencyMhz) < (halfA + halfB).coerceAtLeast(22.0)
            }
            WifiBand.BAND_5_GHZ, WifiBand.BAND_6_GHZ -> {
                abs(a.frequencyMhz - b.frequencyMhz) < (halfA + halfB)
            }
            WifiBand.UNKNOWN -> false
        }
    }

    private fun computeSuggestedChannel(
        band: WifiBand,
        bandAps: List<NearbyWifiAp>,
    ): Pair<Int?, String> {
        if (bandAps.isEmpty()) {
            return null to "No ${band.label} networks detected yet. Scan nearby Wi-Fi networks first before computing a channel suggestion."
        }

        val candidates: List<Int> = when (band) {
            WifiBand.BAND_2_4_GHZ -> standard24NonOverlapping
            WifiBand.BAND_5_GHZ -> (standard5GhzNonDfs + bandAps.mapNotNull { it.channel }).distinct().sorted()
            WifiBand.BAND_6_GHZ -> (standard6GhzPsc + bandAps.mapNotNull { it.channel }).distinct().sorted()
            WifiBand.UNKNOWN -> emptyList()
        }
        if (candidates.isEmpty()) {
            return null to "Insufficient channel data to suggest a ${band.label} channel."
        }

        var bestChannel = candidates.first()
        var bestScore = Double.MAX_VALUE

        for (candidateCh in candidates) {
            val candFreq = channelToCenterFrequencyMhz(band, candidateCh) ?: continue
            var score = 0.0
            for (ap in bandAps) {
                val halfWidth = (ap.channelWidthMhz ?: 20) / 2.0
                val separation = abs(ap.frequencyMhz - candFreq).toDouble()
                val overlapSpan = if (band == WifiBand.BAND_2_4_GHZ) {
                    (halfWidth + 11.0).coerceAtLeast(22.0)
                } else {
                    halfWidth + 10.0
                }
                if (separation < overlapSpan) {
                    val weight = ((ap.rssiDbm + 100).coerceAtLeast(5)).toDouble()
                    val proximityFactor = 1.0 - (separation / overlapSpan) * 0.5
                    score += weight * proximityFactor
                }
            }
            if (score < bestScore) {
                bestScore = score
                bestChannel = candidateCh
            }
        }

        val reason = if (bestScore == 0.0) {
            "Suggested Channel — Based on Nearby Scan Results: Channel $bestChannel currently shows zero competing APs in the scan."
        } else {
            "Suggested Channel — Based on Nearby Scan Results: Channel $bestChannel shows the lowest estimated overlap score among candidate ${band.label} channels."
        }
        return bestChannel to reason
    }

    private fun channelToCenterFrequencyMhz(band: WifiBand, channel: Int): Int? = when (band) {
        WifiBand.BAND_2_4_GHZ -> when (channel) {
            in 1..13 -> 2407 + channel * 5
            14 -> 2484
            else -> null
        }
        WifiBand.BAND_5_GHZ -> if (channel in 32..177) 5000 + channel * 5 else null
        WifiBand.BAND_6_GHZ -> if (channel in 1..233) 5950 + channel * 5 else null
        WifiBand.UNKNOWN -> null
    }
}
