package com.metrolist.shared.ui.theme

// Five groups of AudioSpectrumMeter's 18 bands, from 45 Hz to 15 kHz.
internal class OrbitPulse {
    private val edges = intArrayOf(0, 4, 7, 11, 14, 18)
    private val previous = FloatArray(5)
    private var envelope = 0f
    private var lastHit = 3

    fun sample(levels: FloatArray): FloatArray {
        val values = FloatArray(8)
        var attack = 0f
        for (i in previous.indices) {
            var peak = 0f
            for (j in edges[i] until edges[i + 1]) peak = maxOf(peak, levels[j])
            values[i] = (peak * 1.45f).coerceIn(0f, 1f)
            val rise = peak - previous[i]
            attack += maxOf(0f, rise) * when (i) {
                0 -> 3f
                1 -> 1.2f
                else -> .55f
            }
            previous[i] = peak
        }
        // Ignore adjacent frames from the same transient (~120 ms).
        envelope *= .73f
        if (++lastHit >= 3 && attack > .12f) {
            envelope = minOf(1f, attack * 1.8f)
            lastHit = 0
            values[7] = envelope
        }
        values[5] = envelope
        values[6] = minOf(1f, values[0] * .34f + envelope * .8f)
        return values
    }
}
