package com.findmydevices.core.profile

import com.findmydevices.core.model.DeviceProfiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceMatcherTest {
    @Test
    fun normalizeMac_trimsAndUppercases() {
        assertEquals("AA:BB:CC:DD:EE:FF", DeviceMatcher.normalizeMac("  aa:bb:cc:dd:ee:ff \n"))
    }

    @Test
    fun isSameMac_handlesCaseWhitespaceAndBlank() {
        assertTrue(DeviceMatcher.isSameMac("aa:bb:cc:dd:ee:ff", " AA:BB:CC:DD:EE:FF "))
        assertFalse(DeviceMatcher.isSameMac("AA:BB:CC:DD:EE:FF", "AA:BB:CC:DD:EE:00"))
        assertFalse(DeviceMatcher.isSameMac(null, "AA:BB:CC:DD:EE:FF"))
        assertFalse(DeviceMatcher.isSameMac("", "AA:BB:CC:DD:EE:FF"))
        assertFalse(DeviceMatcher.isSameMac("   ", "   "))
    }

    @Test
    fun matchesName_matchesKeywordsCaseInsensitively() {
        val fitbit = DeviceProfiles.Fitbit
        assertTrue(DeviceMatcher.matchesName("Fitbit Air", fitbit))
        assertTrue(DeviceMatcher.matchesName("my charge 6", fitbit))
        assertTrue(DeviceMatcher.matchesName("INSPIRE 3", fitbit))
        assertFalse(DeviceMatcher.matchesName("Pixel 9 Pro", fitbit))
        assertFalse(DeviceMatcher.matchesName(null, fitbit))
        assertFalse(DeviceMatcher.matchesName("   ", fitbit))
    }

    @Test
    fun matchesServiceUuid_matchesCaseInsensitivelyWithWhitespace() {
        val fitbit = DeviceProfiles.Fitbit
        assertTrue(
            DeviceMatcher.matchesServiceUuid(
                listOf(" 0000FD62-0000-1000-8000-00805F9B34FB "),
                fitbit,
            ),
        )
        assertFalse(
            DeviceMatcher.matchesServiceUuid(
                listOf("0000180d-0000-1000-8000-00805f9b34fb"),
                fitbit,
            ),
        )
        assertFalse(DeviceMatcher.matchesServiceUuid(emptyList(), fitbit))
    }

    @Test
    fun matchesProfile_matchesByEitherNameOrUuid() {
        val fitbit = DeviceProfiles.Fitbit
        assertTrue(DeviceMatcher.matchesProfile("Air", emptyList(), fitbit))
        assertTrue(
            DeviceMatcher.matchesProfile(
                "Unknown BLE",
                listOf("0000fd62-0000-1000-8000-00805f9b34fb"),
                fitbit,
            ),
        )
        assertFalse(DeviceMatcher.matchesProfile("Unknown BLE", emptyList(), fitbit))
    }
}
