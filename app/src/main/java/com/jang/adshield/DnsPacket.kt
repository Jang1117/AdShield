package com.jang.adshield

/** Strict IPv4/UDP DNS boundary. Never forwards arbitrary application traffic. */
object DnsPacket {
    val resolver = byteArrayOf(10, 73, 0, 2)
    data class Query(val ip: ByteArray, val dns: ByteArray, val domain: String, val questionEnd: Int, val udpLimit: Int)

    private fun u16(b: ByteArray, i: Int) = ((b[i].toInt() and 255) shl 8) or (b[i + 1].toInt() and 255)
    private fun put16(b: ByteArray, i: Int, v: Int) { b[i] = (v ushr 8).toByte(); b[i + 1] = v.toByte() }

    fun parse(packet: ByteArray): Query? {
        if (packet.size < 40 || (packet[0].toInt() and 240) != 0x40) return null
        val ihl = (packet[0].toInt() and 15) * 4
        val total = u16(packet, 2)
        if (ihl < 20 || total > packet.size || total < ihl + 20) return null
        if (packet[9].toInt() != 17 || (u16(packet, 6) and 0x3fff) != 0) return null
        if (!(16..19).all { packet[it] == resolver[it - 16] }) return null
        val udpLength = u16(packet, ihl + 4)
        if (u16(packet, ihl + 2) != 53 || udpLength < 20 || ihl + udpLength != total) return null
        val dns = packet.copyOfRange(ihl + 8, total)
        if ((dns[2].toInt() and 0xf8) != 0 || u16(dns, 4) != 1 || u16(dns, 6) != 0 || u16(dns, 8) != 0) return null
        var pos = 12
        val labels = mutableListOf<String>()
        while (pos < dns.size) {
            val size = dns[pos++].toInt() and 255
            if (size == 0) break
            // Compressed questions and non-hostname labels are deliberately unsupported.
            if (size > 63 || pos + size >= dns.size) return null
            val label = dns.copyOfRange(pos, pos + size).toString(Charsets.US_ASCII)
            if (!label.all { it.isLetterOrDigit() && it.code < 128 || it == '-' || it == '_' }) return null
            labels += label
            pos += size
        }
        if (labels.isEmpty() || pos + 4 > dns.size || dns[pos - 1].toInt() != 0) return null
        val domain = labels.joinToString(".").lowercase(java.util.Locale.ROOT)
        if (domain.length > 253 || u16(dns, pos + 2) != 1) return null
        val questionEnd = pos + 4
        var udpLimit = 512
        when (u16(dns, 10)) {
            0 -> if (questionEnd != dns.size) return null
            1 -> {
                // Only a single, root-named EDNS OPT record is supported in queries.
                if (questionEnd + 11 > dns.size || dns[questionEnd].toInt() != 0 ||
                    u16(dns, questionEnd + 1) != 41 ||
                    questionEnd + 11 + u16(dns, questionEnd + 9) != dns.size) return null
                udpLimit = u16(dns, questionEnd + 3).coerceIn(512, 32739)
            }
            else -> return null
        }
        return Query(packet.copyOf(total), dns, domain, questionEnd, udpLimit)
    }

    fun error(query: Query, code: Int): ByteArray {
        val answer = query.dns.copyOf(query.questionEnd)
        answer[2] = (0x80 or (query.dns[2].toInt() and 1)).toByte() // QR + original RD
        answer[3] = (0x80 or code).toByte() // RA, no AD
        for (i in 6..11) answer[i] = 0
        return answer
    }

    fun matches(query: Query, response: ByteArray): Boolean =
        response.size >= query.questionEnd && response[0] == query.dns[0] && response[1] == query.dns[1] &&
            (response[2].toInt() and 0xf8) == 0x80 && u16(response, 4) == 1 &&
            response.copyOfRange(12, query.questionEnd).contentEquals(query.dns.copyOfRange(12, query.questionEnd))

    fun truncated(response: ByteArray) = response.size >= 12 && (response[2].toInt() and 2) != 0

    fun qtype(query: Query) = u16(query.dns, query.questionEnd - 4)
    fun rcode(response: ByteArray) = if (response.size >= 4) response[3].toInt() and 15 else 2
    fun answerCount(response: ByteArray) = if (response.size >= 8) u16(response, 6) else 0

    /** Every resource record after the question section as [section (0 answer, 1 authority, 2 additional), offset of TYPE]. */
    private fun records(b: ByteArray): List<IntArray>? {
        if (b.size < 12) return null
        var pos = 12
        repeat(u16(b, 4)) {
            pos = skipName(b, pos) ?: return null
            pos += 4
            if (pos > b.size) return null
        }
        val counts = intArrayOf(u16(b, 6), u16(b, 8), u16(b, 10))
        val out = ArrayList<IntArray>()
        for (section in 0..2) repeat(counts[section]) {
            pos = skipName(b, pos) ?: return null
            if (pos + 10 > b.size) return null
            out += intArrayOf(section, pos)
            pos += 10 + u16(b, pos + 8)
            if (pos > b.size) return null
        }
        return out
    }

