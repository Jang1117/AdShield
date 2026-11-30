package com.jang.adshield

import org.json.JSONObject

data class AppRelease(val code: Long, val name: String, val tag: String, val sha256: String, val size: Long, val repo: String) {
    val apkName get() = "AdShield-$tag.apk"
    val apkUrl get() = "https://github.com/$repo/releases/download/$tag/$apkName"
    fun json() = JSONObject().put("versionCode", code).put("versionName", name).put("tag", tag)
        .put("sha256", sha256).put("size", size).put("repo", repo).toString()

    companion object {
        fun parse(text: String, repo: String): AppRelease {
            require(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+").matches(repo))
            val json = JSONObject(text)
            val code = json.getLong("versionCode")
            val name = json.getString("versionName")
            val tag = json.getString("tag")
            val hash = json.getString("sha256")
            val size = json.getLong("size")
            require(code > 0 && Regex("[0-9]+\\.[0-9]+\\.[0-9]+").matches(name) && tag == "v$name")
            require(Regex("[a-f0-9]{64}").matches(hash) && size in 1..100L * 1024 * 1024)
            return AppRelease(code, name, tag, hash, size, repo)
        }
    }
}
