package com.jang.adshield

import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.security.MessageDigest

class IntegrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun exclusionSettingsExcludeOwnPackageAndReturnIndependentSnapshots() {
        val original = AppExclusions.get(context)
        try {
            AppExclusions.set(context, setOf(context.packageName, "com.android.chrome"))
            val snapshot = AppExclusions.get(context)
            assertEquals(setOf("com.android.chrome"), snapshot)
            AppExclusions.set(context, setOf("com.example.game"))
            assertEquals(setOf("com.android.chrome"), snapshot)
            assertEquals(setOf("com.example.game"), AppExclusions.get(context))
        } finally { AppExclusions.set(context, original) }
    }

    @Test fun quickDomainActionsPersistAndReverseExactConflictingRules() {
        val prefs = context.getSharedPreferences("rules", Context.MODE_PRIVATE)
        val allowed = prefs.getString("allowed", "")!!
        val blocked = prefs.getString("blocked", "")!!
        val host = "ads.v030-test.invalid"
        try {
            UserRules.replace(context, "allowed", "")
            UserRules.replace(context, "blocked", "")
            UserRules.apply(context, host, UserRules.Action.BLOCK)
            assertTrue(ShieldState.rules.blocks(host))
            UserRules.apply(context, host, UserRules.Action.ALLOW)
            assertFalse(ShieldState.rules.blocks(host))
            assertFalse(DomainRules.parse(prefs.getString("blocked", "")!!).contains(host))
            ShieldState.reload(context)
            assertFalse(ShieldState.rules.blocks(host))
            UserRules.apply(context, host, UserRules.Action.BLOCK)
            assertTrue(ShieldState.rules.blocks(host))
            assertFalse(DomainRules.parse(prefs.getString("allowed", "")!!).contains(host))
            UserRules.apply(context, host, UserRules.Action.REMOVE)
            assertFalse(DomainRules.parse(prefs.getString("blocked", "")!!).contains(host))
            assertThrows(IllegalArgumentException::class.java) { UserRules.apply(context, "_srv.example.com", UserRules.Action.ALLOW) }
        } finally {
            UserRules.replace(context, "allowed", allowed)
            UserRules.replace(context, "blocked", blocked)
        }
    }

    @Test fun encryptedDnsAndPauseExpiry() {
        assertNull("Approve Android VPN permission once before running", VpnService.prepare(context))
        context.startForegroundService(Intent(context, DnsVpnService::class.java))
        val deadline = System.currentTimeMillis() + 5000
        while (!ShieldState.active && System.currentTimeMillis() < deadline) Thread.sleep(100)
        assertTrue(ShieldState.active)
        Thread.sleep(1000) // ConnectivityService publishes the new VPN network asynchronously.
        assertFalse(ShieldState.paused())
        assertTrue(ShieldState.rules.blocks("doubleclick.net"))
        val connectivity = context.getSystemService(android.net.ConnectivityManager::class.java)
        val activeCaps = connectivity.getNetworkCapabilities(connectivity.activeNetwork)!!
        assertTrue(activeCaps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN))
        if (activeCaps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) {
            val wifiCaps = connectivity.allNetworks.mapNotNull { connectivity.getNetworkCapabilities(it) }
                .first { it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) && !it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) }
            assertEquals(wifiCaps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
                activeCaps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
        }
        try {
            assertEquals(3, dns("doubleclick.net"))
            assertEquals(0, dns("example.com"))
            context.startService(Intent(context, DnsVpnService::class.java).setAction(DnsVpnService.PAUSE).putExtra("duration", 5000L))
            Thread.sleep(200)
            assertTrue(ShieldState.paused())
            assertEquals(0, dns("doubleclick.net"))
            Thread.sleep(5200)
            assertFalse(ShieldState.paused())
            assertEquals(3, dns("doubleclick.net"))
        } finally { context.startService(Intent(context, DnsVpnService::class.java).setAction(DnsVpnService.STOP)) }
    }

    @Test fun filterRefreshAndMalformedResponsePreserveLastGoodList() {
        FilterRepository.refresh(context)
        val domains = FilterRepository.cachedDomains(context)
        assertTrue(domains.size >= 1000)
        assertTrue(context.getSharedPreferences("maintenance", Context.MODE_PRIVATE).getLong("filter_success", 0) > 0)
        assertTrue(context.getSharedPreferences("maintenance", Context.MODE_PRIVATE).getInt("filter_count_youslist", 0) >= 100)
        assertTrue(FilterRepository.parseHosts("<html>invalid</html>").isEmpty())
        assertEquals(domains, FilterRepository.cachedDomains(context))
    }

    @Test fun aagagAdHostsBlockedWhileContentAndExceptionsWork() {
        assertNull(VpnService.prepare(context))
        context.startForegroundService(Intent(context, DnsVpnService::class.java))
        Thread.sleep(1500)
        val prefs = context.getSharedPreferences("rules", Context.MODE_PRIVATE)
        val oldAllowed = prefs.getString("allowed", "")!!
        try {
            listOf("external-api.impression-neo.naver.com", "nam.veta.naver.com", "nva.aagag.com").forEach {
                assertEquals(it, 3, dns(it))
                assertEquals(it + " AAAA", 3, dns(it, 28))
                assertEquals(it + " HTTPS", 3, dns(it, 65))
            }
            assertEquals(0, dns("aagag.com"))
            assertEquals(0, dns("i.aagag.com"))
            prefs.edit().putString("allowed", oldAllowed + "\nnva.aagag.com").commit()
            ShieldState.reload(context)
            assertEquals(0, dns("nva.aagag.com"))
        } finally {
            prefs.edit().putString("allowed", oldAllowed).commit()
            ShieldState.reload(context)
            context.startService(Intent(context, DnsVpnService::class.java).setAction(DnsVpnService.STOP))
        }
    }

    @Test fun newtokiTrackerAndGamblingDestinationsBlockedWhileThumbnailHostsWork() {
        assertNull(VpnService.prepare(context))
        context.startForegroundService(Intent(context, DnsVpnService::class.java))
        Thread.sleep(1500)
        try {
            listOf("whoas.xyz", "tokki.casino", "danf-0010.com").forEach {
                assertEquals(it, 3, dns(it))
            }
            assertEquals(0, dns("apitk.peertrk.com"))
            assertEquals(0, dns("toki.peertrk.com"))
        } finally {
            context.startService(Intent(context, DnsVpnService::class.java).setAction(DnsVpnService.STOP))
        }
    }

    @Test fun partialRefreshKeepsLastGoodKoreanFilter() {
        FilterRepository.refresh(context)
        val previous = FilterRepository.cachedDomains(context)
        val original = File(context.filesDir, "downloaded-hosts.txt").readBytes()
        val korean = File(context.filesDir, "downloaded-hosts-youslist.txt").readBytes()
        val addedHost = "new-filter-entry.invalid"
        try {
            assertThrows(IllegalStateException::class.java) {
                FilterRepository.refresh(context) { url ->
                    if (url == FilterRepository.SOURCE) original + "\n0.0.0.0 $addedHost\n".toByteArray()
                    else throw java.io.IOException("Simulated Korean source outage")
                }
            }
            assertArrayEquals(korean, File(context.filesDir, "downloaded-hosts-youslist.txt").readBytes())
            assertEquals(previous + addedHost, FilterRepository.cachedDomains(context))
            assertTrue(ShieldState.rules.blocks(addedHost))
        } finally {
            FilterRepository.refresh(context) { url -> if (url == FilterRepository.SOURCE) original else korean }
        }
    }

    @Test fun updaterVerifiesHashPackageVersionAndSigningIdentity() {
        fun fixture(name: String): File = File(context.cacheDir, name).apply {
            instrumentation.context.assets.open(name).use { input -> outputStream().use { input.copyTo(it) } }
        }
        fun release(file: File): AppRelease {
            val info = context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)!!
            @Suppress("DEPRECATION") val code = if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
            return AppRelease(code, info.versionName!!, "v${info.versionName}",
                MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }, file.length(), BuildConfig.UPDATE_REPO)
        }
        val valid = fixture("valid-update.apk")
        val signedDifferently = fixture("wrong-signer.apk")
        try {
            AppUpdates.validate(context, valid, release(valid))
            assertThrows(IllegalStateException::class.java) { AppUpdates.validate(context, valid, release(valid).copy(sha256 = "0".repeat(64))) }
            val error = assertThrows(IllegalStateException::class.java) { AppUpdates.validate(context, signedDifferently, release(signedDifferently)) }
            assertTrue(error.message!!.contains("서명"))
            assertThrows(IllegalStateException::class.java) { AppUpdates.validate(context, valid, release(valid).copy(code = release(valid).code + 1)) }
        } finally { valid.delete(); signedDifferently.delete() }
    }

    private fun dns(domain: String, type: Int = 1): Int {
        val out = java.io.ByteArrayOutputStream()
        java.io.DataOutputStream(out).apply {
            writeShort(0x5142); writeShort(0x100); writeShort(1); repeat(3) { writeShort(0) }
            domain.split('.').forEach { writeByte(it.length); writeBytes(it) }
            writeByte(0); writeShort(type); writeShort(1)
        }
        return DatagramSocket().use { socket ->
            socket.soTimeout = 14000
            socket.connect(InetAddress.getByAddress(byteArrayOf(10, 73, 0, 2)), 53)
            val data = out.toByteArray()
            socket.send(DatagramPacket(data, data.size))
            val reply = DatagramPacket(ByteArray(4096), 4096)
            socket.receive(reply)
            assertTrue(reply.length >= 12)
            reply.data[3].toInt() and 15
        }
    }
}
