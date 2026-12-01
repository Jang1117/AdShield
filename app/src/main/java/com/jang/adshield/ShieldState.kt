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
    fun paused(now: Long = SystemClock.elapsedRealtime()) = pauseUntil.get() > now
    fun remainingSeconds() = ((pauseUntil.get() - SystemClock.elapsedRealtime()).coerceAtLeast(0) + 999) / 1000
    fun recentlyResumed(now: Long = SystemClock.elapsedRealtime()) = resumedAt.get() != 0L && now - resumedAt.get() < 300_000

    @Synchronized fun reload(context: Context) {
        val prefs = context.getSharedPreferences("rules", Context.MODE_PRIVATE)
        val bundled = listOf("domains.txt", "korean-domains.txt").flatMap { name ->
            context.assets.open(name).bufferedReader().use { DomainRules.parse(it.readText()) }
        }
        val downloaded = FilterRepository.cachedDomains(context)
        rules = DomainRules(bundled + downloaded + DomainRules.parse(prefs.getString("blocked", "")!!),
            DomainRules.parse(prefs.getString("allowed", "")!!))
    }
}
