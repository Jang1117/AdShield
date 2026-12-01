package com.jang.adshield

import org.junit.Assert.*
import org.junit.Test

class YouTubeSkipTest {
    @Test fun matchesExactSkipLabelsOnly() {
        assertTrue(YouTubeSkipService.matchesSkipLabel("건너뛰기"))
        assertTrue(YouTubeSkipService.matchesSkipLabel("광고 건너뛰기"))
        assertTrue(YouTubeSkipService.matchesSkipLabel("광고 스킵"))
        assertTrue(YouTubeSkipService.matchesSkipLabel("  Skip  "))
        assertTrue(YouTubeSkipService.matchesSkipLabel("SKIP AD"))
        assertTrue(YouTubeSkipService.matchesSkipLabel("Skip Ads"))
        assertTrue(YouTubeSkipService.matchesSkipLabel("Skip Advertisement"))
    }

    @Test fun rejectsNonExactOrPartialLabels() {
        assertFalse(YouTubeSkipService.matchesSkipLabel("이 영상은 건너뛰기 좋아요"))
        assertFalse(YouTubeSkipService.matchesSkipLabel("5초 후 건너뛰기"))
        assertFalse(YouTubeSkipService.matchesSkipLabel("건너뛰기 5초 전"))
        assertFalse(YouTubeSkipService.matchesSkipLabel("skip to next"))
        assertFalse(YouTubeSkipService.matchesSkipLabel("skip intro"))
        assertFalse(YouTubeSkipService.matchesSkipLabel(null))
        assertFalse(YouTubeSkipService.matchesSkipLabel(""))
        assertFalse(YouTubeSkipService.matchesSkipLabel("   "))
    }

    @Test fun skipIdsAreValidAndDistinct() {
        assertTrue(YouTubeSkipService.SKIP_IDS.isNotEmpty())
        assertEquals(YouTubeSkipService.SKIP_IDS.size, YouTubeSkipService.SKIP_IDS.distinct().size)
        for (id in YouTubeSkipService.SKIP_IDS) {
            assertTrue("ID must start with package prefix: $id", id.startsWith("com.google.android.youtube:id/"))
        }
    }

    @Test fun skipLabelsAreNormalizedAndDistinct() {
        assertTrue(YouTubeSkipService.SKIP_LABELS.isNotEmpty())
        assertEquals(YouTubeSkipService.SKIP_LABELS.size, YouTubeSkipService.SKIP_LABELS.distinct().size)
        for (label in YouTubeSkipService.SKIP_LABELS) {
            assertEquals(label.trim().lowercase(), label)
        }
    }
}
