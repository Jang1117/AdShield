package com.jang.adshield

import android.content.Context
import android.util.AtomicFile
import java.io.File

object FilterRepository {
    const val SOURCE = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"
    @Volatile private var cached: Set<String>? = null
    @Volatile var busy = false
    private val refreshLock = Any()
    private fun file(context: Context) = AtomicFile(File(context.filesDir, "downloaded-hosts.txt"))

    @Synchronized fun cachedDomains(context: Context): Set<String> {
        cached?.let { return it }
        val loaded = try {
            file(context).openRead().bufferedReader().use { parseHosts(it.readText()) }
        } catch (_: Exception) { emptySet() }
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

    fun refresh(context: Context) = synchronized(refreshLock) {
        busy = true
        val prefs = context.getSharedPreferences("maintenance", Context.MODE_PRIVATE)
        prefs.edit().putLong("filter_attempt", System.currentTimeMillis()).apply()
        try {
            val text = RemoteFiles.get(SOURCE, 10 * 1024 * 1024).toString(Charsets.UTF_8)
            val domains = parseHosts(text)
            check(domains.size >= 1000) { "유효한 필터가 부족해 이전 목록을 유지합니다." }
            synchronized(this) {
                val atomic = file(context)
                val stream = atomic.startWrite()
                try { stream.write(text.toByteArray(Charsets.UTF_8)); atomic.finishWrite(stream) }
                catch (e: Exception) { atomic.failWrite(stream); throw e }
                cached = domains
            }
            ShieldState.reload(context)
            prefs.edit().putLong("filter_success", System.currentTimeMillis()).putInt("filter_count", domains.size)
                .remove("filter_error").apply()
        } catch (e: Exception) {
            prefs.edit().putString("filter_error", e.localizedMessage ?: "필터 갱신 실패").apply()
            throw e
        } finally { busy = false }
    }
}
