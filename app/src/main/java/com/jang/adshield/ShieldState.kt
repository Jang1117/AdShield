package com.jang.adshield

import android.content.Context
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicLong

object ShieldState {
    @Volatile var active = false
    @Volatile var error: String? = null
    @Volatile var rules = DomainRules(emptySet(), emptySet())
    val queries = AtomicLong()
    val blocked = AtomicLong()
    val failed = AtomicLong()
    val pauseUntil = AtomicLong()
    val resumedAt = AtomicLong()
    private val recent = java.util.concurrent.ConcurrentLinkedDeque<String>()

    fun paused(now: Long = SystemClock.elapsedRealtime()) = pauseUntil.get() > now
    fun remainingSeconds() = ((pauseUntil.get() - SystemClock.elapsedRealtime()).coerceAtLeast(0) + 999) / 1000
    fun recentlyResumed(now: Long = SystemClock.elapsedRealtime()) = resumedAt.get() != 0L && now - resumedAt.get() < 300_000

    fun noteBlocked(domain: String) {
        recent.remove(domain)
        recent.addFirst(domain)
        while (recent.size > 20) recent.pollLast()
    }
    fun recentBlocked(): List<String> = recent.toList()
    fun clearRecent() = recent.clear()

    @Synchronized fun allow(context: Context, domain: String) {
        val host = DomainRules.normalize(domain) ?: return
        val prefs = context.getSharedPreferences("rules", Context.MODE_PRIVATE)
        val lines = prefs.getString("allowed", "")!!.lineSequence().map(String::trim).filter { it.isNotEmpty() }.toMutableList()
        if (host !in lines) lines += host
        prefs.edit().putString("allowed", lines.joinToString("\n")).apply()
        reload(context)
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
