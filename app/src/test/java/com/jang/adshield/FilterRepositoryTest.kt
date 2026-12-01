package com.jang.adshield

import org.junit.Assert.*
import org.junit.Test

class FilterRepositoryTest {
    @Test fun parseDomainListIgnoresCommentsAndEmptyLines() {
        val input = """
            # This is a comment
            
            example.com
              # indented comment
            sub.domain.co.kr # inline comment
        """.trimIndent()
        val parsed = FilterRepository.parseDomainList(input)
        assertEquals(setOf("example.com", "sub.domain.co.kr"), parsed)
    }

    @Test fun parseDomainListIgnoresMultiTokenAndInvalidLines() {
        val input = """
            0.0.0.0 hosts.line.com
            127.0.0.1 localhost
            ||adblock.syntax^
            https://url.format.com
            valid-domain.com
        """.trimIndent()
        val parsed = FilterRepository.parseDomainList(input)
        assertEquals(setOf("valid-domain.com"), parsed)
    }

    @Test fun parseListPrefersHostsWhenHostsFormatIsPresent() {
        val hostsInput = """
            # Hosts file
            0.0.0.0 ads.example.com
            0.0.0.0 tracker.example.com
        """.trimIndent()
        val parsed = FilterRepository.parseList(hostsInput)
        assertEquals(setOf("ads.example.com", "tracker.example.com"), parsed)
    }

    @Test fun parseListFallsBackToDomainListWhenNoHostsEntries() {
        val domainInput = """
            # Domain only list
            ads.example.com
            tracker.example.com
        """.trimIndent()
        val parsed = FilterRepository.parseList(domainInput)
        assertEquals(setOf("ads.example.com", "tracker.example.com"), parsed)
    }

    @Test fun validCustomUrlAcceptsHttpsUrlsWithValidDomains() {
        assertTrue(FilterRepository.validCustomUrl("https://example.com/filter.txt"))
        assertTrue(FilterRepository.validCustomUrl("https://raw.githubusercontent.com/user/repo/main/hosts"))
    }

    @Test fun validCustomUrlRejectsInsecureOrIpOrMalformedUrls() {
        assertFalse(FilterRepository.validCustomUrl("http://example.com/filter.txt"))
        assertFalse(FilterRepository.validCustomUrl("ftp://example.com/filter.txt"))
        assertFalse(FilterRepository.validCustomUrl("https://1.1.1.1/dns-query"))
        assertFalse(FilterRepository.validCustomUrl("not-a-url"))
        assertFalse(FilterRepository.validCustomUrl(""))
    }
}
