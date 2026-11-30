package com.jang.adshield

import org.junit.Assert.*
import org.junit.Test

class MaintenanceTest {
    @Test fun hostsParserAcceptsOnlySinkholeEntries() {
        val parsed = FilterRepository.parseHosts("""
            # Filter source
            0.0.0.0 ADS.Example.com tracking.example.com # comment
            127.0.0.1 localhost localhost.localdomain
            :: ipv6.example.com
            192.168.1.1 router.example.com
            ||adblock.example^
            <html>error</html>
            0.0.0.0 https://invalid.example *.bad.example ads.example.com
        """.trimIndent())
        assertEquals(setOf("ads.example.com", "tracking.example.com", "ipv6.example.com"), parsed)
    }

    @Test fun pauseExpiryUsesDeadlineEvenIfNoCallbackRuns() {
        ShieldState.pauseUntil.set(9000)
        assertTrue(ShieldState.paused(8999))
        assertFalse(ShieldState.paused(9000))
        assertFalse(ShieldState.paused(10000))
        ShieldState.pauseUntil.set(0)
    }

    @Test fun downloadLimitRejectsOversizedInput() {
        assertArrayEquals(byteArrayOf(1, 2), byteArrayOf(1, 2).inputStream().readBounded(2))
        assertThrows(IllegalStateException::class.java) { ByteArray(3).inputStream().readBounded(2) }
    }
}
