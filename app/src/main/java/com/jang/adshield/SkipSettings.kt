package com.jang.adshield

import android.content.ComponentName
import android.content.Context
import android.provider.Settings

object SkipSettings {
    private fun prefs(c: Context) = c.getSharedPreferences("skip", Context.MODE_PRIVATE)

    fun enabled(c: Context): Boolean = prefs(c).getBoolean("enabled", false)

    fun setEnabled(c: Context, on: Boolean) = prefs(c).edit().putBoolean("enabled", on).apply()

    fun countSkip(c: Context) {
        prefs(c).edit().putLong("count", prefs(c).getLong("count", 0) + 1).apply()
    }

    fun count(c: Context): Long = prefs(c).getLong("count", 0)

    fun resetCount(c: Context) = prefs(c).edit().putLong("count", 0).apply()

    fun serviceEnabled(c: Context): Boolean {
        val list = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val comp = ComponentName(c, YouTubeSkipService::class.java)
        val name = comp.flattenToString()
        val shortName = comp.flattenToShortString()
        return list.split(':').any {
            it.equals(name, ignoreCase = true) || it.equals(shortName, ignoreCase = true)
        }
    }
}
