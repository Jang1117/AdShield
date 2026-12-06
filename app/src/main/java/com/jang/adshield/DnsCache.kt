package com.jang.adshield

/**
 * 짧게 보관하는 DNS 응답 캐시. 차단 규칙은 캐시 앞에서 검사하므로 규칙 변경이 바로 적용되고,
 * 일시 허용 중에도 응답은 원래 TTL로 저장한 뒤 내보낼 때만 줄인다.
 * 성공 응답은 가장 짧은 TTL(최대 [MAX_TTL_SECONDS]초), 존재하지 않는 이름·빈 응답은 [NEGATIVE_TTL_SECONDS]초 보관한다.
 */
class DnsCache(private val maxEntries: Int = 2000, private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private class Entry(val response: ByteArray, val storedAt: Long, val ttlMs: Long)

    private val map = object : LinkedHashMap<String, Entry>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > maxEntries
    }

    /** EDNS 유무에 따라 응답 모양이 달라지므로 키에 포함한다. */
    fun key(query: DnsPacket.Query) = "${query.domain}/${DnsPacket.qtype(query)}/${query.dns[11]}"

    @Synchronized fun get(query: DnsPacket.Query): ByteArray? {
        val key = key(query)
        val entry = map[key] ?: return null
        val age = now() - entry.storedAt
        if (age >= entry.ttlMs || age < 0) { map.remove(key); return null }
        if (entry.response.size > query.udpLimit) return null
        val seconds = age / 1000
        val body = if (seconds > 0) DnsPacket.mapTtl(entry.response) { maxOf(1L, it - seconds) } else entry.response
        return DnsPacket.answerFor(query, body)
    }

    @Synchronized fun put(query: DnsPacket.Query, response: ByteArray) {
        val seconds = ttlSeconds(response)
        if (seconds <= 0) return
        map[key(query)] = Entry(response, now(), seconds * 1000)
    }

    @Synchronized fun clear() = map.clear()
    @Synchronized fun size() = map.size

    companion object {
        const val MAX_TTL_SECONDS = 300L
        const val NEGATIVE_TTL_SECONDS = 30L

        fun ttlSeconds(response: ByteArray): Long {
            if (response.size < 12 || DnsPacket.truncated(response)) return 0
            return when (DnsPacket.rcode(response)) {
                0 -> if (DnsPacket.answerCount(response) == 0) NEGATIVE_TTL_SECONDS
                    else (DnsPacket.minAnswerTtl(response) ?: 0).coerceAtMost(MAX_TTL_SECONDS)
                3 -> NEGATIVE_TTL_SECONDS
                else -> 0
            }
        }
    }
}
