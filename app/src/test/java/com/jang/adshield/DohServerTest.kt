package com.jang.adshield

import org.junit.Assert.*
import org.junit.Test

class DohServerTest {
    @Test fun presetsHaveUniqueIds() {
        val ids = DohServer.all.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
    }

    @Test fun presetsHaveValidBootstrapIps() {
        val ipv4Regex = Regex("""^(\d{1,3}\.){3}\d{1,3}$""")
        for (server in DohServer.all) {
            assertTrue(server.bootstrap.isNotEmpty())
            for (ip in server.bootstrap) {
                assertTrue("Invalid IP: $ip in server ${server.id}", ipv4Regex.matches(ip))
            }
        }
    }

    @Test fun byIdReturnsCloudflareByDefault() {
        val defaultServer = DohServer.byId(null)
        assertEquals("cloudflare", defaultServer.id)

        val unknownServer = DohServer.byId("unknown-id-123")
        assertEquals("cloudflare", unknownServer.id)
    }

    @Test fun byIdFindsExistingServers() {
        assertEquals("google", DohServer.byId("google").id)
        assertEquals("adguard", DohServer.byId("adguard").id)
    }

    @Test fun urlConstructsCorrectHttpsUrl() {
        val cloudflare = DohServer.byId("cloudflare")
        assertEquals("https://cloudflare-dns.com/dns-query", cloudflare.url)
    }
}
