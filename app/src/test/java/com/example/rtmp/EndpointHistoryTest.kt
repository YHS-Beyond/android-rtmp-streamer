package com.example.rtmp

import com.example.rtmp.data.EndpointHistory
import com.example.rtmp.data.SavedEndpoint
import org.junit.Assert.assertEquals
import org.junit.Test

class EndpointHistoryTest {

    private val a = SavedEndpoint("rtmp://a/live", "key-a")
    private val b = SavedEndpoint("rtmp://b/live", "key-b")

    @Test
    fun `record puts the newest endpoint first`() {
        val list = EndpointHistory.record(EndpointHistory.record(emptyList(), a), b)
        assertEquals(listOf(b, a), list)
    }

    @Test
    fun `record replaces the key stored for the same address`() {
        val rekeyed = a.copy(streamKey = "key-a2")
        val list = EndpointHistory.record(listOf(a, b), rekeyed)
        assertEquals(listOf(rekeyed, b), list)
    }

    @Test
    fun `record promotes a repeated endpoint instead of duplicating it`() {
        val list = EndpointHistory.record(listOf(a, b), a)
        assertEquals(listOf(a, b), list)
    }

    @Test
    fun `record keeps at most eight entries`() {
        val many = (1..12).map { SavedEndpoint("rtmp://host$it/live", "key$it") }
        val list = many.fold(emptyList<SavedEndpoint>()) { acc, endpoint ->
            EndpointHistory.record(acc, endpoint)
        }
        assertEquals(EndpointHistory.MAX, list.size)
        assertEquals(many.last(), list.first())
        assertEquals(many[many.size - EndpointHistory.MAX], list.last())
    }

    @Test
    fun `record ignores an empty address`() {
        val blank = SavedEndpoint("  ", "key")
        assertEquals(listOf(a), EndpointHistory.record(listOf(a), blank))
    }

    @Test
    fun `remove drops the entry for that address only`() {
        assertEquals(listOf(b), EndpointHistory.remove(listOf(a, b), a.serverUrl))
    }

    @Test
    fun `remove keeps the list when the address is unknown`() {
        assertEquals(listOf(a, b), EndpointHistory.remove(listOf(a, b), "rtmp://other/live"))
    }
}