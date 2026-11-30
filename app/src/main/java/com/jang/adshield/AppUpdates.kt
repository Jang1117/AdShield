package com.jang.adshield

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import androidx.work.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit

object AppUpdates {
    data class ReleaseSelection(val release: JSONObject?, val skippedPrerelease: Boolean)

    fun selectRelease(releases: JSONArray, includePre: Boolean): ReleaseSelection {
        var skippedPre = false
        var selected: JSONObject? = null
        for (i in 0 until releases.length()) {
            val r = releases.getJSONObject(i)
            if (r.optBoolean("draft", false)) continue
            val tag = r.optString("tag_name", "")
            if (!Regex("v[0-9]+\\.[0-9]+\\.[0-9]+").matches(tag)) continue
            val assets = r.optJSONArray("assets") ?: continue
            val names = (0 until assets.length()).map { assets.getJSONObject(it).optString("name", "") }.toSet()
            if ("update.json" !in names || "AdShield-$tag.apk" !in names) continue
            val isPre = r.optBoolean("prerelease", false)
            if (isPre && !includePre) {
                skippedPre = true
                continue
            }
            selected = r
            break
        }
        return ReleaseSelection(selected, skippedPre)
    }

    @Volatile var busy = false
    private val lock = Any()
    private fun prefs(context: Context) = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    fun available(context: Context): AppRelease? = runCatching {
        AppRelease.parse(prefs(context).getString("available", "")!!, BuildConfig.UPDATE_REPO)
    }.getOrNull()?.takeIf { it.code > BuildConfig.VERSION_CODE }
    fun downloaded(context: Context): File = File(context.filesDir, "updates/update.apk")
    fun ready(context: Context): Boolean = available(context)?.let { release ->
        prefs(context).getString("downloaded_hash", null) == release.sha256 && downloaded(context).length() == release.size
    } ?: false

