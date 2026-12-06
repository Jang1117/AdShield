package com.jang.adshield

import android.content.Context

object AppExclusions {
    private fun prefs(c: Context) = c.getSharedPreferences("apps", Context.MODE_PRIVATE)
    fun get(c: Context): Set<String> = prefs(c).getStringSet("excluded", emptySet()).orEmpty().toSet() - c.packageName

    /** 사용자가 바꿀 수 없이 항상 VPN에서 제외하는 앱. 안드로이드 오토는 VPN을 거치면 연결이 불안정해진다. */
    val ALWAYS = setOf("com.google.android.projection.gearhead")

    /** VPN에 실제로 적용하는 제외 목록. */
    fun effective(c: Context): Set<String> = get(c) + ALWAYS

    fun set(c: Context, packages: Set<String>) =
        prefs(c).edit().putStringSet("excluded", packages - c.packageName).apply()
}
