package com.findmydevices.sensor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class OrientationMathTest {
    private fun matMul3(a: FloatArray, b: FloatArray): FloatArray {
        val out = FloatArray(9)
        for (row in 0..2) {
            for (col in 0..2) {
                var sum = 0f
                for (k in 0..2) {
                    sum += a[row * 3 + k] * b[k * 3 + col]
                }
                out[row * 3 + col] = sum
            }
        }
        return out
    }

    private fun buildRotationMatrix(yawDeg: Double, pitchDeg: Double, rollDeg: Double): FloatArray {
        val z = Math.toRadians(-yawDeg)
        val x = Math.toRadians(pitchDeg)
        val y = Math.toRadians(rollDeg)

        val rz = floatArrayOf(
            cos(z).toFloat(), -sin(z).toFloat(), 0f,
            sin(z).toFloat(), cos(z).toFloat(), 0f,
            0f, 0f, 1f,
        )
        val rx = floatArrayOf(
            1f, 0f, 0f,
            0f, cos(x).toFloat(), -sin(x).toFloat(),
            0f, sin(x).toFloat(), cos(x).toFloat(),
        )
        val ry = floatArrayOf(
            cos(y).toFloat(), 0f, sin(y).toFloat(),
            0f, 1f, 0f,
            -sin(y).toFloat(), 0f, cos(y).toFloat(),
        )
        return matMul3(matMul3(rz, rx), ry)
    }

    private fun angularDiffDeg(a: Float, b: Float): Float {
        val d = abs(OrientationMath.normalizeYawDeg(a) - OrientationMath.normalizeYawDeg(b))
        return if (d > 180f) 360f - d else d
    }

    @Test
    fun normalizeYawDeg_wrapsNegativeAndOverflowAnglesWithoutNegativeZero() {
        assertEquals(350f, OrientationMath.normalizeYawDeg(-10f), 1e-4f)
        assertEquals(10f, OrientationMath.normalizeYawDeg(370f), 1e-4f)
        assertEquals(0f, OrientationMath.normalizeYawDeg(360f), 1e-4f)
        assertEquals(0f, OrientationMath.normalizeYawDeg(-360f), 1e-4f)
        assertEquals(0, java.lang.Float.compare(0f, OrientationMath.normalizeYawDeg(-0f)))
    }

    @Test
    fun azimuthRadiansToYawDeg_convertsSignedRadiansToClockwiseDegrees() {
        assertEquals(0f, OrientationMath.azimuthRadiansToYawDeg(0f), 1e-4f)
        assertEquals(90f, OrientationMath.azimuthRadiansToYawDeg((PI / 2.0).toFloat()), 1e-3f)
        assertEquals(270f, OrientationMath.azimuthRadiansToYawDeg((-PI / 2.0).toFloat()), 1e-3f)
        assertEquals(180f, OrientationMath.azimuthRadiansToYawDeg(PI.toFloat()), 1e-3f)
    }

    @Test
    fun rotationMatrixToYawDeg_flatOrientationsMatchClockwiseYaw() {
        listOf(0.0, 90.0, 180.0, 270.0).forEach { expected ->
            val matrix = buildRotationMatrix(yawDeg = expected, pitchDeg = 0.0, rollDeg = 0.0)
            val actual = OrientationMath.rotationMatrixToYawDeg(matrix)
            assertTrue("Expected $expected, got $actual", angularDiffDeg(actual, expected.toFloat()) <= 0.5f)
        }
    }

    @Test
    fun rotationMatrixToYawDeg_tiltedUprightAndPastVerticalStayStableWithoutFlip() {
        listOf(90.0, 215.0).forEach { yaw ->
            listOf(45.0, 90.0, 110.0).forEach { pitch ->
                val matrix = buildRotationMatrix(yawDeg = yaw, pitchDeg = pitch, rollDeg = 0.0)
                val actual = OrientationMath.rotationMatrixToYawDeg(matrix)
                assertTrue(
                    "Expected yaw=$yaw at pitch=$pitch, got $actual",
                    angularDiffDeg(actual, yaw.toFloat()) <= 0.5f,
                )
            }
        }
    }

    @Test
    fun rotationMatrixToYawDeg_rolledPhonePreservesYaw() {
        val matrix = buildRotationMatrix(yawDeg = 135.0, pitchDeg = 0.0, rollDeg = 45.0)
        val actual = OrientationMath.rotationMatrixToYawDeg(matrix)
        assertTrue("Expected 135, got $actual", angularDiffDeg(actual, 135f) <= 0.5f)
    }

    @Test
    fun rotationMatrixToYawDeg_sidewaysFallsBackToYAndDegenerateFallsBackToPrevious() {
        val sideways = buildRotationMatrix(yawDeg = 0.0, pitchDeg = 0.0, rollDeg = 90.0)
        assertTrue(angularDiffDeg(OrientationMath.rotationMatrixToYawDeg(sideways), 0f) <= 0.5f)

        val zero = FloatArray(9)
        assertEquals(42f, OrientationMath.rotationMatrixToYawDeg(zero, fallbackYawDeg = 42f), 1e-4f)
        assertEquals(350f, OrientationMath.rotationMatrixToYawDeg(FloatArray(3), fallbackYawDeg = -10f), 1e-4f)
    }
}
