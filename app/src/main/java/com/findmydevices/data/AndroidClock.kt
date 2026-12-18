package com.findmydevices.data

import android.os.SystemClock
import com.findmydevices.core.port.Clock

/**
 * 基于 Android 单调开机时间（elapsedRealtime）的时钟实现。
 */
class AndroidClock : Clock {
    override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()
}
