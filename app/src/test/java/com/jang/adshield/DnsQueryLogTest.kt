package com.jang.adshield

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Executors

class DnsQueryLogTest {
    private fun note(log: DnsQueryLog, ticket: DnsQueryLog.Ticket?, name: String, decision: DnsQueryLog.Decision = DnsQueryLog.Decision.ALLOWED) =
        log.record(ticket, name, decision, 1234, 12, 1, if (decision == DnsQueryLog.Decision.BLOCKED) 3 else 0)

    @Test fun boundsHistoryWithoutLosingDifferentDecisionsForTheSameDomain() {
        val log = DnsQueryLog(3)
        val session = log.startSession()
        note(log, log.ticket(session), "old.example")
        note(log, log.ticket(session), "ads.example", DnsQueryLog.Decision.BLOCKED)
        note(log, log.ticket(session), "ads.example", DnsQueryLog.Decision.PAUSED)
        note(log, log.ticket(session), "bad.example", DnsQueryLog.Decision.ERROR)
        assertEquals(listOf("bad.example", "ads.example", "ads.example"), log.snapshot().map { it.domain })
        assertEquals(listOf(DnsQueryLog.Decision.ERROR, DnsQueryLog.Decision.PAUSED, DnsQueryLog.Decision.BLOCKED), log.snapshot().map { it.decision })
    }

    @Test fun clearingInvalidatesInflightResponsesButAcceptsNewQueries() {
        val log = DnsQueryLog()
        val session = log.startSession()
        val old = log.ticket(session)
        note(log, old, "before.example")
        val revision = log.version()
        log.clear()
        assertTrue(log.version() > revision)
        note(log, old, "late.example")
        assertTrue(log.snapshot().isEmpty())
        note(log, log.ticket(session), "new.example")
        assertEquals("new.example", log.snapshot().single().domain)
    }

    @Test fun oldSessionCannotWriteOrClearReplacementHistory() {
        val log = DnsQueryLog()
        val first = log.startSession()
        val old = log.ticket(first)
        val second = log.startSession()
        note(log, log.ticket(second), "new.example")
        note(log, old, "late.example")
        assertNull(log.ticket(first))
        log.endSession(first)
        assertEquals("new.example", log.snapshot().single().domain)
        log.endSession(second)
        assertTrue(log.snapshot().isEmpty())
        assertNull(log.ticket(second))
    }

    @Test fun disablingClearsAndDoesNotReviveOldQueriesWhenReenabled() {
        val log = DnsQueryLog()
        val session = log.startSession()
        val old = log.ticket(session)
        note(log, old, "before.example")
        log.setEnabled(false)
        assertTrue(log.snapshot().isEmpty()); assertNull(log.ticket(session))
        log.setEnabled(true)
        note(log, old, "late.example")
        assertTrue(log.snapshot().isEmpty())
        note(log, log.ticket(session), "fresh.example")
        assertEquals("fresh.example", log.snapshot().single().domain)
    }

    @Test fun concurrentWritersStayBoundedAndUseUniqueIds() {
        val log = DnsQueryLog(200)
        val session = log.startSession()
        val pool = Executors.newFixedThreadPool(8)
        try {
            val jobs = (1..8).map { worker -> pool.submit {
                repeat(500) { index -> note(log, log.ticket(session), "$worker-$index.example") }
            } }
            jobs.forEach { it.get() }
        } finally { pool.shutdownNow() }
        val entries = log.snapshot()
        assertEquals(200, entries.size)
        assertEquals(200, entries.map { it.id }.toSet().size)
        assertEquals(entries.map { it.id }.sortedDescending(), entries.map { it.id })
    }
}
