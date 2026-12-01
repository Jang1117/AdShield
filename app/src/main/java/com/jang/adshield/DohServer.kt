package com.jang.adshield

data class DohServer(val id: String, val label: String, val host: String, val path: String, val bootstrap: List<String>) {
    val url get() = "https://$host$path"
    companion object {
        val all = listOf(
            DohServer("cloudflare", "Cloudflare (1.1.1.1)", "cloudflare-dns.com", "/dns-query", listOf("1.1.1.1", "1.0.0.1")),
            DohServer("google", "Google Public DNS (8.8.8.8)", "dns.google", "/dns-query", listOf("8.8.8.8", "8.8.4.4")),
            DohServer("adguard", "AdGuard DNS (자체 광고 차단 포함)", "dns.adguard-dns.com", "/dns-query",
                listOf("94.140.14.14", "94.140.15.15")),
        )
        fun byId(id: String?) = all.firstOrNull { it.id == id } ?: all.first()
    }
}
