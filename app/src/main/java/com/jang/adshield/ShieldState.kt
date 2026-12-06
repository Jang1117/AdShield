package com.jang.adshield

import android.content.Context
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicLong

object ShieldState {
    @Volatile var active = false
    @Volatile var error: String? = null
    /** DNS 서버 장애·자동 전환 안내. 정상이면 null. */
    @Volatile var dnsNotice: String? = null
    @Volatile var rules = DomainRules(emptySet(), emptySet())
    val queries = AtomicLong()
    val blocked = AtomicLong()
    val failed = AtomicLong()
    val pauseUntil = AtomicLong()
    val resumedAt = AtomicLong()
    val queryLog = DnsQueryLog()

    fun paused(now: Long = SystemClock.elapsedRealtime()) = pauseUntil.get() > now
    fun remainingSeconds() = ((pauseUntil.get() - SystemClock.elapsedRealtime()).coerceAtLeast(0) + 999) / 1000
    fun recentlyResumed(now: Long = SystemClock.elapsedRealtime()) = resumedAt.get() != 0L && now - resumedAt.get() < 300_000

    fun configureLogging(context: Context) {
        queryLog.setEnabled(context.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("traffic_logging", true))
    }

    @Synchronized fun reload(context: Context) {
        val prefs = context.getSharedPreferences("rules", Context.MODE_PRIVATE)
        val all = HashSet<String>(128000)
        listOf("domains.txt", "korean-domains.txt").forEach { name ->
            context.assets.open(name).bufferedReader().use {
                all.addAll(DomainRules.parse(it.readText()))
            }
        }
        all.addAll(FilterRepository.cachedDomains(context))
        all.addAll(DomainRules.parse(prefs.getString("blocked", "")!!))
        rules = DomainRules(all, DomainRules.parse(prefs.getString("allowed", "")!!))
    }
}
