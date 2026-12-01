package com.jang.adshield

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class DnsPacketTest {
    private fun packet(domain: String = "ads.example.com", type: Int = 1): ByteArray {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        out.writeShort(0x1234); out.writeShort(0x0100); out.writeShort(1)
        repeat(3) { out.writeShort(0) }
        domain.split('.').forEach { out.writeByte(it.length); out.writeBytes(it) }
        out.writeByte(0); out.writeShort(type); out.writeShort(1)
        val dns = bytes.toByteArray()
        val ip = ByteArray(28 + dns.size)
        ip[0] = 0x45; ip[2] = (ip.size ushr 8).toByte(); ip[3] = ip.size.toByte(); ip[8] = 64; ip[9] = 17
        byteArrayOf(10, 73, 0, 1).copyInto(ip, 12)
        DnsPacket.resolver.copyInto(ip, 16)
        ip[20] = 0x42; ip[21] = 0x12; ip[23] = 53
        ip[24] = ((dns.size + 8) ushr 8).toByte(); ip[25] = (dns.size + 8).toByte()
        dns.copyInto(ip, 28)
        return ip
    }

    @Test fun parsesAAndAAAAQueries() {
        assertEquals("ads.example.com", DnsPacket.parse(packet())!!.domain)
        assertEquals(512, DnsPacket.parse(packet())!!.udpLimit)
        assertEquals("example.com", DnsPacket.parse(packet("EXAMPLE.com", 28))!!.domain)
    }

    @Test fun boundsEdnsPayloadAndRejectsMalformedAdditionalRecords() {
        val original = packet()
        val edns = original + byteArrayOf(0, 0, 41, 4, 0xd0.toByte(), 0, 0, 0, 0, 0, 0)
        edns[3] = edns.size.toByte()
        edns[25] = (edns.size - 20).toByte()
        edns[39] = 1
        assertEquals(1232, DnsPacket.parse(edns)!!.udpLimit)
        assertNull(DnsPacket.parse(edns.copyOf().apply { this[lastIndex] = 1 }))
        assertNull(DnsPacket.parse(edns.copyOf().apply { this[39] = 2 }))
    }

    @Test fun rejectsFragmentsBadLengthsAndOtherTraffic() {
        assertNull(DnsPacket.parse(packet().apply { this[6] = 0x20 }))
        assertNull(DnsPacket.parse(packet().apply { this[7] = 1 }))
        assertNull(DnsPacket.parse(packet().apply { this[9] = 6 }))
        assertNull(DnsPacket.parse(packet().apply { this[19] = 3 }))
        assertNull(DnsPacket.parse(packet().apply { this[23] = 80 }))
        assertNull(DnsPacket.parse(packet().apply { this[25] = 0 }))
        assertNull(DnsPacket.parse(packet().copyOf(30)))
        assertNull(DnsPacket.parse(packet().apply { this[40] = 0xc0.toByte() }))
        assertNull(DnsPacket.parse(packet().apply { this[33] = 2 }))
    }

    @Test fun syntheticAnswerHasConsistentCountsAndOriginalQuestion() {
        val query = DnsPacket.parse(packet())!!
        val answer = DnsPacket.error(query, 3)
        assertEquals(0x81, answer[2].toInt() and 255)
        assertEquals(0x83, answer[3].toInt() and 255)
        assertTrue((6..11).all { answer[it].toInt() == 0 })
        assertTrue(DnsPacket.matches(query, answer))
        assertFalse(DnsPacket.matches(query, answer.copyOf().apply { this[0] = 0 }))
        assertFalse(DnsPacket.matches(query, answer.copyOf().apply { this[13] = 'x'.code.toByte() }))
        assertEquals(2, DnsPacket.error(query, 2)[3].toInt() and 15)
    }

    @Test fun replySwapsEndpointsAndHasValidChecksums() {
        val query = DnsPacket.parse(packet())!!
        val dns = DnsPacket.error(query, 3)
        val reply = DnsPacket.reply(query, dns)
        assertArrayEquals(query.ip.copyOfRange(16, 20), reply.copyOfRange(12, 16))
        assertArrayEquals(query.ip.copyOfRange(12, 16), reply.copyOfRange(16, 20))
        assertArrayEquals(byteArrayOf(0, 53, 0x42, 0x12), reply.copyOfRange(20, 24))
        assertArrayEquals(dns, reply.copyOfRange(28, reply.size))
        assertEquals(65535, sum(reply.copyOfRange(0, 20)))
        val pseudo = reply.copyOfRange(12, 20) + byteArrayOf(0, 17, reply[24], reply[25])
        assertEquals(65535, sum(pseudo + reply.copyOfRange(20, reply.size)))
    }

    @Test fun malformedInputsNeverEscapeParser() {
        val random = java.util.Random(4)
        repeat(3000) {
            val data = ByteArray(random.nextInt(600))
            random.nextBytes(data)
            DnsPacket.parse(data)
        }
        val valid = packet()
        for (size in valid.indices) DnsPacket.parse(valid.copyOf(size))
    }

    private fun bytes(vararg v: Int) = v.map { it.toByte() }.toByteArray()

    @Test fun capTtlLowersAnswerButKeepsOptFlags() {
        val response = bytes(
            0x12, 0x34, 0x81, 0x80, 0, 1, 0, 1, 0, 0, 0, 1,
            1, 'a'.code, 3, 'c'.code, 'o'.code, 'm'.code, 0, 0, 1, 0, 1,
            0xc0, 12, 0, 1, 0, 1, 0, 0, 1, 0x2c, 0, 4, 1, 2, 3, 4,
            0, 0, 41, 0x10, 0, 0, 0, 0x80, 0, 0, 0
        )
        val capped = DnsPacket.capTtl(response, 5)
        assertArrayEquals(bytes(0, 0, 0, 5), capped.copyOfRange(29, 33))
        assertArrayEquals(response.copyOfRange(44, 48), capped.copyOfRange(44, 48))
    }

    @Test fun capTtlReturnsMalformedInputUnchanged() {
        val broken = bytes(0x12, 0x34, 0x81, 0x80, 0, 1, 0, 1, 0, 0, 0, 0, 1, 'a'.code)
        assertArrayEquals(broken, DnsPacket.capTtl(broken, 5))
        assertArrayEquals(ByteArray(10), DnsPacket.capTtl(ByteArray(10), 5))
    }

    @Test fun capTtlKeepsLowTtlUnchanged() {
        val response = bytes(
            0x12, 0x34, 0x81, 0x80, 0, 1, 0, 1, 0, 0, 0, 0,
            1, 'a'.code, 3, 'c'.code, 'o'.code, 'm'.code, 0, 0, 1, 0, 1,
            0xc0, 12, 0, 1, 0, 1, 0, 0, 0, 3, 0, 4, 1, 2, 3, 4
        )
        val capped = DnsPacket.capTtl(response, 5)
        assertArrayEquals(bytes(0, 0, 0, 3), capped.copyOfRange(29, 33))
    }

    @Test fun capTtlHandlesMultipleRecordsAndAuthorities() {
        val response = bytes(
            0x12, 0x34, 0x81, 0x80, 0, 1, 0, 2, 0, 1, 0, 0,
            1, 'a'.code, 3, 'c'.code, 'o'.code, 'm'.code, 0, 0, 1, 0, 1,
            0xc0, 12, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, 1, 2, 3, 4,
            0xc0, 12, 0, 1, 0, 1, 0, 0, 1, 0, 0, 4, 5, 6, 7, 8,
            0xc0, 14, 0, 2, 0, 1, 0, 0, 2, 0, 0, 4, 1, 2, 3, 4
        )
        val capped = DnsPacket.capTtl(response, 5)
        assertArrayEquals(bytes(0, 0, 0, 5), capped.copyOfRange(29, 33))
        assertArrayEquals(bytes(0, 0, 0, 5), capped.copyOfRange(45, 49))
        assertArrayEquals(bytes(0, 0, 0, 5), capped.copyOfRange(61, 65))
    }

    private fun sum(data: ByteArray): Int {
        var sum = 0
        for (i in data.indices step 2) sum += ((data[i].toInt() and 255) shl 8) +
            if (i + 1 < data.size) data[i + 1].toInt() and 255 else 0
        while (sum ushr 16 != 0) sum = (sum and 65535) + (sum ushr 16)
        return sum
    }
}
