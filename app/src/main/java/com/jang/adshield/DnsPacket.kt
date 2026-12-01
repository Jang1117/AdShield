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

    /**
     * Lowers answer/authority/additional TTLs to at most [maxTtl] seconds.
     * The EDNS OPT pseudo-record (type 41) stores flags in its TTL field and is left alone.
     * Malformed input is returned unchanged.
     */
    fun capTtl(response: ByteArray, maxTtl: Int): ByteArray {
        if (response.size < 12) return response
        val out = response.copyOf()
        var pos = 12
        repeat(u16(out, 4)) {                       // question section
            pos = skipName(out, pos) ?: return response
            pos += 4
            if (pos > out.size) return response
        }
        repeat(u16(out, 6) + u16(out, 8) + u16(out, 10)) {   // answer + authority + additional
            pos = skipName(out, pos) ?: return response
            if (pos + 10 > out.size) return response
            if (u16(out, pos) != 41) {
                val ttl = (u16(out, pos + 4).toLong() shl 16) or u16(out, pos + 6).toLong()
                if (ttl > maxTtl) { put16(out, pos + 4, maxTtl ushr 16); put16(out, pos + 6, maxTtl and 0xffff) }
            }
            pos += 10 + u16(out, pos + 8)
            if (pos > out.size) return response
        }
        return out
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
