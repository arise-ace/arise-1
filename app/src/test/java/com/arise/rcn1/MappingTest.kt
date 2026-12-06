package com.arise.rcn1

import com.arise.rcn1.mapping.AxisCalibration
import com.arise.rcn1.mapping.AxisTuning
import com.arise.rcn1.mapping.Defaults
import com.arise.rcn1.mapping.HardwareConfig
import com.arise.rcn1.mapping.MappingEngine
import com.arise.rcn1.mapping.PadButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MappingTest {
    @Test fun calibration() {
        val c = AxisCalibration()
        assertEquals(1f, MappingEngine.calibrate(1684, c), 1e-6f)
        assertEquals(-1f, MappingEngine.calibrate(364, c), 1e-6f)
        assertEquals(0f, MappingEngine.calibrate(1024, c), 1e-6f)
        assertEquals(0.5f, MappingEngine.calibrate(1354, c), 1e-6f)
    }

    @Test fun deadzoneCurveInvert() {
        assertEquals(0f, MappingEngine.tune(0.05f, AxisTuning(deadzone = 0.1f)), 0f)
        assertEquals(1f, MappingEngine.tune(1f, AxisTuning(deadzone = 0.1f)), 1e-6f)
        assertEquals(-0.5f, MappingEngine.tune(0.5f, AxisTuning(deadzone = 0f, invert = true)), 1e-6f)
        assertEquals(0.25f, MappingEngine.tune(0.5f, AxisTuning(deadzone = 0f, curve = 2f)), 1e-6f)
    }

    @Test fun racingTriggersAndButtons() {
        val racing = Defaults.profiles().first { it.id == "racing" }
        val raw = intArrayOf(1024, 1024, 1024, 1684, 1024) // right stick fully up
        val state = ByteArray(45).also { it[17] = 0x10; it[18] = 0x60 } // community bits for b1
        val f = MappingEngine.map(0, raw, mapOf(0x27 to state), HardwareConfig(), racing)
        assertEquals(1f, f.pad.rt, 1e-6f)
        assertEquals(0f, f.pad.lt, 1e-6f)
        assertTrue(f.pressed("b1"))
        assertTrue(PadButton.A in f.pad.buttons)
        assertTrue(f.pressed("RY+"))
    }
}
