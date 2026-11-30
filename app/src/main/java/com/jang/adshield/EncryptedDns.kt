package com.jang.adshield

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

/** Pinned bootstrap IPs avoid resolving our resolver through its own tunnel. TLS verifies its hostname. */
class EncryptedDns(protect: (Socket) -> Boolean) {
    private val callLock = Any()
    private var closed = false
    private val calls = mutableSetOf<okhttp3.Call>()
    private val client = OkHttpClient.Builder()
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                check(hostname == "cloudflare-dns.com")
                return listOf(InetAddress.getByAddress(byteArrayOf(1, 1, 1, 1)), InetAddress.getByAddress(byteArrayOf(1, 0, 0, 1)))
            }
        })
        .socketFactory(object : SocketFactory() {
            private fun boundSocket(local: InetAddress? = null, port: Int = 0): Socket = Socket().also { socket ->
                // Android creates a TCP socket descriptor lazily. Bind before protect(), never connect first.
                socket.bind(java.net.InetSocketAddress(local, port))
                if (!protect(socket)) { socket.close(); error("DNS 소켓을 보호할 수 없습니다.") }
            }
            override fun createSocket(): Socket = boundSocket()
            override fun createSocket(h: String, p: Int) = createSocket().apply { connect(java.net.InetSocketAddress(h, p)) }
            override fun createSocket(a: InetAddress, p: Int) = createSocket().apply { connect(java.net.InetSocketAddress(a, p)) }
            override fun createSocket(h: String, p: Int, l: InetAddress, lp: Int) = boundSocket(l, lp).apply {
                connect(java.net.InetSocketAddress(h, p))
            }
            override fun createSocket(a: InetAddress, p: Int, l: InetAddress, lp: Int) = boundSocket(l, lp).apply {
                connect(java.net.InetSocketAddress(a, p))
            }
        })
        .connectTimeout(5, TimeUnit.SECONDS).readTimeout(6, TimeUnit.SECONDS).callTimeout(10, TimeUnit.SECONDS)
        .followRedirects(false).build()

    fun resolve(query: DnsPacket.Query): ByteArray {
        val request = Request.Builder().url("https://cloudflare-dns.com/dns-query")
            .header("Accept", "application/dns-message")
            .post(query.dns.toRequestBody("application/dns-message".toMediaType())).build()
        val call = client.newCall(request)
        synchronized(callLock) { check(!closed); calls.add(call) }
        try { return call.execute().use { response ->
            check(response.isSuccessful && response.header("Content-Type")?.substringBefore(';') == "application/dns-message") {
                "DoH HTTP ${response.code} (${response.header("Content-Type")})"
            }
            val body = response.body ?: error("DNS 응답이 없습니다.")
            val bytes = body.byteStream().readBounded(65535)
            check(bytes.size <= query.udpLimit) { "DoH 응답 크기 ${bytes.size} > ${query.udpLimit}" }
            check(DnsPacket.matches(query, bytes)) { "DoH 응답 질문 또는 ID 불일치" }
            bytes
        } } finally { synchronized(callLock) { calls.remove(call) } }
    }

    fun close() {
        val pending = synchronized(callLock) { closed = true; calls.toList().also { calls.clear() } }
        // Closing TLS may write close_notify. Service lifecycle callbacks run on the main thread.
        Thread({
            pending.forEach { it.cancel() }
            client.connectionPool.evictAll()
        }, "adshield-doh-close").start()
    }
}
