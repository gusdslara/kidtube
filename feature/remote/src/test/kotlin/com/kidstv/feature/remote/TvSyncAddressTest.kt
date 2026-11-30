package com.kidstv.feature.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvSyncAddressTest {

    @Test
    fun `typed addresses get the scheme and the default port`() {
        assertEquals("http://192.168.1.50:8787", TvSyncViewModel.normalizeTvUrl("192.168.1.50"))
        assertEquals("http://192.168.1.50:8787", TvSyncViewModel.normalizeTvUrl(" http://192.168.1.50:8787/ "))
        assertEquals("http://10.0.0.7:9000", TvSyncViewModel.normalizeTvUrl("10.0.0.7:9000"))
        assertEquals("http://127.0.0.1:8787", TvSyncViewModel.normalizeTvUrl("127.0.0.1:8787/?pair=abc"))
    }

    @Test
    fun `only home-network addresses are accepted`() {
        assertNull(TvSyncViewModel.normalizeTvUrl(""))
        assertNull(TvSyncViewModel.normalizeTvUrl("https://evil.example.com"))
        assertNull(TvSyncViewModel.normalizeTvUrl("8.8.8.8"))
        assertNull(TvSyncViewModel.normalizeTvUrl("172.32.0.1"))
        assertEquals("http://172.20.1.2:8787", TvSyncViewModel.normalizeTvUrl("172.20.1.2"))
    }

    @Test
    fun `the QR page link opens the copy with the TV address`() {
        assertFalse(TvSyncLink.offer("https", "tv-sync", "http://192.168.1.50:8787"))
        assertFalse(TvSyncLink.offer("kidtube", "tv-sync", "http://example.com"))
        assertTrue(TvSyncLink.offer("kidtube", "tv-sync", "http://192.168.1.50:8787"))
        assertEquals("http://192.168.1.50:8787", TvSyncLink.pending.value)
        TvSyncLink.consume()
        assertNull(TvSyncLink.pending.value)
    }
}
