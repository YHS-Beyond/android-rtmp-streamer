package com.example.rtmp

import com.example.rtmp.util.formatBitrate
import com.example.rtmp.util.formatDuration
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {

    @Test
    fun `bitrate switches to Mbps above one megabit`() {
        assertEquals("3.5 Mbps", formatBitrate(3_500_000))
        assertEquals("12.1 Mbps", formatBitrate(12_100_000))
        assertEquals("750 kbps", formatBitrate(750_000))
        assertEquals("0 kbps", formatBitrate(0))
    }

    @Test
    fun `duration omits hours below one hour`() {
        assertEquals("00:00", formatDuration(0))
        assertEquals("00:09", formatDuration(9_400))
        assertEquals("12:34", formatDuration(754_000))
    }

    @Test
    fun `duration includes hours when present`() {
        assertEquals("1:02:03", formatDuration(3_723_000))
    }
}
