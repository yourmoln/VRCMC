package com.vrcmc.app

import kotlin.math.PI
import kotlin.math.cos

/**
 * A weak vowel may be below the broadband noise floor while several harmonics
 * are still clear. Check for those bands only inside an existing utterance.
 * All analysis uses scratch buffers. The original PCM goes straight to ASR.
 */
internal class VoiceTailDetector(sampleRate: Int, samples: Int) {
    private val size = 1 shl (Int.SIZE_BITS - (samples - 1).countLeadingZeroBits())
    private val real = DoubleArray(size)
    private val imaginary = DoubleArray(size)
    private val window = DoubleArray(samples) { 0.5 - 0.5 * cos(2 * PI * it / (samples - 1)) }
    private val firstBin = (180 * size + sampleRate - 1) / sampleRate
    private val endBin = minOf(size / 2, 5_200 * size / sampleRate)
    private val bandWidth = maxOf(1, 160 * size / sampleRate)
    private val bands = DoubleArray((endBin - firstBin + bandWidth - 1) / bandWidth)
    private val background = DoubleArray(bands.size)
    private val candidateNoise = DoubleArray(bands.size)
    // Energy of a Hann-windowed signal, in squared PCM16 sample units.
    private val normalization = 2.0 / (size * window.sumOf { it * it })
    private var calibrated = false
    private var recent = 0
    val pendingOnset: Boolean get() = recent and 1 != 0

    fun observeBackground(frame: ByteArray) {
        measure(frame)
        for (i in bands.indices) {
            val rate = if (!calibrated) 1.0 else if (bands[i] < background[i]) 0.25 else 0.08
            background[i] += (bands[i] - background[i]) * rate
        }
        calibrated = true
    }

    fun resetEvidence() {
        candidateNoise.fill(0.0)
        recent = 0
    }

    fun continues(frame: ByteArray): Boolean {
        measure(frame)
        var first = -1
        var last = -1
        for (i in bands.indices) {
            // Require energy well above this band's room tone and quantization noise.
            if (bands[i] > 4 * maxOf(background[i], candidateNoise[i]) + 0.05) {
                if (first == -1) first = i
                last = i
            }
            // Estimate new steady sounds only within this potential pause. A
            // preceding loud consonant must not raise the room floor for a vowel.
            candidateNoise[i] += (bands[i] - candidateNoise[i]) * 0.05
        }
        // Two frames in the last 120 ms bridge brief gaps within a fading
        // syllable. Ignore isolated clicks and tones straddling one band edge.
        recent = ((recent shl 1) or if (last - first >= 2) 1 else 0) and 0xf
        return recent.countOneBits() >= 2
    }

    private fun measure(frame: ByteArray) {
        var mean = 0.0
        for (i in window.indices) {
            real[i] = ((frame[2 * i].toInt() and 255) or (frame[2 * i + 1].toInt() shl 8)).toDouble()
            mean += real[i]
        }
        mean /= window.size
        for (i in window.indices) real[i] = (real[i] - mean) * window[i]
        real.fill(0.0, window.size)
        imaginary.fill(0.0)
        fft(real, imaginary)
        bands.fill(0.0)
        for (bin in firstBin until endBin) {
            val power = real[bin] * real[bin] + imaginary[bin] * imaginary[bin]
            bands[(bin - firstBin) / bandWidth] += power * normalization
        }
    }
}
