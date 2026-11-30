package com.jang.adshield

import java.net.IDN
import java.util.Locale

class DomainRules(blocked: Collection<String>, allowed: Collection<String>) {
    private val blocked = blocked.toSet()
    private val allowed = allowed.toSet()
    val size get() = blocked.size

    fun blocks(domain: String): Boolean {
        // DNS service labels may contain underscores even though editable hostname rules do not.
        val host = normalize(domain) ?: domain.trim().trimEnd('.').lowercase(Locale.ROOT).takeIf {
            it.length <= 253 && it.split('.').all { label -> label.length in 1..63 &&
                label.all { c -> c in 'a'..'z' || c in '0'..'9' || c == '-' || c == '_' } }
        } ?: return false
        return !contains(allowed, host) && contains(blocked, host)
    }

    private fun contains(rules: Set<String>, host: String): Boolean {
        var suffix = host
        while (true) {
            if (suffix in rules) return true
            val dot = suffix.indexOf('.')
            if (dot < 0) return false
            suffix = suffix.substring(dot + 1)
        }
    }

    companion object {
        fun normalize(value: String): String? {
            val input = value.trim().trimEnd('.').lowercase(Locale.ROOT)
            if (input.isEmpty()) return null
            val ascii = try { IDN.toASCII(input, IDN.USE_STD3_ASCII_RULES) } catch (_: IllegalArgumentException) { return null }
            if (ascii.length > 253 || !ascii.contains('.') || ascii.all { it.isDigit() || it == '.' }) return null
            if (!ascii.split('.').all { it.length in 1..63 && it.first() != '-' && it.last() != '-' && it.all { c -> c in 'a'..'z' || c.isDigit() || c == '-' } }) return null
            return ascii
        }

        fun parse(text: String): Set<String> = text.lineSequence().map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith('#') }
            .map { normalize(it) ?: throw IllegalArgumentException("도메인을 확인해 주세요: $it") }.toSet()
    }
}
