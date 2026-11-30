package com.jang.adshield

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AppReleaseTest {
    private fun manifest() = JSONObject().put("versionCode", 3).put("versionName", "0.3.0")
        .put("tag", "v0.3.0").put("sha256", "a".repeat(64)).put("size", 1234)

    private fun ghRelease(tag: String, prerelease: Boolean = false, draft: Boolean = false, hasAssets: Boolean = true): JSONObject {
        val assets = JSONArray()
        if (hasAssets) {
            assets.put(JSONObject().put("name", "update.json"))
            assets.put(JSONObject().put("name", "AdShield-$tag.apk"))
        }
        return JSONObject().put("tag_name", tag).put("prerelease", prerelease)
            .put("draft", draft).put("assets", assets)
    }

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

    @Test fun selectReleasePicksLatestStableWhenIncludePreIsFalse() {
        val releases = JSONArray().put(ghRelease("v0.2.3", prerelease = true)).put(ghRelease("v0.2.2", prerelease = false))
        val selection = AppUpdates.selectRelease(releases, includePre = false)
        assertNotNull(selection.release)
        assertEquals("v0.2.2", selection.release!!.getString("tag_name"))
        assertTrue(selection.skippedPrerelease)
    }

    @Test fun selectReleaseFlagsSkippedPrereleaseWhenOnlyPrereleasesExist() {
        val releases = JSONArray().put(ghRelease("v0.2.3", prerelease = true)).put(ghRelease("v0.2.2", prerelease = true))
        val selection = AppUpdates.selectRelease(releases, includePre = false)
        assertNull(selection.release)
        assertTrue(selection.skippedPrerelease)
    }

    @Test fun selectReleaseIncludesPrereleaseWhenIncludePreIsTrue() {
        val releases = JSONArray().put(ghRelease("v0.2.3", prerelease = true)).put(ghRelease("v0.2.2", prerelease = false))
        val selection = AppUpdates.selectRelease(releases, includePre = true)
        assertNotNull(selection.release)
        assertEquals("v0.2.3", selection.release!!.getString("tag_name"))
        assertFalse(selection.skippedPrerelease)
    }

    @Test fun selectReleaseSkipsDraftsAndIncompleteAssets() {
        val releases = JSONArray()
            .put(ghRelease("v0.2.4", draft = true))
            .put(ghRelease("v0.2.3", hasAssets = false))
            .put(ghRelease("v0.2.2", prerelease = false))
        val selection = AppUpdates.selectRelease(releases, includePre = true)
        assertNotNull(selection.release)
        assertEquals("v0.2.2", selection.release!!.getString("tag_name"))
    }
}
