package com.jang.adshield

import android.content.Context
import android.util.AtomicFile
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

object FilterRepository {
    const val SOURCE = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"
    const val KOREAN_SOURCE = "https://raw.githubusercontent.com/yous/YousList/master/hosts.txt"

    data class Source(val id: String, val label: String, val url: String, val filename: String, val minimum: Int)

    val builtin = listOf(
        Source("stevenblack", "StevenBlack", SOURCE, "downloaded-hosts.txt", 1000),
        Source("youslist", "YousList", KOREAN_SOURCE, "downloaded-hosts-youslist.txt", 100),
    )

    val presets = listOf(
        "HaGeZi Pro" to "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/pro-onlydomains.txt",
        "HaGeZi Gambling Medium" to "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/gambling.medium-onlydomains.txt",
    )

    @Volatile private var cached: Set<String>? = null
    @Volatile var busy = false
    private val refreshLock = Any()
    private fun file(context: Context, source: Source) = AtomicFile(File(context.filesDir, source.filename))

    fun sources(context: Context): List<Source> {
        val prefs = context.getSharedPreferences("filters", Context.MODE_PRIVATE)
        val off = prefs.getStringSet("disabled_builtin", emptySet()).orEmpty()
        val custom = JSONArray(prefs.getString("custom", "[]")!!).let { array ->
            (0 until array.length()).map { array.getJSONObject(it) }.map { o ->
                val url = o.getString("url")
                val key = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
                    .joinToString("") { "%02x".format(it) }.take(12)
                Source("custom-$key", o.optString("name", url), url, "downloaded-hosts-custom-$key.txt", 10)
            }
        }
        return builtin.filter { it.id !in off } + custom
    }

    fun isBuiltinEnabled(context: Context, id: String): Boolean {
        val prefs = context.getSharedPreferences("filters", Context.MODE_PRIVATE)
        val off = prefs.getStringSet("disabled_builtin", emptySet()).orEmpty()
        return id !in off
    }

    fun setBuiltinEnabled(context: Context, id: String, enabled: Boolean) {
        val prefs = context.getSharedPreferences("filters", Context.MODE_PRIVATE)
        val off = prefs.getStringSet("disabled_builtin", emptySet()).orEmpty().toMutableSet()
        if (enabled) off -= id else off += id
        prefs.edit().putStringSet("disabled_builtin", off).apply()
        synchronized(this) { cached = null }
    }

    fun validCustomUrl(value: String): Boolean {
        val url = value.toHttpUrlOrNull() ?: return false
        return url.isHttps && url.host.contains('.') && !url.host.all { it.isDigit() || it == '.' }
    }

    fun customFilters(context: Context): List<Pair<String, String>> {
        val prefs = context.getSharedPreferences("filters", Context.MODE_PRIVATE)
        val array = JSONArray(prefs.getString("custom", "[]")!!)
        return (0 until array.length()).map {
            val obj = array.getJSONObject(it)
            obj.getString("name") to obj.getString("url")
        }
    }

    fun addCustom(context: Context, name: String, url: String) {
        require(validCustomUrl(url)) { "올바른 HTTPS URL을 입력해 주세요." }
        val prefs = context.getSharedPreferences("filters", Context.MODE_PRIVATE)
        val array = JSONArray(prefs.getString("custom", "[]")!!)
        check(array.length() < 5) { "사용자 필터는 최대 5개까지 추가할 수 있습니다." }
        for (i in 0 until array.length()) {
            check(array.getJSONObject(i).getString("url") != url) { "이미 추가된 필터 주소입니다." }
        }
        array.put(JSONObject().put("name", name.ifBlank { url }).put("url", url))
        prefs.edit().putString("custom", array.toString()).apply()
        synchronized(this) { cached = null }
    }

