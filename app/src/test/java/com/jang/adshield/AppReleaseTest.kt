package com.jang.adshield

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AppReleaseTest {
    private fun manifest() = JSONObject().put("versionCode", 3).put("versionName", "0.3.0")
        .put("tag", "v0.3.0").put("sha256", "a".repeat(64)).put("size", 1234)

    @Test fun buildsDownloadUrlOnlyFromFixedRepositoryAndValidatedTag() {
        val release = AppRelease.parse(manifest().toString(), "Jang1117/AdShield")
        assertEquals(3L, release.code)
        assertEquals("https://github.com/Jang1117/AdShield/releases/download/v0.3.0/AdShield-v0.3.0.apk", release.apkUrl)
        assertEquals(release, AppRelease.parse(release.json(), release.repo))
    }

    @Test fun rejectsUnsafeOrInconsistentManifests() {
        listOf("tag" to "../../bad", "versionName" to "0.3", "sha256" to "a".repeat(63),
            "versionCode" to 0, "size" to 200000000, "tag" to "v0.4.0").forEach { (key, value) ->
            assertThrows(IllegalArgumentException::class.java) {
                AppRelease.parse(manifest().put(key, value).toString(), "Jang1117/AdShield")
            }
        }
    }
}
