package com.jang.adshield

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class DnsResolverTest {
    private fun name(out: DataOutputStream, domain: String) {
        domain.split('.').forEach { out.writeByte(it.length); out.writeBytes(it) }; out.writeByte(0)
    }

    fun query(domain: String = "ads.example.com", type: Int = 1, id: Int = 0x1234): DnsPacket.Query {
        val bytes = ByteArrayOutputStream(); val out = DataOutputStream(bytes)
        out.writeShort(id); out.writeShort(0x0100); out.writeShort(1); repeat(3) { out.writeShort(0) }
        name(out, domain); out.writeShort(type); out.writeShort(1)
        val dns = bytes.toByteArray()
        return DnsPacket.Query(ByteArray(28), dns, domain, dns.size, 512)
    }

    /** 질문을 되풀이하고 [records] 개의 A 레코드(또는 [cname]이 있으면 CNAME)를 붙인 응답. */
    fun answer(query: DnsPacket.Query, ttl: Long = 60, cname: String? = null, rcode: Int = 0, records: Int = 1): ByteArray {
        val bytes = ByteArrayOutputStream(); val out = DataOutputStream(bytes)
        out.write(query.dns, 0, query.questionEnd)
        val n = if (rcode == 0) records else 0
        val header = bytes.toByteArray()
        header[2] = 0x81.toByte(); header[3] = (0x80 or rcode).toByte(); header[7] = n.toByte()
        val body = ByteArrayOutputStream(); val o = DataOutputStream(body)
        repeat(n) {
            o.writeShort(0xc00c)
            if (cname != null) { o.writeShort(5); o.writeShort(1); o.writeInt(ttl.toInt())
                val t = ByteArrayOutputStream(); name(DataOutputStream(t), cname); o.writeShort(t.size()); o.write(t.toByteArray()) }
            else { o.writeShort(1); o.writeShort(1); o.writeInt(ttl.toInt()); o.writeShort(4); o.write(byteArrayOf(1, 2, 3, 4)) }
        }
        return header + body.toByteArray()
    }

    class Fake(override val name: String, val handler: (DnsPacket.Query) -> ByteArray) : DnsUpstream {
        val calls = AtomicInteger()
        override fun resolve(query: DnsPacket.Query): ByteArray { calls.incrementAndGet(); return handler(query) }
        override fun close() {}
    }

    @Test fun cachesAnswersAndRewritesIdAndRemainingTtl() {
        var clock = 0L
        val up = Fake("A") { answer(it, ttl = 60) }
        val resolver = DnsResolver(listOf(up), DnsCache(now = { clock }), now = { clock })
        resolver.resolve(query(id = 1))
        clock = 20_500
        val second = resolver.resolve(query(id = 0x4242))
        assertEquals(1, up.calls.get())
        assertEquals(0x42.toByte(), second[0]); assertEquals(0x42.toByte(), second[1])
        assertEquals(40L, DnsPacket.minAnswerTtl(second))
        clock = 61_000
        resolver.resolve(query(id = 3))
        assertEquals(2, up.calls.get())
    }

    @Test fun doesNotCacheErrorsOrZeroTtlAndKeepsTypesApart() {
        val up = Fake("A") { answer(it, rcode = 2) }
        val resolver = DnsResolver(listOf(up))
        resolver.resolve(query()); resolver.resolve(query())
        assertEquals(2, up.calls.get())
        val zero = Fake("Z") { answer(it, ttl = 0) }
        val r2 = DnsResolver(listOf(zero)); r2.resolve(query()); r2.resolve(query())
        assertEquals(2, zero.calls.get())
        val ok = Fake("O") { answer(it, ttl = 30) }
        val r3 = DnsResolver(listOf(ok)); r3.resolve(query(type = 1)); r3.resolve(query(type = 28)); r3.resolve(query(type = 1))
        assertEquals(2, ok.calls.get())
    }

    @Test fun capsLongTtlAndKeepsNegativeAnswersBriefly() {
        assertEquals(300L, DnsCache.ttlSeconds(answer(query(), ttl = 86400)))
        assertEquals(DnsCache.NEGATIVE_TTL_SECONDS, DnsCache.ttlSeconds(answer(query(), rcode = 3)))
        assertEquals(DnsCache.NEGATIVE_TTL_SECONDS, DnsCache.ttlSeconds(answer(query(), records = 0)))
        assertEquals(0L, DnsCache.ttlSeconds(answer(query(), rcode = 2)))
    }

    @Test fun cacheEvictsOldestBeyondLimit() {
        val cache = DnsCache(maxEntries = 3)
        repeat(5) { i -> val q = query("h$i.example.com"); cache.put(q, answer(q)) }
        assertEquals(3, cache.size())
        assertNull(cache.get(query("h0.example.com")))
        assertNotNull(cache.get(query("h4.example.com")))
    }

    @Test fun mergesConcurrentIdenticalQueries() {
        val release = CountDownLatch(1)
        val up = Fake("A") { release.await(5, TimeUnit.SECONDS); answer(it) }
        val resolver = DnsResolver(listOf(up))
        val pool = Executors.newFixedThreadPool(16)
        val results = (0 until 16).map { i -> pool.submit<ByteArray> { resolver.resolve(query(id = 100 + i)) } }
        Thread.sleep(300); release.countDown()
        results.forEachIndexed { i, f ->
            val r = f.get(10, TimeUnit.SECONDS)
            assertEquals(100 + i, ((r[0].toInt() and 255) shl 8) or (r[1].toInt() and 255))
        }
        pool.shutdownNow()
        assertEquals(1, up.calls.get())
    }

    @Test fun propagatesFailureToWaitersAndRecovers() {
        var fail = true
        val up = Fake("A") { if (fail) throw IOException("down") else answer(it) }
        val resolver = DnsResolver(listOf(up))
        try { resolver.resolve(query()); fail("expected failure") } catch (_: IOException) { }
        fail = false
        assertNotNull(resolver.resolve(query()))
    }

    @Test fun failsOverAndReturnsToPrimary() {
        var clock = 0L
        var primaryUp = false
        val notices = mutableListOf<String?>()
        val a = Fake("Cloudflare") { if (primaryUp) answer(it) else throw IOException("down") }
        val b = Fake("Google") { answer(it) }
        val resolver = DnsResolver(listOf(a, b), DnsCache(now = { clock }), now = { clock }) { notices += it }
        resolver.resolve(query("one.example.com"))
        assertEquals("Cloudflare 응답 없음 → Google 사용 중", notices.last())
        // 두 번 실패하면 30초간 건너뛴다
        resolver.resolve(query("two.example.com"))
        val callsAfterTwo = a.calls.get()
        resolver.resolve(query("three.example.com"))
        assertEquals(callsAfterTwo, a.calls.get())
        // 5분 뒤 기본 서버가 살아 있으면 돌아온다
        primaryUp = true; clock = 400_000
        resolver.resolve(query("four.example.com"))
        assertNull(notices.last())
        val before = a.calls.get()
        resolver.resolve(query("five.example.com"))
        assertEquals(before + 1, a.calls.get())
    }

    @Test fun reportsWhenEveryServerFails() {
        val notices = mutableListOf<String?>()
        val resolver = DnsResolver(listOf(Fake("A") { throw IOException("x") }, Fake("B") { throw IOException("y") }),
            onNotice = { notices += it })
        try { resolver.resolve(query()); fail("expected failure") } catch (_: IOException) { }
        assertTrue(notices.last()!!.contains("연결할 수 없습니다"))
    }

    @Test fun detectsCloakedCnameTargetsThroughCompression() {
        val q = query("metrics.shop.example")
        val response = answer(q, cname = "tracker.adnetwork.com")
        assertEquals(listOf("tracker.adnetwork.com"), DnsPacket.cnameTargets(response))
        val rules = DomainRules(setOf("adnetwork.com"), emptySet())
        assertTrue(DnsPacket.cnameTargets(response).any { rules.blocks(it) })
        assertEquals(emptyList<String>(), DnsPacket.cnameTargets(answer(q)))
        assertEquals(emptyList<String>(), DnsPacket.cnameTargets(response.copyOf(response.size - 5)))
    }

    @Test fun cnameLoopsDoNotHang() {
        val q = query("a.example.com")
        val response = answer(q, cname = "b.example.com")
        // CNAME RDATA를 자기 자신을 가리키는 압축 포인터로 바꾼다
        val at = response.size - 15
        response[at] = 0xc0.toByte(); response[at + 1] = at.toByte()
        assertEquals(emptyList<String>(), DnsPacket.cnameTargets(response.copyOf(at + 2)))
    }

    @Test fun privateDnsWarningOnlyForStrictMode() {
        assertNull(PrivateDns.warning(PrivateDns.Status("off", null)))
        assertNull(PrivateDns.warning(PrivateDns.Status("opportunistic", null)))
        assertTrue(PrivateDns.warning(PrivateDns.Status("hostname", "dns.google"))!!.contains("dns.google"))
    }

    @Test fun fallbackOrderSkipsAdGuardUnlessChosen() {
        val cloudflare = DohServer.byId("cloudflare")
        assertEquals(listOf("cloudflare", "google"), DohServer.withFallbacks(cloudflare, true).map { it.id })
        assertEquals(listOf("cloudflare"), DohServer.withFallbacks(cloudflare, false).map { it.id })
        assertEquals(listOf("adguard", "cloudflare", "google"), DohServer.withFallbacks(DohServer.byId("adguard"), true).map { it.id })
    }
}
