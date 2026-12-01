package com.jang.adshield

/** Bounded process memory only. Tokens invalidate late responses after clear, stop or restart. */
class DnsQueryLog(private val capacity: Int = 200) {
    enum class Decision { BLOCKED, ALLOWED, PAUSED, ERROR }
    data class Entry(val id: Long, val domain: String, val decision: Decision, val timeMillis: Long,
                     val durationMillis: Long, val queryType: Int, val responseCode: Int)
    class Ticket internal constructor(internal val session: Long, internal val revision: Long)
    private val entries = java.util.ArrayDeque<Entry>()
    private var session = 0L
    private var revision = 0L
    private var sequence = 0L
    private var active = false
    private var enabled = true

    init { require(capacity > 0) }
    @Synchronized fun startSession(): Long {
        session++; revision++; active = true; entries.clear()
        return session
    }
    @Synchronized fun endSession(id: Long) {
        if (id == session) { active = false; revision++; entries.clear() }
    }
    @Synchronized fun clear() { revision++; entries.clear() }
    @Synchronized fun setEnabled(value: Boolean) {
        if (enabled != value) { enabled = value; revision++; entries.clear() }
    }
    @Synchronized fun isEnabled() = enabled
    @Synchronized fun version() = revision
    @Synchronized fun ticket(id: Long): Ticket? =
        if (enabled && active && id == session) Ticket(session, revision) else null
    @Synchronized fun record(ticket: Ticket?, domain: String, decision: Decision, timeMillis: Long,
                             durationMillis: Long, queryType: Int, responseCode: Int) {
        if (ticket == null || !enabled || !active || ticket.session != session || ticket.revision != revision) return
        entries.addLast(Entry(++sequence, domain, decision, timeMillis, durationMillis.coerceAtLeast(0), queryType, responseCode))
        while (entries.size > capacity) entries.removeFirst()
    }
    @Synchronized fun snapshot(): List<Entry> = entries.toList().asReversed()
}
