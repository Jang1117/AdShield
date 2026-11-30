package com.jang.adshield

import android.content.Context
import android.util.AtomicFile
import java.io.File

object FilterRepository {
    const val SOURCE = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"
    const val KOREAN_SOURCE = "https://raw.githubusercontent.com/yous/YousList/master/hosts.txt"
    private data class Source(val id: String, val label: String, val url: String, val filename: String, val minimum: Int)
    private val sources = listOf(
        Source("stevenblack", "StevenBlack", SOURCE, "downloaded-hosts.txt", 1000),
        Source("youslist", "YousList", KOREAN_SOURCE, "downloaded-hosts-youslist.txt", 100),
    )
    @Volatile private var cached: Set<String>? = null
    @Volatile var busy = false
    private val refreshLock = Any()
    private fun file(context: Context, source: Source) = AtomicFile(File(context.filesDir, source.filename))

    @Synchronized fun cachedDomains(context: Context): Set<String> {
        cached?.let { return it }
        val loaded = sources.flatMap { source ->
            try { file(context, source).openRead().bufferedReader().use { parseHosts(it.readText()) } }
            catch (_: Exception) { emptySet() }
        }.toSet()
        cached = loaded
        return loaded
    }

    /** Only hosts sinkhole entries, never arbitrary URLs or Adblock syntax. */
    fun parseHosts(text: String): Set<String> {
        val domains = mutableSetOf<String>()
        for (line in text.lineSequence()) {
            val tokens = line.substringBefore('#').trim().split(Regex("\\s+"))
            if (tokens.size < 2 || tokens[0] !in setOf("0.0.0.0", "127.0.0.1", "::")) continue
            for (token in tokens.drop(1)) {
                val domain = DomainRules.normalize(token) ?: continue
                if (domain.endsWith(".localhost") || domain == "localhost.localdomain") continue
                domains += domain
                check(domains.size <= 500000) { "필터 항목이 너무 많습니다." }
            }
        }
        return domains
    }

    fun refresh(context: Context) = refresh(context) { url -> RemoteFiles.get(url, 10 * 1024 * 1024) }

    internal fun refresh(context: Context, fetch: (String) -> ByteArray) = synchronized(refreshLock) {
        busy = true
        val prefs = context.getSharedPreferences("maintenance", Context.MODE_PRIVATE)
        prefs.edit().putLong("filter_attempt", System.currentTimeMillis()).apply()
        try {
            val errors = mutableListOf<String>()
            for (source in sources) {
                try {
                    val bytes = fetch(source.url)
                    check(bytes.size <= 10 * 1024 * 1024) { "필터 파일이 너무 큽니다." }
                    val domains = parseHosts(bytes.toString(Charsets.UTF_8))
                    check(domains.size >= source.minimum) { "유효한 필터가 부족합니다." }
                    synchronized(this) {
                        val atomic = file(context, source)
                        val stream = atomic.startWrite()
                        try { stream.write(bytes); atomic.finishWrite(stream) }
                        catch (e: Exception) { atomic.failWrite(stream); throw e }
                        cached = null
                    }
                    prefs.edit().putLong("filter_success_${source.id}", System.currentTimeMillis())
                        .putInt("filter_count_${source.id}", domains.size).apply()
                } catch (e: Exception) {
                    errors += "${source.label}: ${e.localizedMessage ?: "갱신 실패"}"
                }
            }
            ShieldState.reload(context)
            prefs.edit().putInt("filter_count", cachedDomains(context).size).apply()
            check(errors.isEmpty()) { errors.joinToString(" / ") }
            prefs.edit().putLong("filter_success", System.currentTimeMillis()).remove("filter_error").apply()
        } catch (e: Exception) {
            prefs.edit().putString("filter_error", e.localizedMessage ?: "필터 갱신 실패").apply()
            throw e
        } finally { busy = false }
    }
}