    fun removeCustom(context: Context, url: String) {
        val key = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            .joinToString("") { "%02x".format(it) }.take(12)
        File(context.filesDir, "downloaded-hosts-custom-$key.txt").delete()
        val prefs = context.getSharedPreferences("filters", Context.MODE_PRIVATE)
        val array = JSONArray(prefs.getString("custom", "[]")!!)
        val newArray = JSONArray()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            if (obj.getString("url") != url) newArray.put(obj)
        }
        prefs.edit().putString("custom", newArray.toString()).apply()
        synchronized(this) { cached = null }
    }

    @Synchronized fun cachedDomains(context: Context): Set<String> {
        cached?.let { return it }
        val loaded = sources(context).flatMap { source ->
            try { file(context, source).openRead().bufferedReader().use { parseList(it.readText()) } }
            catch (_: Exception) { emptySet() }
        }.toSet()
        cached = loaded
        return loaded
    }

    /** Only hosts sinkhole entries, never arbitrary URLs or Adblock syntax. */
    fun parseHosts(text: String): Set<String> {
        val domains = mutableSetOf<String>()
        for (line in text.lineSequence()) {
            val tokens = line.substringBefore('#').trim().split(Regex("\\s+"))
            if (tokens.size < 2 || tokens[0] !in setOf("0.0.0.0", "127.0.0.1", "::")) continue
            for (token in tokens.drop(1)) {
                val domain = DomainRules.normalize(token) ?: continue
                if (domain.endsWith(".localhost") || domain == "localhost.localdomain") continue
                domains += domain
                check(domains.size <= 500000) { "필터 항목이 너무 많습니다." }
            }
        }
        return domains
    }

    /** One domain per line. '#' comments are ignored; hosts lines and Adblock syntax are skipped. */
    fun parseDomainList(text: String): Set<String> {
        val domains = mutableSetOf<String>()
        for (line in text.lineSequence()) {
            val token = line.substringBefore('#').trim()
            if (token.isEmpty() || token.any { it.isWhitespace() }) continue
            val domain = DomainRules.normalize(token) ?: continue
            domains += domain
            check(domains.size <= 500000) { "필터 항목이 너무 많습니다." }
        }
        return domains
    }

    fun parseList(text: String): Set<String> = parseHosts(text).ifEmpty { parseDomainList(text) }

    fun refresh(context: Context) = refresh(context) { url -> RemoteFiles.get(url, 10 * 1024 * 1024) }

    internal fun refresh(context: Context, fetch: (String) -> ByteArray) = synchronized(refreshLock) {
        busy = true
        val prefs = context.getSharedPreferences("maintenance", Context.MODE_PRIVATE)
        prefs.edit().putLong("filter_attempt", System.currentTimeMillis()).apply()
        try {
            val errors = mutableListOf<String>()
            val activeSources = sources(context)
            for (source in activeSources) {
                try {
                    val bytes = fetch(source.url)
                    check(bytes.size <= 10 * 1024 * 1024) { "필터 파일이 너무 큽니다." }
                    val domains = parseList(bytes.toString(Charsets.UTF_8))
                    check(domains.size >= source.minimum) { "유효한 필터가 부족합니다." }
                    synchronized(this) {
                        val atomic = file(context, source)
                        val stream = atomic.startWrite()
                        try { stream.write(bytes); atomic.finishWrite(stream) }
                        catch (e: Exception) { atomic.failWrite(stream); throw e }
                        cached = null
                    }
                    prefs.edit().putLong("filter_success_${source.id}", System.currentTimeMillis())
                        .putInt("filter_count_${source.id}", domains.size).apply()
                } catch (e: Exception) {
                    errors += "${source.label}: ${e.localizedMessage ?: "갱신 실패"}"
                }
            }
            ShieldState.reload(context)
            prefs.edit().putInt("filter_count", cachedDomains(context).size).apply()
            check(errors.isEmpty()) { errors.joinToString(" / ") }
            prefs.edit().putLong("filter_success", System.currentTimeMillis()).remove("filter_error").apply()
        } catch (e: Exception) {
            prefs.edit().putString("filter_error", e.localizedMessage ?: "필터 갱신 실패").apply()
            throw e
        } finally { busy = false }
    }
}
