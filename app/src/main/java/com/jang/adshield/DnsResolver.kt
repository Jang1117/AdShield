package com.jang.adshield

import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** 허용된 조회를 실제로 보내는 대상(암호화 DNS 서버 하나). */
interface DnsUpstream {
    val name: String
    fun resolve(query: DnsPacket.Query): ByteArray
    fun close()
}

/**
 * 캐시, 같은 질문의 동시 조회 합치기, 서버 장애 시 자동 전환을 맡는다.
 * [upstreams]의 첫 번째가 사용자가 고른 서버이고 나머지는 대체 서버다. 2번 연속 실패한 서버는 30초 건너뛰고,
 * 대체 서버를 쓰는 중에도 5분마다 첫 번째 서버를 다시 시도한다.
 */
class DnsResolver(
    private val upstreams: List<DnsUpstream>,
    private val cache: DnsCache = DnsCache(),
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val onNotice: (String?) -> Unit = {},
) {
    init { require(upstreams.isNotEmpty()) }
    private val inflight = ConcurrentHashMap<String, CompletableFuture<ByteArray>>()
    private val failures = IntArray(upstreams.size)
    private val downUntil = LongArray(upstreams.size)
    private var active = 0
    private var switchedAt = 0L

    fun resolve(query: DnsPacket.Query): ByteArray {
        cache.get(query)?.let { return it }
        val key = cache.key(query)
        val mine = CompletableFuture<ByteArray>()
        val other = inflight.putIfAbsent(key, mine)
        if (other != null) {
            val raw = try { other.get(WAIT_SECONDS, TimeUnit.SECONDS) }
            catch (e: ExecutionException) { throw (e.cause as? Exception) ?: IOException(e) }
            catch (e: TimeoutException) { throw IOException("같은 질문의 조회가 지연되고 있습니다.") }
            if (raw.size > query.udpLimit) throw IOException("응답이 질문자의 UDP 한도를 넘습니다.")
            return DnsPacket.answerFor(query, raw)
        }
        try {
            val raw = ask(query)
            cache.put(query, raw)
            mine.complete(raw)
            return raw
        } catch (e: Exception) {
            mine.completeExceptionally(e)
            throw e
        } finally {
            inflight.remove(key)
        }
    }

    private fun ask(query: DnsPacket.Query): ByteArray {
        val order = synchronized(this) { ordered() }
        var last: Exception? = null
        for (index in order) {
            try {
                val answer = upstreams[index].resolve(query)
                succeeded(index)
                return answer
            } catch (e: Exception) {
                failed(index)
                last = e
            }
        }
        onNotice("DNS 서버에 연결할 수 없습니다. 네트워크 상태를 확인하세요.")
        throw last ?: IOException("사용할 DNS 서버가 없습니다.")
    }

    /** 건너뛰기로 표시되지 않은 서버를 선호 순서대로. 모두 표시됐다면 전부 시도한다. */
    private fun ordered(): List<Int> {
        val time = now()
        val preferred = if (active != 0 && time - switchedAt > RETRY_PRIMARY_MS) 0 else active
        val all = listOf(preferred) + upstreams.indices.filter { it != preferred }
        return all.filter { downUntil[it] <= time }.ifEmpty { all }
    }

    private fun succeeded(index: Int) {
        synchronized(this) {
            failures[index] = 0
            downUntil[index] = 0
            if (index != active) { active = index; switchedAt = now() }
        }
        onNotice(if (index == 0) null else "${upstreams[0].name} 응답 없음 → ${upstreams[index].name} 사용 중")
    }

    private fun failed(index: Int) {
        synchronized(this) {
            if (++failures[index] >= 2) downUntil[index] = now() + DOWN_MS
        }
    }

    fun close() {
        upstreams.forEach { runCatching { it.close() } }
        cache.clear()
    }

    private companion object {
        const val WAIT_SECONDS = 15L
        const val DOWN_MS = 30_000L
        const val RETRY_PRIMARY_MS = 300_000L
    }
}
