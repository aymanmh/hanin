/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.data.db

/**
 * IEEE-754 binary16 conversion. Manual bit conversion so this is JVM-testable and does not
 * depend on android.util.Half. Encoded blobs are little-endian.
 */
object Float16Codec {
    const val BYTES_PER_VALUE = 2

    fun encode(values: FloatArray): ByteArray {
        val bytes = ByteArray(values.size * BYTES_PER_VALUE)
        for (index in values.indices) {
            val half = floatToHalf(values[index])
            val offset = index * BYTES_PER_VALUE
            bytes[offset] = (half and 0xFF).toByte()
            bytes[offset + 1] = ((half ushr 8) and 0xFF).toByte()
        }
        return bytes
    }

    fun decode(bytes: ByteArray): FloatArray {
        require(bytes.size % BYTES_PER_VALUE == 0) {
            "A float16 blob must have an even number of bytes, got ${bytes.size}"
        }
        val values = FloatArray(bytes.size / BYTES_PER_VALUE)
        for (index in values.indices) {
            val offset = index * BYTES_PER_VALUE
            val half = (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)
            values[index] = halfToFloat(half)
        }
        return values
    }

    private fun floatToHalf(value: Float): Int {
        val bits = value.toRawBits()
        val sign = (bits ushr 16) and 0x8000
        val exponent = (bits ushr 23) and 0xFF
        val mantissa = bits and 0x7FFFFF

        if (exponent == 0xFF) {
            return if (mantissa == 0) {
                sign or 0x7C00
            } else {
                sign or 0x7C00 or 0x200 or (mantissa ushr 13)
            }
        }

        val halfExponent = exponent - 127 + 15
        if (halfExponent >= 0x1F) return sign or 0x7C00
        if (halfExponent <= 0) {
            if (halfExponent < -10) return sign
            val shiftedMantissa = mantissa or 0x800000
            val shift = 14 - halfExponent
            var halfMantissa = shiftedMantissa ushr shift
            val roundBit = 1 shl (shift - 1)
            val remainder = shiftedMantissa and (roundBit - 1)
            if ((shiftedMantissa and roundBit) != 0 && (remainder != 0 || (halfMantissa and 1) != 0)) {
                halfMantissa++
            }
            return sign or halfMantissa
        }

        var half = sign or (halfExponent shl 10) or (mantissa ushr 13)
        val remainder = mantissa and 0x1FFF
        if (remainder > 0x1000 || (remainder == 0x1000 && (half and 1) != 0)) {
            half++
        }
        return half
    }

    private fun halfToFloat(half: Int): Float {
        val sign = (half and 0x8000) shl 16
        val exponent = (half ushr 10) and 0x1F
        val mantissa = half and 0x3FF

        if (exponent == 0) {
            if (mantissa == 0) return Float.fromBits(sign)
            val magnitude = mantissa * 5.9604645e-8f
            return if (sign != 0) -magnitude else magnitude
        }
        if (exponent == 0x1F) {
            return Float.fromBits(sign or 0x7F800000 or (mantissa shl 13))
        }
        return Float.fromBits(sign or ((exponent - 15 + 127) shl 23) or (mantissa shl 13))
    }
}
