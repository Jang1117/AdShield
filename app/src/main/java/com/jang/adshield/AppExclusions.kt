package com.jang.adshield

import android.content.Context

object AppExclusions {
    private fun prefs(c: Context) = c.getSharedPreferences("apps", Context.MODE_PRIVATE)
    fun get(c: Context): Set<String> = prefs(c).getStringSet("excluded", emptySet()).orEmpty().toSet() - c.packageName
    fun set(c: Context, packages: Set<String>) =
        prefs(c).edit().putStringSet("excluded", packages - c.packageName).apply()
}
