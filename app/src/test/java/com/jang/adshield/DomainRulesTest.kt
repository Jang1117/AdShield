package com.jang.adshield

import org.junit.Assert.*
import org.junit.Test

class DomainRulesTest {
    @Test fun matchesLabelsAndLetsExceptionsWin() {
        val rules = DomainRules(setOf("ads.example.com"), setOf("safe.ads.example.com"))
        assertTrue(rules.blocks("ADS.Example.com."))
        assertTrue(rules.blocks("a.ads.example.com"))
        assertFalse(rules.blocks("notads.example.com"))
        assertFalse(rules.blocks("ads.example.com.evil.org"))
        assertFalse(rules.blocks("safe.ads.example.com"))
        assertFalse(rules.blocks("a.safe.ads.example.com"))
        assertTrue(rules.blocks("_service._tcp.ads.example.com"))
    }

    @Test fun validatesNormalizesAndDeduplicatesRules() {
        assertEquals(setOf("ads.example.com"), DomainRules.parse("# comment\nADS.example.com.\nads.example.com\n"))
        assertNotNull(DomainRules.normalize("광고.example.com"))
        listOf("https://example.com", "*.example.com", "example.com/path", "1.1.1.1", "-bad.example", "bad..example", "x".repeat(64) + ".com").forEach {
            assertNull(it, DomainRules.normalize(it))
        }
    }

    @Test(expected = IllegalArgumentException::class) fun invalidInputIsNotSilentlyIgnored() {
        DomainRules.parse("good.example\nhttps://bad.example")
    }
}
