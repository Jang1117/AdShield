package com.jang.adshield

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class RecentBlockedTest {
    @Before fun setUp() {
        ShieldState.clearRecent()
    }

    @Test fun noteBlockedRecordsUpTo20Items() {
        for (i in 1..25) {
            ShieldState.noteBlocked("domain$i.com")
        }
        val recent = ShieldState.recentBlocked()
        assertEquals(20, recent.size)
        // Most recent should be at the head
        assertEquals("domain25.com", recent.first())
        assertEquals("domain6.com", recent.last())
        assertFalse(recent.contains("domain1.com"))
        assertFalse(recent.contains("domain5.com"))
    }

    @Test fun noteBlockedMovesDuplicateToFront() {
        ShieldState.noteBlocked("first.com")
        ShieldState.noteBlocked("second.com")
        ShieldState.noteBlocked("first.com")

        val recent = ShieldState.recentBlocked()
        assertEquals(listOf("first.com", "second.com"), recent)
    }

    @Test fun clearRecentEmptiesList() {
        ShieldState.noteBlocked("example.com")
        assertEquals(1, ShieldState.recentBlocked().size)
        ShieldState.clearRecent()
        assertTrue(ShieldState.recentBlocked().isEmpty())
    }
}