    fun check(context: Context) = synchronized(lock) {
        busy = true
        try {
            val repo = BuildConfig.UPDATE_REPO
            val includePre = context.getSharedPreferences("maintenance", Context.MODE_PRIVATE)
                .getBoolean("include_prerelease", false)
            val releases = RemoteFiles.client.newCall(okhttp3.Request.Builder()
                .url("https://api.github.com/repos/$repo/releases?per_page=5")
                .header("Accept", "application/vnd.github+json").header("User-Agent", "AdShield/${BuildConfig.VERSION_NAME}").build())
                .execute().use { result ->
                    check(result.isSuccessful) { "릴리스 확인 실패 (HTTP ${result.code})" }
                    val body = result.body ?: error("릴리스 응답이 비어 있습니다.")
                    JSONArray(body.byteStream().readBounded(1024 * 1024).toString(Charsets.UTF_8))
                }
            val selection = selectRelease(releases, includePre)
            val response = selection.release ?: run {
                noRelease(context, if (selection.skippedPrerelease) "사전 릴리스만 있어 제외했습니다" else "최신 버전입니다")
                return@synchronized
            }
            val tag = response.getString("tag_name")
            val release = AppRelease.parse(RemoteFiles.get("https://github.com/$repo/releases/download/$tag/update.json", 16384)
                .toString(Charsets.UTF_8), repo)
            check(release.tag == tag)
            if (release.code <= BuildConfig.VERSION_CODE) {
                noRelease(context, "최신 버전입니다")
                return@synchronized
            }
            prefs(context).edit().putString("available", release.json()).putLong("last_check", System.currentTimeMillis())
                .remove("error").putString("last_result", "새 버전 ${release.name}").apply()
            notify(context, "새 버전 ${release.name}", if (ready(context)) "업데이트 파일이 준비되었습니다. 눌러서 설치하세요." else "눌러서 변경 사항을 확인하고 업데이트하세요.")
            if (context.getSharedPreferences("maintenance", Context.MODE_PRIVATE).getBoolean("auto_download", true)) {
                val request = OneTimeWorkRequestBuilder<DownloadUpdateWorker>()
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()).build()
                WorkManager.getInstance(context).enqueueUniqueWork("download-update", ExistingWorkPolicy.KEEP, request)
            }
        } catch (e: Exception) {
            val timeStr = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
            prefs(context).edit().putString("error", "${e.localizedMessage ?: "업데이트 확인 실패"} ($timeStr)")
                .putString("last_result", "확인 실패").apply()
            throw e
        } finally { busy = false }
    }

    private fun noRelease(context: Context, resultText: String) {
        prefs(context).edit().remove("available").remove("error").putLong("last_check", System.currentTimeMillis())
            .putString("last_result", resultText).apply()
        context.getSystemService(NotificationManager::class.java).cancel(2)
    }

    fun download(context: Context, stopped: () -> Boolean = { false }, onCall: (okhttp3.Call?) -> Unit = {}) = synchronized(lock) {
        check(!stopped()) { "업데이트 다운로드가 취소되었습니다." }
        val release = available(context) ?: return@synchronized
        busy = true
        val target = downloaded(context)
        target.parentFile!!.mkdirs()
        val partial = File(target.parentFile, "update.part")
        try {
            if (!ready(context)) {
                val call = RemoteFiles.client.newBuilder().retryOnConnectionFailure(false)
                    .callTimeout(0, TimeUnit.SECONDS).build()
                    .newCall(okhttp3.Request.Builder().url(release.apkUrl).build())
                onCall(call)
                check(!stopped()) { "업데이트 다운로드가 취소되었습니다." }
                call.execute().use { response ->
                    check(response.isSuccessful && response.request.url.isHttps) { "APK 다운로드 실패 (HTTP ${response.code})" }
                    val body = response.body ?: error("APK가 비어 있습니다.")
                    body.byteStream().use { input ->
                        partial.outputStream().use { out ->
                            val buffer = ByteArray(32768)
                            var count = 0L
                            while (true) {
                                check(!stopped()) { "업데이트 다운로드가 취소되었습니다." }
                                val read = input.read(buffer)
                                if (read < 0) break
                                count += read
                                check(count <= release.size) { "APK 크기가 릴리스와 다릅니다." }
                                out.write(buffer, 0, read)
                            }
                            check(count == release.size)
                        }
                    }
                }
                validate(context, partial, release)
                check(!stopped()) { "업데이트 다운로드가 취소되었습니다." }
                check(partial.renameTo(target)) { "업데이트 파일을 저장할 수 없습니다." }
                prefs(context).edit().putString("downloaded_hash", release.sha256).remove("error").apply()
            }
            notify(context, "AdShield ${release.name} 설치 준비 완료", "눌러서 업데이트를 설치하세요.")
        } catch (e: Exception) {
            partial.delete()
            prefs(context).edit().putString("error", e.localizedMessage ?: "APK 다운로드 실패").apply()
            throw e
        } finally { onCall(null); busy = false }
    }

    @Suppress("DEPRECATION")
    fun validate(context: Context, file: File, release: AppRelease) {
        check(file.length() == release.size)
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(32768)
            while (true) { val count = input.read(buffer); if (count < 0) break; hash.update(buffer, 0, count) }
        }
        check(hash.digest().joinToString("") { "%02x".format(it) } == release.sha256) { "APK SHA-256 검증에 실패했습니다." }
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val apk = context.packageManager.getPackageArchiveInfo(file.absolutePath, flags) ?: error("올바른 APK가 아닙니다.")
        val installed = context.packageManager.getPackageInfo(context.packageName, flags)
        val version = if (Build.VERSION.SDK_INT >= 28) apk.longVersionCode else apk.versionCode.toLong()
        check(apk.packageName == context.packageName && version == release.code && version > BuildConfig.VERSION_CODE) { "앱 ID 또는 버전이 일치하지 않습니다." }
        check(apk.versionName == release.name)
        fun signers(info: PackageInfo): Set<String> {
            val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
            return signatures?.map { it.toCharsString() }?.toSet().orEmpty()
        }
        val original = signers(installed)
        check(original.isNotEmpty() && signers(apk) == original) { "앱 서명이 다릅니다. 공식 릴리스로 최초 설치한 뒤 업데이트하세요." }
    }

    fun installIntent(context: Context): Intent {
        val release = available(context) ?: error("설치할 업데이트가 없습니다.")
        val apk = downloaded(context)
        validate(context, apk, release)
        return Intent(Intent.ACTION_VIEW).setDataAndType(
            FileProvider.getUriForFile(context, "${context.packageName}.files", apk), "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun notify(context: Context, title: String, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("updates", "앱 업데이트", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 3, Intent(context, MainActivity::class.java).putExtra("show_updates", true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
            manager.notify(2, Notification.Builder(context, "updates").setSmallIcon(R.drawable.ic_shield)
                .setContentTitle(title).setContentText(text).setContentIntent(open).setAutoCancel(true).build())
    }
}
