package com.jang.adshield

import org.junit.Assert.*
import org.junit.Test

class DomainRulesTest {
    @Test fun koreanAdHostsDoNotBlockSharedContentHosts() {
        val rules = DomainRules(setOf("impression-neo.naver.com", "veta.naver.com", "ader.naver.com", "t.naverads.com",
            "searchad-phinf.pstatic.net", "naverpa-phinf.pstatic.net", "nva.aagag.com"), emptySet())
        listOf("external-api.impression-neo.naver.com", "nam.veta.naver.com", "gfp.veta.naver.com", "nva.aagag.com").forEach {
            assertTrue(it, rules.blocks(it))
        }
        listOf("aagag.com", "a.aagag.com", "i.aagag.com", "ssl.pstatic.net", "search.pstatic.net", "www.naver.com").forEach {
            assertFalse(it, rules.blocks(it))
        }
        assertFalse(DomainRules(setOf("veta.naver.com"), setOf("nam.veta.naver.com")).blocks("nam.veta.naver.com"))
    }

    @Test fun newtokiTrackerAndGamblingDestinationsBlockedWhileThumbnailHostsAllowed() {
        val rules = DomainRules(setOf(
            "whoas.xyz", "tokki.casino", "ptt-111.com", "danf-0010.com"
        ), emptySet())
        assertTrue(rules.blocks("whoas.xyz"))
        assertTrue(rules.blocks("live.whoas.xyz"))
        assertTrue(rules.blocks("tokki.casino"))
        assertTrue(rules.blocks("danf-0010.com"))
        assertFalse(rules.blocks("apitk.peertrk.com"))
        assertFalse(rules.blocks("toki.peertrk.com"))
    }

    @Test fun koreanDomainsAssetParsesWithoutErrors() {
        val file = listOf("src/main/assets/korean-domains.txt", "app/src/main/assets/korean-domains.txt")
            .map { java.io.File(it) }.first { it.exists() }
        val parsed = DomainRules.parse(file.readText())
        assertTrue(parsed.contains("whoas.xyz"))
        assertTrue(parsed.contains("tokki.casino"))
        assertTrue(parsed.contains("danf-0010.com"))
        assertTrue(parsed.contains("nva.aagag.com"))
        assertEquals(34, parsed.size)
    }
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
        assertEquals("ptt-111.com", DomainRules.normalize("ptt-111.com"))
        assertEquals("danf-0010.com", DomainRules.normalize("danf-0010.com"))
        listOf("https://example.com", "*.example.com", "example.com/path", "1.1.1.1", "-bad.example", "bad..example", "x".repeat(64) + ".com").forEach {
            assertNull(it, DomainRules.normalize(it))
        }
    }

    @Test(expected = IllegalArgumentException::class) fun invalidInputIsNotSilentlyIgnored() {
        DomainRules.parse("good.example\nhttps://bad.example")
    }
}
