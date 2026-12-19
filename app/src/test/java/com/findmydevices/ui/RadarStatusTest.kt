package com.findmydevices.ui

import com.findmydevices.core.model.FinderState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarStatusTest {
    @Test
    fun map_returnsExpectedCopyForEveryFinderState() {
        assertEquals(
            RadarStatus("正在搜寻", "慢慢四处走动"),
            RadarStatusMapper.map(FinderState.SEARCHING),
        )
        assertEquals(
            RadarStatus("就在眼前", "留意震动提示"),
            RadarStatusMapper.map(FinderState.PROXIMITY_ALERT),
        )
        assertEquals(
            RadarStatus("缓慢转一圈", "建立空间方向"),
            RadarStatusMapper.map(FinderState.CALIBRATING_DIR),
        )
        assertEquals(
            RadarStatus("沿箭头前进", "声音越快越近"),
            RadarStatusMapper.map(FinderState.TRACKING),
        )
    }

    @Test
    fun shouldShowPointer_isTrueOnlyInTrackingState() {
        assertFalse(RadarStatusMapper.shouldShowPointer(FinderState.SEARCHING))
        assertFalse(RadarStatusMapper.shouldShowPointer(FinderState.CALIBRATING_DIR))
        assertFalse(RadarStatusMapper.shouldShowPointer(FinderState.PROXIMITY_ALERT))
        assertTrue(RadarStatusMapper.shouldShowPointer(FinderState.TRACKING))
    }

    @Test
    fun formatters_handleNullAndValidTelemetryValues() {
        assertEquals("--", RadarStatusMapper.formatApproxDistance(null))
        assertEquals("约 1.2 m", RadarStatusMapper.formatApproxDistance(1.24))
        assertEquals("约 10.0 m", RadarStatusMapper.formatApproxDistance(10.0))
        assertEquals("> 10 m", RadarStatusMapper.formatApproxDistance(21.0))

        assertEquals("--", RadarStatusMapper.formatRssi(null))
        assertEquals("-62 dBm", RadarStatusMapper.formatRssi(-62.4))

        assertEquals("--", RadarStatusMapper.formatConfidence(null))
        assertEquals("68%", RadarStatusMapper.formatConfidence(0.68))
        assertEquals("100%", RadarStatusMapper.formatConfidence(1.5))

        assertEquals("0°", RadarStatusMapper.formatHeadingDeg(0f))
        assertEquals("0°", RadarStatusMapper.formatHeadingDeg(359.7f))
        assertEquals("350°", RadarStatusMapper.formatHeadingDeg(-10f))
        assertEquals("128°", RadarStatusMapper.formatHeadingDeg(128.4f))

        assertEquals("EE:FF", RadarStatusMapper.shortMacSuffix(" aa:bb:cc:dd:ee:ff "))
        assertEquals("ABCD", RadarStatusMapper.shortMacSuffix("abcd"))
    }
}
