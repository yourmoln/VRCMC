package com.vrcmc.app

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** In-place radix-2 FFT shared by local recognition and microphone endpoint detection. */
internal fun fft(real: DoubleArray, imaginary: DoubleArray) {
    val size = real.size
    var reversed = 0
    for (index in 1 until size) {
        var bit = size shr 1
        while ((reversed and bit) != 0) {
            reversed = reversed xor bit
            bit = bit shr 1
        }
        reversed = reversed xor bit
        if (index < reversed) {
            var value = real[index]
            real[index] = real[reversed]
            real[reversed] = value
            value = imaginary[index]
            imaginary[index] = imaginary[reversed]
            imaginary[reversed] = value
        }
    }
    var length = 2
    while (length <= size) {
        val angle = -2.0 * PI / length
        val stepReal = cos(angle)
        val stepImaginary = sin(angle)
        var offset = 0
        while (offset < size) {
            var phaseReal = 1.0
            var phaseImaginary = 0.0
            for (index in 0 until length / 2) {
                val even = offset + index
                val odd = even + length / 2
                val oddReal = real[odd] * phaseReal - imaginary[odd] * phaseImaginary
                val oddImaginary = real[odd] * phaseImaginary + imaginary[odd] * phaseReal
                real[odd] = real[even] - oddReal
                imaginary[odd] = imaginary[even] - oddImaginary
                real[even] += oddReal
                imaginary[even] += oddImaginary
                val nextReal = phaseReal * stepReal - phaseImaginary * stepImaginary
                phaseImaginary = phaseReal * stepImaginary + phaseImaginary * stepReal
                phaseReal = nextReal
            }
            offset += length
        }
        length = length shl 1
    }
}
