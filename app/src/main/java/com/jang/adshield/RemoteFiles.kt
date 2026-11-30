package com.jang.adshield

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit

internal fun InputStream.readBounded(max: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        check(out.size() + count <= max) { "다운로드 크기 제한을 초과했습니다." }
        out.write(buffer, 0, count)
    }
    return out.toByteArray()
}

object RemoteFiles {
    val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS).callTimeout(90, TimeUnit.SECONDS)
        .followSslRedirects(false).build()

    fun get(url: String, max: Int): ByteArray {
        require(url.startsWith("https://"))
        return client.newCall(Request.Builder().url(url).header("User-Agent", "AdShield/${BuildConfig.VERSION_NAME}").build())
            .execute().use { response ->
                check(response.isSuccessful && response.request.url.isHttps) { "다운로드 실패 (HTTP ${response.code})" }
                (response.body ?: error("빈 응답입니다.")).byteStream().readBounded(max)
            }
    }
}