    private fun ttlAt(b: ByteArray, typeAt: Int) = (u16(b, typeAt + 4).toLong() shl 16) or u16(b, typeAt + 6).toLong()

    /**
     * Rewrites every record TTL with [change]. The EDNS OPT pseudo-record (type 41) stores flags in
     * its TTL field and is left alone. Malformed input is returned unchanged.
     */
    fun mapTtl(response: ByteArray, change: (Long) -> Long): ByteArray {
        val all = records(response) ?: return response
        val out = response.copyOf()
        for (record in all) {
            val at = record[1]
            if (u16(out, at) == 41) continue
            val ttl = change(ttlAt(out, at)).coerceIn(0, 0x7fffffffL).toInt()
            put16(out, at + 4, ttl ushr 16); put16(out, at + 6, ttl and 0xffff)
        }
        return out
    }

    /** Lowers answer/authority/additional TTLs to at most [maxTtl] seconds. */
    fun capTtl(response: ByteArray, maxTtl: Int): ByteArray = mapTtl(response) { minOf(it, maxTtl.toLong()) }

    /** Smallest TTL among the answer records, or null when there are none or the message is malformed. */
    fun minAnswerTtl(response: ByteArray): Long? {
        val all = records(response) ?: return null
        return all.filter { it[0] == 0 && u16(response, it[1]) != 41 }.minOfOrNull { ttlAt(response, it[1]) }
    }

    /** Lower-case CNAME targets in the answer section, in order. Malformed input yields an empty list. */
    fun cnameTargets(response: ByteArray): List<String> {
        val all = records(response) ?: return emptyList()
        val targets = ArrayList<String>()
        for (record in all) {
            if (record[0] != 0 || u16(response, record[1]) != 5) continue
            readName(response, record[1] + 10)?.let { targets += it }
        }
        return targets
    }

    /** Copy of [cached] addressed to [query]: same transaction ID, recursion-desired bit and question bytes. */
    fun answerFor(query: Query, cached: ByteArray): ByteArray {
        val out = cached.copyOf()
        out[0] = query.dns[0]; out[1] = query.dns[1]
        out[2] = ((out[2].toInt() and 0xfe) or (query.dns[2].toInt() and 1)).toByte()
        if (out.size >= query.questionEnd) query.dns.copyInto(out, 12, 12, query.questionEnd)
        return out
    }

    /** Reads a possibly compressed domain name; null when malformed or looping. */
    private fun readName(b: ByteArray, start: Int): String? {
        val labels = ArrayList<String>()
        var pos = start
        var jumps = 0
        while (true) {
            if (pos >= b.size) return null
            val length = b[pos].toInt() and 255
            if (length == 0) break
            when {
                length and 0xc0 == 0xc0 -> {
                    if (pos + 2 > b.size || ++jumps > 10) return null
                    pos = ((length and 0x3f) shl 8) or (b[pos + 1].toInt() and 255)
                }
                length and 0xc0 != 0 -> return null
                else -> {
                    if (pos + 1 + length > b.size) return null
                    labels += String(b, pos + 1, length, Charsets.US_ASCII)
                    pos += 1 + length
                }
            }
        }
        return labels.joinToString(".").lowercase(java.util.Locale.ROOT)
    }

    private fun skipName(b: ByteArray, start: Int): Int? {
        var pos = start
        while (pos < b.size) {
            val length = b[pos].toInt() and 255
            when {
                length == 0 -> return pos + 1
                length and 0xc0 == 0xc0 -> return if (pos + 2 <= b.size) pos + 2 else null
                length and 0xc0 != 0 -> return null
                else -> pos += 1 + length
            }
        }
        return null
    }

    fun reply(query: Query, dns: ByteArray): ByteArray {
        require(dns.size <= 32739)
        val result = ByteArray(28 + dns.size)
        result[0] = 0x45
        put16(result, 2, result.size)
        result[8] = 64
        result[9] = 17
        query.ip.copyInto(result, 12, 16, 20)
        query.ip.copyInto(result, 16, 12, 16)
        val ihl = (query.ip[0].toInt() and 15) * 4
        put16(result, 20, 53)
        put16(result, 22, u16(query.ip, ihl))
        put16(result, 24, dns.size + 8)
        dns.copyInto(result, 28)
        put16(result, 10, checksum(result, 0, 20))
        // UDP checksum includes IPv4 pseudo-header. Zero means 0xffff on the wire.
        var sum = 17 + dns.size + 8
        for (i in 12 until 20 step 2) sum += u16(result, i)
        val udpCheck = checksum(result, 20, result.size, sum)
        put16(result, 26, if (udpCheck == 0) 0xffff else udpCheck)
        return result
    }

    private fun checksum(bytes: ByteArray, start: Int, end: Int, initial: Int = 0): Int {
        var sum = initial
        var i = start
        while (i + 1 < end) { sum += u16(bytes, i); i += 2 }
        if (i < end) sum += (bytes[i].toInt() and 255) shl 8
        while (sum ushr 16 != 0) sum = (sum and 65535) + (sum ushr 16)
        return sum.inv() and 65535
    }
}
