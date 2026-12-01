package com.jang.adshield

import android.content.Context

object UserRules {
    enum class Action { ALLOW, BLOCK, REMOVE }
    @Synchronized fun apply(context: Context, value: String, action: Action): String {
        val host = DomainRules.normalize(value) ?: throw IllegalArgumentException("호스트 이름 규칙으로 추가할 수 없는 도메인입니다.")
        val prefs = context.getSharedPreferences("rules", Context.MODE_PRIVATE)
        val allowed = DomainRules.parse(prefs.getString("allowed", "")!!).toMutableSet()
        val blocked = DomainRules.parse(prefs.getString("blocked", "")!!).toMutableSet()
        allowed.remove(host); blocked.remove(host)
        when (action) { Action.ALLOW -> allowed.add(host); Action.BLOCK -> blocked.add(host); Action.REMOVE -> Unit }
        prefs.edit().putString("allowed", allowed.joinToString("\n")).putString("blocked", blocked.joinToString("\n")).apply()
        ShieldState.reload(context)
        return host
    }
    @Synchronized fun replace(context: Context, key: String, text: String) {
        require(key == "blocked" || key == "allowed")
        val parsed = DomainRules.parse(text)
        context.getSharedPreferences("rules", Context.MODE_PRIVATE).edit().putString(key, parsed.joinToString("\n")).apply()
        ShieldState.reload(context)
    }
}
