package com.jang.adshield

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import java.io.Closeable
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class DnsVpnService : VpnService() {
    private val main = Handler(Looper.getMainLooper())
    private var session: Session? = null
    private val pauseRefresh = object : Runnable {
        override fun run() {
            if (ShieldState.paused()) {
                main.postDelayed(this, 1000)
            } else {
                ShieldState.resumedAt.set(SystemClock.elapsedRealtime())
                updateNotification()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { stop(); return START_NOT_STICKY }
        val restarting = intent?.action == RESTART
        val preservedPause = if (restarting) ShieldState.pauseUntil.get() else 0L
        val preservedResume = if (restarting) ShieldState.resumedAt.get() else 0L
        if (intent?.action == RESTART) {
            main.removeCallbacks(pauseRefresh)
            session?.close(); session = null
            ShieldState.active = false
        }
        if (intent?.action == PAUSE || intent?.action == RESUME) {
            if (session == null) { stopSelf(); return START_NOT_STICKY }
            val duration = if (intent.action == RESUME) 0L else intent.getLongExtra("duration", 60000).coerceIn(1000, 300000)
            if (duration == 0L) {
                ShieldState.pauseUntil.set(0)
                ShieldState.resumedAt.set(SystemClock.elapsedRealtime())
            } else {
                ShieldState.pauseUntil.set(SystemClock.elapsedRealtime() + duration)
                ShieldState.resumedAt.set(0)
            }
            main.removeCallbacks(pauseRefresh)
            if (duration > 0) main.postDelayed(pauseRefresh, 1000)
            updateNotification()
            return START_NOT_STICKY
        }
        startForeground(1, notification())
        if (session != null) return START_NOT_STICKY
        try {
            ShieldState.reload(this)
            ShieldState.error = null
            val tunnel = Builder().setSession("AdShield · DNS 필터")
                .setMtu(32767).addAddress("10.73.0.1", 32)
                .addDnsServer("10.73.0.2").addRoute("10.73.0.2", 32)
                .allowFamily(OsConstants.AF_INET6)
                .setBlocking(false)
                .setConfigureIntent(openApp())
                .apply {
                    if (android.os.Build.VERSION.SDK_INT >= 29) setMetered(false)
                    AppExclusions.effective(this@DnsVpnService).forEach { pkg ->
                        try { addDisallowedApplication(pkg) } catch (_: PackageManager.NameNotFoundException) { }
                    }
                }
                .establish() ?: error("VPN 연결 권한이 없습니다.")
            val server = DohServer.byId(getSharedPreferences("ui", MODE_PRIVATE).getString("doh_server", null))
            val failover = getSharedPreferences("maintenance", MODE_PRIVATE).getBoolean("doh_failover", true)
            val resolver = DnsResolver(DohServer.withFallbacks(server, failover).map { EncryptedDns(it) { socket -> protect(socket) } },
                onNotice = { ShieldState.dnsNotice = it })
            ShieldState.dnsNotice = null
            val current = Session(tunnel, resolver, ShieldState.queryLog.startSession())
            session = current
            ShieldState.queries.set(0)
            ShieldState.blocked.set(0)
            ShieldState.failed.set(0)
            ShieldState.pauseUntil.set(if (preservedPause > SystemClock.elapsedRealtime()) preservedPause else 0)
            ShieldState.resumedAt.set(preservedResume)
            ShieldState.active = true
            if (ShieldState.paused()) main.postDelayed(pauseRefresh, 1000)
            updateNotification()
            Thread({ readPackets(current) }, "adshield-tun").start()
        } catch (e: Exception) {
            ShieldState.error = "연결할 수 없습니다: ${e.localizedMessage}"
            stop()
        }
        return START_NOT_STICKY
    }

    private class Session(val tunnel: ParcelFileDescriptor, val dns: DnsResolver, val logSession: Long) : Closeable {
        val alive = AtomicBoolean(true)
        val input = FileInputStream(tunnel.fileDescriptor)
        val output = FileOutputStream(tunnel.fileDescriptor)
        val pool = ThreadPoolExecutor(8, 8, 0, TimeUnit.SECONDS, ArrayBlockingQueue(512))
        val writeLock = Any()
        override fun close() {
            if (!alive.getAndSet(false)) return
            ShieldState.queryLog.endSession(logSession)
            pool.shutdownNow()
            dns.close()
            synchronized(writeLock) { runCatching { tunnel.close() } }
        }
    }

    private fun readPackets(current: Session) {
        try {
            val poll = StructPollfd().apply { fd = current.tunnel.fileDescriptor; events = OsConstants.POLLIN.toShort() }
            val buffer = ByteArray(32767)
            while (current.alive.get()) {
                if (Os.poll(arrayOf(poll), 1000) == 0) continue
                if ((poll.revents.toInt() and (OsConstants.POLLERR or OsConstants.POLLHUP or OsConstants.POLLNVAL)) != 0) {
                    if (current.alive.get()) error("VPN 인터페이스가 종료되었습니다.")
                    break
                }
                if (!current.alive.get()) break
                val count = current.input.read(buffer)
                if (count <= 0) continue
                val query = DnsPacket.parse(buffer.copyOf(count)) ?: continue
                val ticket = ShieldState.queryLog.ticket(current.logSession)
                val received = System.currentTimeMillis()
                val started = SystemClock.elapsedRealtime()
                val type = ((query.dns[query.questionEnd - 4].toInt() and 255) shl 8) or
                    (query.dns[query.questionEnd - 3].toInt() and 255)
                val paused = ShieldState.paused()
                ShieldState.queries.incrementAndGet()
                fun record(decision: DnsQueryLog.Decision, answer: ByteArray) {
                    ShieldState.queryLog.record(ticket, query.domain, decision, received,
                        SystemClock.elapsedRealtime() - started, type, answer[3].toInt() and 15)
                }
                if (!paused && ShieldState.rules.blocks(query.domain)) {
                    ShieldState.blocked.incrementAndGet()
                    val answer = DnsPacket.error(query, 3)
                    if (write(current, query, answer)) record(DnsQueryLog.Decision.BLOCKED, answer)
                } else {
                    try {
                        current.pool.execute {
                            if (current.alive.get()) {
                                var answer = try { current.dns.resolve(query) } catch (e: Exception) {
                                    if (current.alive.get()) android.util.Log.w("AdShield", "암호화 DNS 조회 실패: ${e.javaClass.simpleName}: ${e.message}")
                                    DnsPacket.error(query, 2)
                                }
                                val pausedNow = paused || ShieldState.paused()
                                // 정상 도메인이 광고·추적 도메인으로 CNAME 연결된 위장 추적기를 막는다.
                                val cloaked = !pausedNow && cnameBlocking() &&
                                    DnsPacket.cnameTargets(answer).any { ShieldState.rules.blocks(it) }
                                if (cloaked) { answer = DnsPacket.error(query, 3); ShieldState.blocked.incrementAndGet() }
                                val failed = (answer[3].toInt() and 15) == 2
                                if (failed && current.alive.get()) ShieldState.failed.incrementAndGet()
                                val reply = if (pausedNow) DnsPacket.capTtl(answer, 5) else answer
                                if (write(current, query, reply)) record(when {
                                    cloaked -> DnsQueryLog.Decision.BLOCKED
                                    failed -> DnsQueryLog.Decision.ERROR
                                    paused -> DnsQueryLog.Decision.PAUSED
                                    else -> DnsQueryLog.Decision.ALLOWED
                                }, reply)
                            }
                        }
                    } catch (_: RejectedExecutionException) {
                        ShieldState.failed.incrementAndGet()
                        val answer = DnsPacket.error(query, 2)
                        if (write(current, query, answer)) record(DnsQueryLog.Decision.ERROR, answer)
                    }
                }
            }
        } catch (e: Exception) {
            if (current.alive.get()) main.post {
                if (session === current) {
                    ShieldState.error = "DNS 필터가 중단되었습니다: ${e.localizedMessage}"
                    stop()
                }
            }
        }
    }

    private fun cnameBlocking() = getSharedPreferences("maintenance", MODE_PRIVATE).getBoolean("cname_block", true)

    private fun write(current: Session, query: DnsPacket.Query, answer: ByteArray): Boolean {
        synchronized(current.writeLock) {
            if (!current.alive.get()) return false
            try { current.output.write(DnsPacket.reply(query, answer)); return true }
            catch (e: Exception) {
                main.post {
                    if (session === current) {
                        ShieldState.error = "VPN 응답을 전달할 수 없습니다: ${e.localizedMessage}"
                        stop()
                    }
                }
                return false
            }
        }
    }

    private fun openApp() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("protection", "광고 차단 상태", NotificationManager.IMPORTANCE_LOW))
        val stopIntent = PendingIntent.getService(this, 1, Intent(this, DnsVpnService::class.java).setAction(STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val paused = ShieldState.paused()
        val pauseIntent = PendingIntent.getService(this, 2,
            Intent(this, DnsVpnService::class.java).setAction(if (paused) RESUME else PAUSE).putExtra("duration", 60000L),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val longPause = PendingIntent.getService(this, 4,
            Intent(this, DnsVpnService::class.java).setAction(PAUSE).putExtra("duration", 300000L),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val contentText = when {
            paused -> "선택한 시간이 지나면 자동으로 차단합니다. DNS 암호화는 유지됩니다."
            ShieldState.recentlyResumed() -> "차단을 재개했습니다. 허용 중 받은 광고 주소는 수분 내 만료됩니다."
            else -> "광고·추적 도메인 차단 · DNS 암호화 켜짐"
        }
        return Notification.Builder(this, "protection").setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(if (paused) "보상형 광고 · 잠시 허용 중" else "AdShield 실행 중")
            .setContentText(contentText)
            .setContentIntent(openApp()).setOngoing(true)
            .addAction(Notification.Action.Builder(null, if (paused) "지금 차단 재개" else "1분 허용", pauseIntent).build())
            .apply { if (!paused) addAction(Notification.Action.Builder(null, "5분 허용", longPause).build()) }
            .addAction(Notification.Action.Builder(null, "중지", stopIntent).build()).build()
    }

    private fun stop() {
        main.removeCallbacks(pauseRefresh)
        ShieldState.pauseUntil.set(0)
        ShieldState.resumedAt.set(0)
        session?.close()
        session = null
        ShieldState.active = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() { main.post { stop() } }
    private fun updateNotification() {
        if (session != null) getSystemService(NotificationManager::class.java).notify(1, notification())
    }
    override fun onDestroy() {
        main.removeCallbacks(pauseRefresh); ShieldState.pauseUntil.set(0); ShieldState.resumedAt.set(0)
        session?.close(); session = null; ShieldState.active = false; super.onDestroy()
    }

    companion object {
        const val STOP = "com.jang.adshield.STOP"
        const val PAUSE = "com.jang.adshield.PAUSE"
        const val RESUME = "com.jang.adshield.RESUME"
        const val RESTART = "com.jang.adshield.RESTART"
    }
}
