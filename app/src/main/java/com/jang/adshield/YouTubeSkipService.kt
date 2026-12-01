package com.jang.adshield

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class YouTubeSkipService : AccessibilityService() {
    private var lastClick = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.packageName != YOUTUBE || !SkipSettings.enabled(this)) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastClick < 1000) return
        val root = rootInActiveWindow ?: return
        try {
            val button = findSkipButton(root) ?: return
            try {
                if (click(button)) {
                    lastClick = now
                    SkipSettings.countSkip(this)
                }
            } finally {
                release(button)
            }
        } finally {
            release(root)
        }
    }

    override fun onInterrupt() {}

    private fun findSkipButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        // 1순위: 알려진 유튜브 건너뛰기 버튼 View ID
        for (id in SKIP_IDS) {
            val matched = root.findAccessibilityNodeInfosByViewId(id)
            for (info in matched) {
                if (info.isVisibleToUser) {
                    matched.filter { it != info }.forEach { release(it) }
                    return info
                }
                release(info)
            }
        }

        // 2순위: 정확히 일치하는 건너뛰기 텍스트/설명을 가진 노드 검색 (BFS 탐색)
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited++ < MAX_NODES) {
            val node = queue.removeFirst()
            if (node != root && node.isVisibleToUser && (matchesSkipLabel(node.text) || matchesSkipLabel(node.contentDescription))) {
                while (queue.isNotEmpty()) {
                    val remaining = queue.removeFirst()
                    if (remaining != root) release(remaining)
                }
                return node
            }
            val count = node.childCount
            for (i in 0 until count) {
                val child = node.getChild(i)
                if (child != null) queue.add(child)
            }
            if (node != root) release(node)
        }
        while (queue.isNotEmpty()) {
            val remaining = queue.removeFirst()
            if (remaining != root) release(remaining)
        }
        return null
    }

    private fun click(node: AccessibilityNodeInfo): Boolean {
        if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        var parent = node.parent
        var depth = 0
        while (parent != null && depth < 4) {
            if (parent.isClickable && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                release(parent)
                return true
            }
            val next = parent.parent
            release(parent)
            parent = next
            depth++
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun release(node: AccessibilityNodeInfo?) {
        if (node == null) return
        if (Build.VERSION.SDK_INT < 33) {
            try { node.recycle() } catch (_: Exception) {}
        }
    }

    companion object {
        const val YOUTUBE = "com.google.android.youtube"
        const val MAX_NODES = 300

        val SKIP_IDS = listOf(
            "com.google.android.youtube:id/skip_ad_button",
            "com.google.android.youtube:id/skip_ad_button_text",
            "com.google.android.youtube:id/modern_skip_ad_button",
            "com.google.android.youtube:id/modern_skip_ad_button_text",
            "com.google.android.youtube:id/ad_skip_button",
            "com.google.android.youtube:id/ad_skip_button_modern",
            "com.google.android.youtube:id/skip_button",
            "com.google.android.youtube:id/subskip_ad_button"
        )

        val SKIP_LABELS = listOf(
            "건너뛰기",
            "광고 건너뛰기",
            "광고 스킵",
            "skip",
            "skip ad",
            "skip ads",
            "skip advertisement"
        )

        /** 문구는 공백 제거·소문자 변환 후 정확히 일치할 때만 허용합니다 (영상 제목이나 댓글의 일반 글에 오반응 방지). */
        fun matchesSkipLabel(text: CharSequence?): Boolean =
            text?.toString()?.trim()?.lowercase()?.let { it in SKIP_LABELS } ?: false
    }
}
