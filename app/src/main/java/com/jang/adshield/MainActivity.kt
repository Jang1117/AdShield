package com.jang.adshield

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Switch
import android.net.Uri
import android.provider.Settings
import java.text.DateFormat
import java.util.Date

class MainActivity : Activity() {
    private val ink = Color.rgb(16, 26, 32)
    private val mint = Color.rgb(145, 231, 196)
    private val muted = Color.rgb(164, 184, 191)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var card: LinearLayout
    private lateinit var stateTag: TextView
    private var appliedLook = -1
    private lateinit var updateBanner: TextView
    private lateinit var status: TextView
    private lateinit var description: TextView
    private lateinit var notice: TextView
    private var privateDnsWarning: String? = null
    private lateinit var stats: TextView
    private lateinit var toggle: Button
    private lateinit var rulesCount: TextView
    private lateinit var pauseButton: Button
    private lateinit var maintenanceStatus: TextView
    private lateinit var updateStatus: TextView
    private var installAfterPermission = false
    private var preparingInstall = false
    private val tick = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 1000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ShieldState.reload(this)
        val scroll = ScrollView(this).apply { setBackgroundColor(ink); isFillViewport = true }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(32))
            setOnApplyWindowInsetsListener { v, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val bars = insets.getInsets(WindowInsets.Type.systemBars())
                    v.setPadding(dp(24), dp(24) + bars.top, dp(24), dp(32) + bars.bottom)
                } else {
                    @Suppress("DEPRECATION")
                    v.setPadding(dp(24), dp(24) + insets.systemWindowInsetTop,
                        dp(24), dp(32) + insets.systemWindowInsetBottom)
                }
                insets
            }
        }
        scroll.addView(column)
        setContentView(scroll)
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(label("AdShield", 28, Color.WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(label("설정", 15, mint, true).apply {
            setPadding(dp(16), dp(10), dp(4), dp(10)); isClickable = true; isFocusable = true
            setOnClickListener { showSettings() }
        })
        column.addView(header)
        column.addView(label("내 기기에서 시작하는 광고 차단", 14, muted).apply { setPadding(0, dp(2), 0, dp(22)) })

        card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        stateTag = label("", 13, mint, true)
        card.addView(stateTag)
        status = label("차단이 꺼져 있습니다", 26, Color.WHITE, true).apply { setPadding(0, dp(14), 0, dp(8)) }
        card.addView(status)
        description = label("", 14, Color.argb(200, 255, 255, 255))
        card.addView(description)
        notice = label("", 13, Color.rgb(255, 196, 107)).apply {
            setPadding(0, dp(14), 0, 0); visibility = View.GONE
            setOnClickListener {
                try { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
                catch (_: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
            }
        }
        card.addView(notice)
        toggle = Button(this).apply {
            isAllCaps = false; textSize = 17f
            setOnClickListener {
                if (ShieldState.active) startService(Intent(this@MainActivity, DnsVpnService::class.java).setAction(DnsVpnService.STOP))
                else prepareVpn()
                refresh()
            }
        }
        card.addView(toggle, LinearLayout.LayoutParams(-1, dp(56)).apply { topMargin = dp(22) })
        pauseButton = Button(this).apply {
            isAllCaps = false; textSize = 14f
            setOnClickListener {
                if (ShieldState.paused()) {
                    startService(Intent(this@MainActivity, DnsVpnService::class.java).setAction(DnsVpnService.RESUME))
                } else showPauseOptions()
            }
        }
        card.addView(pauseButton, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) })
        column.addView(card)

        updateBanner = label("", 14, ink, true).apply {
            background = shape(mint, 14); setPadding(dp(16), dp(12), dp(16), dp(12)); visibility = View.GONE
            setOnClickListener { showUpdates() }
        }
        column.addView(updateBanner, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })

        stats = label("", 15, Color.WHITE, true).apply { setPadding(dp(4), dp(22), 0, dp(10)) }
        column.addView(stats)
        column.addView(action("최근 DNS 기록", "차단·통과 기록 보기") { startActivity(Intent(this, TrafficActivity::class.java)) })
        column.addView(action("내 규칙", "직접 차단·허용할 도메인 관리") {
            AlertDialog.Builder(this).setTitle("내 규칙")
                .setItems(arrayOf("차단 목록", "허용 목록")) { _, i ->
                    if (i == 0) editRules("blocked", "차단 목록") else editRules("allowed", "허용 목록")
                }.setNegativeButton("닫기", null).show()
        })
        column.addView(action("앱별 제외", "선택한 앱은 차단하지 않습니다") { showExcludedApps() })
        rulesCount = label("", 13, muted)
        maintenanceStatus = label("", 13, muted)
        updateStatus = label("", 14, mint)
        if (intent.getBooleanExtra("show_updates", false)) handler.post { showUpdates() }
    }

    override fun onResume() {
        super.onResume(); handler.post(tick)
        if (installAfterPermission && packageManager.canRequestPackageInstalls()) {
            installAfterPermission = false; installUpdate()
        }
    }
    override fun onPause() { handler.removeCallbacks(tick); super.onPause() }

    private fun refresh() {
        val active = ShieldState.active
        val paused = active && ShieldState.paused()
        val recentlyResumed = active && ShieldState.recentlyResumed()
        val (cardColor, accent, tag) = when {
            paused -> Triple(Color.rgb(72, 56, 22), Color.rgb(255, 196, 107), "●  일시 허용 중")
            active -> Triple(Color.rgb(18, 70, 54), mint, "●  보호 중")
            else -> Triple(Color.rgb(66, 32, 40), Color.rgb(255, 139, 150), "●  꺼짐")
        }
        // 매초 호출되므로 상태가 바뀔 때만 색을 다시 칠한다(불필요한 다시 그리기는 접근성 이벤트를 계속 만든다).
        val look = if (paused) 1 else if (active) 2 else 0
        if (look != appliedLook) {
            appliedLook = look
            card.background = shape(cardColor, 24)
            stateTag.text = tag; stateTag.setTextColor(accent)
            toggle.setTextColor(if (active) Color.WHITE else ink)
            toggle.background = shape(if (active) Color.argb(46, 255, 255, 255) else mint, 16)
            pauseButton.setTextColor(accent)
            pauseButton.background = shape(Color.argb(30, 255, 255, 255), 16)
        }
        status.text = if (paused) "광고 잠시 허용 중" else if (active) "DNS 필터 실행 중" else "차단이 꺼져 있습니다"
        description.text = ShieldState.error ?: if (paused) {
            "${ShieldState.remainingSeconds()}초 후 자동으로 차단합니다.\nDNS 암호화는 유지됩니다."
        } else if (recentlyResumed) {
            "차단을 재개했습니다. 허용 중 받은 광고 주소가 만료되려면 최대 몇 분 걸릴 수 있습니다. 바로 적용하려면 차단을 껐다 켜고 게임을 다시 실행하세요."
        } else if (active) {
            "광고·추적 도메인 차단과 DNS 암호화를 사용하고 있습니다."
        } else {
            "광고·추적 도메인을 차단하려면\n아래 버튼을 눌러 주세요."
        }
        privateDnsWarning = PrivateDns.warning(PrivateDns.read(this))
        val notices = listOfNotNull(privateDnsWarning, if (active) ShieldState.dnsNotice else null)
        notice.text = notices.joinToString("\n\n")
        notice.visibility = if (notices.isEmpty()) View.GONE else View.VISIBLE
        pauseButton.isEnabled = active
        pauseButton.alpha = if (active) 1f else 0.5f
        pauseButton.text = if (paused) "지금 차단 재개" else "보상형 광고 · 잠시 허용"
        toggle.text = if (active) "차단 끄기" else "차단 켜기"
        stats.text = "이번 실행  차단 ${ShieldState.blocked.get()}건 / DNS ${ShieldState.queries.get()}건"
        rulesCount.text = getString(R.string.rules_count, ShieldState.rules.size, ShieldState.failed.get())
        val maintenance = getSharedPreferences("maintenance", MODE_PRIVATE)
        val sources = FilterRepository.sources(this)
        val sourceDetails = sources.joinToString(" · ") { src ->
            val count = maintenance.getInt("filter_count_${src.id}", 0)
            "${src.label} ${count}개"
        }
        maintenanceStatus.text = if (FilterRepository.busy) "필터를 갱신하고 있습니다…" else {
            "원격 필터 ${maintenance.getInt("filter_count", 0)}개 · 최근 갱신 ${date(maintenance.getLong("filter_success", 0))}\n" +
                (if (sourceDetails.isNotEmpty()) sourceDetails else "활성화된 필터 없음") +
                (maintenance.getString("filter_error", null)?.let { "\n갱신 실패: $it · 실패한 출처는 이전 목록 유지" } ?: "")
        }
        val available = AppUpdates.available(this)
        updateBanner.visibility = if (available != null && !AppUpdates.busy) View.VISIBLE else View.GONE
        updateBanner.text = "새 버전 ${available?.name ?: ""} 사용 가능 · 눌러서 업데이트"
        updateStatus.text = when {
            AppUpdates.busy -> "업데이트를 확인하거나 내려받고 있습니다…"
            available != null -> "새 버전 ${available.name}" + if (AppUpdates.ready(this)) " · 설치 준비 완료" else " · 다운로드 가능"
            else -> "현재 버전 ${BuildConfig.VERSION_NAME} · 자동 업데이트 확인"
        }
    }

    private fun prepareVpn() {
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)
        val server = DohServer.byId(prefs.getString("doh_server", null))
        if (!prefs.getBoolean("disclosure_dns_failover_v040", false)) {
            AlertDialog.Builder(this).setTitle("DNS 필터 연결 안내")
                .setMessage("""
                    AdShield는 로컬 VPN으로 기본 DNS 요청을 처리합니다. 허용된 조회는 ${server.label}로 HTTPS 암호화하여 전송합니다. 웹페이지와 HTTPS 내용을 복호화하지 않습니다.

                    최근 DNS 도메인 200건은 기본적으로 기기 메모리에만 임시 기록합니다. 파일이나 서버에 보관하지 않으며 VPN 종료·재연결 때 삭제됩니다. 기록 화면에서 끄거나 지울 수 있습니다. 직접 추가한 허용·차단 도메인은 앱 설정에 저장됩니다.

                    선택한 DNS 서버가 응답하지 않으면 다른 서버(Cloudflare·Google)로 자동 전환해 조회를 보냅니다. 설정에서 끌 수 있습니다. 같은 도메인의 조회는 최대 5분간 기기 메모리에 보관해 속도를 높입니다.

                    앱별 제외에 등록한 앱은 VPN과 암호화 DNS를 우회합니다. 잠시 허용은 기기 전체에 적용되고 시간이 지나면 차단합니다. 보상 지급은 게임이 결정합니다.

                    다른 VPN과 동시에 사용할 수 없습니다. 앱 자체 보안 DNS와 일부 광고는 우회할 수 있습니다. Android의 ‘VPN 없는 연결 차단’은 꺼 두세요.
                """.trimIndent())
                .setNegativeButton("취소", null).setPositiveButton("계속") { _, _ ->
                    prefs.edit().putBoolean("disclosure_dns_failover_v040", true).apply(); requestConnection()
                }.show()
        } else requestConnection()
    }

    private fun requestConnection() {
        val permission = VpnService.prepare(this)
        if (permission != null) {
            @Suppress("DEPRECATION")
            startActivityForResult(permission, 1)
        } else startVpn()
    }

    @Deprecated("Platform activity result API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1 && resultCode == RESULT_OK) startVpn()
    }

    private fun startVpn() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        startForegroundService(Intent(this, DnsVpnService::class.java))
    }

    private fun showPauseOptions() {
        AlertDialog.Builder(this).setTitle("보상형 광고 · 잠시 허용")
            .setItems(arrayOf("1분 허용", "3분 허용 (권장)", "5분 허용")) { _, index ->
                val duration = longArrayOf(60000, 180000, 300000)[index]
                startService(Intent(this, DnsVpnService::class.java).setAction(DnsVpnService.PAUSE).putExtra("duration", duration))
                toast("기기 전체의 차단을 잠시 해제합니다. 게임에서 광고를 다시 요청해 주세요.")
            }.setNegativeButton("취소", null).show()
    }

    @Suppress("UseSwitchCompatOrMaterialCode")
    private fun settingSwitch(title: String, key: String, defaultValue: Boolean = true, onChange: ((Boolean) -> Unit)? = null): Switch = Switch(this).apply {
        text = title; textSize = 14f; setTextColor(Color.WHITE)
        setPadding(0, dp(16), 0, dp(12))
        isChecked = getSharedPreferences("maintenance", MODE_PRIVATE).getBoolean(key, defaultValue)
        setOnCheckedChangeListener { _, enabled ->
            getSharedPreferences("maintenance", MODE_PRIVATE).edit().putBoolean(key, enabled).apply()
            Maintenance.schedule(this@MainActivity)
            onChange?.invoke(enabled)
        }
    }

    private fun showUpdates() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        val dialog = AlertDialog.Builder(this).setTitle("앱 업데이트")
            .setMessage("릴리스를 확인합니다.").setNegativeButton("닫기", null)
            .setNeutralButton("새 버전 확인", null).setPositiveButton("다운로드", null).create()
        val poll = object : Runnable {
            override fun run() {
                if (!dialog.isShowing) return
                val release = AppUpdates.available(this@MainActivity)
                val prefs = getSharedPreferences("updates", MODE_PRIVATE)
                val lastResult = prefs.getString("last_result", null)
                val statusText = release?.let {
                    "새 버전 ${it.name}" + if (AppUpdates.ready(this@MainActivity)) " · 설치 준비 완료" else " · 다운로드 가능"
                } ?: (lastResult ?: "확인된 새 버전이 없습니다.")
                dialog.setMessage("현재 ${BuildConfig.VERSION_NAME}\n$statusText" +
                    "\n최근 확인 ${date(prefs.getLong("last_check", 0))}\n\n${BuildConfig.UPDATE_REPO}의 정식 릴리스를 확인합니다. ‘사전 릴리스 포함’을 켜면 검토용 사전 릴리스도 받습니다. 새 버전은 자동 확인하고, 자동 다운로드는 무제한 네트워크에서 진행합니다. 설치할 때 Android의 승인과 ‘이 출처 허용’이 필요할 수 있습니다." +
                    (if (AppUpdates.busy) "\n\n처리 중…" else "") + (prefs.getString("error", null)?.let { "\n\n오류: $it" } ?: ""))
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply {
                    text = if (AppUpdates.ready(this@MainActivity)) "업데이트 설치" else "다운로드"
                    isEnabled = release != null && !AppUpdates.busy
                }
                handler.postDelayed(this, 1000)
            }
        }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                Maintenance.checkUpdates(this); toast("새 버전 확인을 요청했습니다.")
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (AppUpdates.ready(this)) installUpdate() else { Maintenance.download(this); toast("업데이트 다운로드를 요청했습니다.") }
            }
            handler.post(poll)
        }
        dialog.setOnDismissListener { handler.removeCallbacks(poll) }
        dialog.show()
    }

    private fun installUpdate() {
        try {
            if (!packageManager.canRequestPackageInstalls()) {
                installAfterPermission = true
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            } else if (!preparingInstall) {
                preparingInstall = true
                toast("업데이트 파일을 확인하고 있습니다.")
                Thread({
                    val result = runCatching { AppUpdates.installIntent(applicationContext) }
                    runOnUiThread {
                        preparingInstall = false
                        if (!isFinishing && !isDestroyed) result.fold(
                            onSuccess = { startActivity(it) },
                            onFailure = { toast(it.localizedMessage ?: "업데이트 검증에 실패했습니다.") })
                    }
                }, "adshield-install-check").start()
            }
        } catch (e: Exception) { toast(e.localizedMessage ?: "업데이트를 설치할 수 없습니다.") }
    }

    private fun toast(message: String) = android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show()
    private fun date(time: Long) = if (time == 0L) "아직 없음" else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(time))

    private fun editRules(key: String, title: String) {
        val prefs = getSharedPreferences("rules", MODE_PRIVATE)
        val input = EditText(this).apply {
            hint = "한 줄에 도메인 하나\n예: ads.example.com"
            setText(prefs.getString(key, "")); minLines = 5; maxLines = 10
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setPadding(dp(24), dp(16), dp(24), dp(16))
        }
        val dialog = AlertDialog.Builder(this).setTitle(title)
            .setMessage("하위 도메인도 함께 적용됩니다. 허용 목록이 차단 목록보다 우선합니다. URL·경로·와일드카드는 지원하지 않습니다.")
            .setView(input).setNegativeButton("취소", null).setPositiveButton("저장", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                try {
                    val content = input.text.toString()
                    DomainRules.parse(content)
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                    Thread({
                        val outcome = runCatching { UserRules.replace(applicationContext, key, content) }
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) outcome.fold(onSuccess = { refresh(); dialog.dismiss() },
                                onFailure = { input.error = it.localizedMessage; dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true })
                        }
                    }, "adshield-rules-save").start()
                } catch (e: IllegalArgumentException) { input.error = e.message }
            }
        }
        dialog.show()
    }

    private fun showInfo() {
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)
        val server = DohServer.byId(prefs.getString("doh_server", null))
        AlertDialog.Builder(this).setTitle("AdShield ${BuildConfig.VERSION_NAME}")
            .setMessage("기본 DNS를 통한 광고·추적 도메인 조회를 기기에서 차단합니다.\n\n• 허용된 조회는 암호화 DNS(${server.label})로 HTTPS 전송합니다. 실패해도 평문 DNS로 전환하지 않으며(자동 전환을 켜면 다른 암호화 DNS 서버로 전환) 제공자마다 정책이 다를 수 있습니다.\n• 유튜브 광고 자동 건너뛰기를 켜면 접근성 서비스를 통해 유튜브 앱 화면에서 건너뛰기 버튼만 확인해 대신 누르며, 화면 내용을 저장하거나 전송하지 않습니다. (영상 내 스폰서 협찬 구간이나 피드 광고 카드는 지원하지 않습니다)\n• 보상형 광고를 위한 잠시 허용은 기기 전체에 적용됩니다. DNS 암호화는 유지되고 시간이 지나면 자동으로 차단합니다. 시청 보상을 보장하지는 않습니다. (AdGuard DNS 사용 시 서버 차단으로 인해 허용되지 않을 수 있습니다)\n• 필터는 StevenBlack + YousList 및 사용자/추천 필터를 HTTPS로 내려받습니다. 오류가 있으면 이전 목록을 유지합니다. 사용자 허용 목록이 우선합니다.\n• 특정 앱을 '앱별 제외'에 등록하면 해당 앱은 원래 DNS를 사용해 우회합니다.\n• 필터·업데이트 주기는 Android 절전 정책에 따라 늦어질 수 있습니다.\n• 웹 콘텐츠는 저장하지 않습니다. 최근 DNS 도메인 200건은 기기 메모리에만 임시 보관하고 VPN 종료·재연결 시 삭제합니다. 기록 화면에서 끄거나 지울 수 있습니다. 기록을 끄는 설정과 직접 추가한 허용·차단 규칙은 기기에 저장됩니다.\n• 앱 자체 보안 DNS, 직접 IP 통신, 캐시된 주소는 우회할 수 있습니다.\n• 같은 도메인의 광고 구분, 광고 자리 숨김, 클라이언트 TCP DNS는 아직 지원하지 않습니다.\n• 다른 VPN과 동시 사용, 항상 연결, ‘VPN 없는 연결 차단’은 지원하지 않습니다. IP를 숨기거나 일반 트래픽을 암호화하는 VPN은 아닙니다.\n• 앱 교체 시 VPN이 중단될 수 있어 업데이트 후 다시 연결해야 합니다.\n\n필터 출처·라이선스: github.com/StevenBlack/hosts / github.com/yous/YousList (MIT, CC BY 4.0 및 원본 소스별 라이선스)\n네트워크 라이브러리: OkHttp (Apache-2.0), AndroidX (Apache-2.0)")
            .setNeutralButton("오픈소스", { _, _ ->
                val text = assets.open("licenses.txt").bufferedReader().use { it.readText() }
                AlertDialog.Builder(this).setTitle("오픈소스 라이선스").setMessage(text).setPositiveButton("확인", null).show()
            }).setPositiveButton("확인", null).show()
    }

    private fun showSkipSetup() {
        val serviceOn = SkipSettings.serviceEnabled(this)
        val appOn = SkipSettings.enabled(this)
        val count = SkipSettings.count(this)
        val steps = if (serviceOn) "" else """
                [접근성 설정에서 이 앱이 회색으로 눌러지지 않을 때]
                Android 13 이상은 Play 스토어 밖에서 설치한 앱의 접근성 권한을 기본으로 막습니다(‘제한된 설정’).
                1. 아래 ‘앱 정보 열기’를 누릅니다.
                2. 오른쪽 위 ⋮(점 세 개) 메뉴 → ‘제한된 설정 허용’을 누르고 인증합니다. (⋮ 메뉴가 안 보이면 먼저 접근성 설정에서 이 앱을 한 번 눌러 안내 창을 띄운 뒤 다시 시도하세요.)
                3. ‘접근성 설정 열기’ → 설치된 앱 → AdShield 유튜브 광고 건너뛰기를 켭니다.

            """.trimIndent() + "\n\n"
        AlertDialog.Builder(this).setTitle("유튜브 광고 자동 건너뛰기")
            .setMessage(steps + """
                유튜브 앱에서 '건너뛰기' 버튼이 나타나면 대신 눌러 줍니다.

                • 건너뛸 수 없는 광고(15~30초)와 피드/검색 광고 카드는 건너뛰지 못합니다.
                • 건너뛰기 버튼이 뜨기까지 약 5초간은 광고가 정상 재생됩니다.
                • 영상 안의 자체 협찬(스폰서) 구간 건너뛰기는 지원하지 않습니다.
                • 접근성 권한을 사용합니다. 유튜브 앱(com.google.android.youtube) 화면 이벤트만 확인하며 화면 내용을 저장하거나 전송하지 않습니다.
                • 유튜브 앱 버전에 따라 건너뛰기 버튼 구조가 달라 동작하지 않을 수 있습니다.

                • 지금까지 건너뛴 횟수: ${count}회
                • 시스템 접근성 서비스 상태: ${if (serviceOn) "켜짐" else "꺼짐 (설정 필요)"}
                • 앱 내 동작 상태: ${if (appOn) "사용 중" else "꺼짐"}
            """.trimIndent())
            .setNegativeButton("닫기", null)
            .apply {
                if (serviceOn) setNeutralButton(if (appOn) "앱 동작 끄기" else "앱 동작 켜기") { _, _ ->
                    SkipSettings.setEnabled(this@MainActivity, !appOn)
                    toast(if (!appOn) "자동 건너뛰기를 켰습니다." else "자동 건너뛰기를 껐습니다.")
                } else setNeutralButton("앱 정보 열기") { _, _ ->
                    try {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                    } catch (e: Exception) {
                        toast("앱 정보를 열 수 없습니다: ${e.message}")
                    }
                }
            }
            .setPositiveButton("접근성 설정 열기") { _, _ ->
                SkipSettings.setEnabled(this, true)
                try {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } catch (e: Exception) {
                    toast("접근성 설정을 열 수 없습니다: ${e.message}")
                }
            }.show()
    }

    private fun restartIfActive() {
        if (ShieldState.active) {
            startForegroundService(Intent(this, DnsVpnService::class.java).setAction(DnsVpnService.RESTART))
        }
    }

    private fun showExcludedApps() {
        startActivity(Intent(this, AppExclusionsActivity::class.java))
    }

    private fun showDnsServers() {
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)
        val current = DohServer.all.indexOf(DohServer.byId(prefs.getString("doh_server", null)))
        AlertDialog.Builder(this).setTitle("DNS 서버")
            .setSingleChoiceItems(DohServer.all.map { it.label }.toTypedArray(), current) { dialog, i ->
                val chosen = DohServer.all[i]
                prefs.edit().putString("doh_server", chosen.id).apply()
                restartIfActive()
                dialog.dismiss()
                if (chosen.id == "adguard") {
                    toast("AdGuard DNS는 서버 자체에서 광고를 차단하므로, '잠시 허용'이나 허용 목록이 동작하지 않을 수 있습니다.")
                } else {
                    toast("${chosen.label} 서버로 변경했습니다.")
                }
            }.setNegativeButton("닫기", null).show()
    }

    private fun showFilterSources() {
        val items = arrayOf(
            "기본 필터 켜기/끄기",
            "추천 필터 추가 (HaGeZi)",
            "필터 직접 추가 (HTTPS URL)",
            "사용자 필터 목록 관리"
        )
        AlertDialog.Builder(this).setTitle("필터 목록 관리")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> showBuiltinFilters()
                    1 -> showPresetFilters()
                    2 -> promptAddCustomFilter()
                    3 -> showCustomFilters()
                }
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun showBuiltinFilters() {
        val names = FilterRepository.builtin.map { it.label }.toTypedArray()
        val checked = BooleanArray(FilterRepository.builtin.size) {
            FilterRepository.isBuiltinEnabled(this, FilterRepository.builtin[it].id)
        }
        AlertDialog.Builder(this).setTitle("기본 필터")
            .setMultiChoiceItems(names, checked) { _, i, on ->
                FilterRepository.setBuiltinEnabled(this, FilterRepository.builtin[i].id, on)
            }
            .setPositiveButton("적용") { _, _ ->
                Thread({
                    ShieldState.reload(applicationContext)
                    runOnUiThread { refresh(); toast("기본 필터 설정을 적용했습니다.") }
                }, "adshield-reload").start()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showPresetFilters() {
        val presets = FilterRepository.presets
        val items = presets.map { "${it.first}\n${it.second}" }.toTypedArray()
        AlertDialog.Builder(this).setTitle("추천 필터 추가")
            .setItems(items) { _, i ->
                val preset = presets[i]
                try {
                    FilterRepository.addCustom(this, preset.first, preset.second)
                    toast("${preset.first} 필터를 추가했습니다. 다운로드를 시작합니다.")
                    Thread({
                        Maintenance.refreshFilter(applicationContext)
                    }, "adshield-refresh").start()
                } catch (e: Exception) {
                    toast(e.message ?: "추가 실패")
                }
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun promptAddCustomFilter() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(16))
        }
        val nameInput = EditText(this).apply {
            hint = "필터 이름 (선택 사항)"
            maxLines = 1
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        val urlInput = EditText(this).apply {
            hint = "HTTPS 필터 URL\n예: https://example.com/hosts.txt"
            maxLines = 2
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        layout.addView(nameInput)
        layout.addView(urlInput)

        AlertDialog.Builder(this).setTitle("필터 직접 추가")
            .setMessage("HTTPS 주소여야 하며, hosts 형식 또는 줄당 도메인 1개 형식(HaGeZi 등)을 지원합니다. 최대 5개까지 추가할 수 있습니다.")
            .setView(layout)
            .setNegativeButton("취소", null)
            .setPositiveButton("추가") { _, _ ->
                val url = urlInput.text.toString().trim()
                val name = nameInput.text.toString().trim()
                try {
                    FilterRepository.addCustom(this, name, url)
                    toast("필터를 추가했습니다. 다운로드를 시작합니다.")
                    Thread({
                        Maintenance.refreshFilter(applicationContext)
                    }, "adshield-refresh").start()
                } catch (e: Exception) {
                    toast(e.message ?: "추가 실패")
                }
            }.show()
    }

    private fun showCustomFilters() {
        val custom = FilterRepository.customFilters(this)
        if (custom.isEmpty()) {
            toast("추가된 사용자 필터가 없습니다.")
            return
        }
        val items = custom.map { "${it.first}\n${it.second}" }.toTypedArray()
        AlertDialog.Builder(this).setTitle("사용자 필터 (클릭하여 삭제)")
            .setItems(items) { _, i ->
                val filter = custom[i]
                AlertDialog.Builder(this).setTitle("필터 삭제")
                    .setMessage("'${filter.first}' 필터를 삭제하시겠습니까?")
                    .setNegativeButton("취소", null)
                    .setPositiveButton("삭제") { _, _ ->
                        FilterRepository.removeCustom(this, filter.second)
                        Thread({
                            ShieldState.reload(applicationContext)
                            runOnUiThread { refresh(); toast("필터를 삭제했습니다.") }
                        }, "adshield-reload").start()
                    }.show()
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun showSettings() {
        val server = DohServer.byId(getSharedPreferences("ui", MODE_PRIVATE).getString("doh_server", null))
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(2), dp(20), dp(6)) }
        fun section(title: String) = content.addView(label(title, 13, mint, true).apply { setPadding(0, dp(16), 0, dp(2)) })
        fun detach(view: View) = (view.parent as? ViewGroup)?.removeView(view)
        section("DNS")
        content.addView(row("DNS 서버", server.label.substringBefore(" (")) { showDnsServers() })
        content.addView(settingSwitch("장애 시 다른 서버로 자동 전환", "doh_failover") { restartIfActive() })
        content.addView(settingSwitch("CNAME 위장 추적기 차단", "cname_block"))
        section("필터")
        detach(rulesCount); content.addView(rulesCount.apply { setPadding(0, dp(2), 0, 0) })
        detach(maintenanceStatus); content.addView(maintenanceStatus.apply { setPadding(0, dp(2), 0, dp(4)) })
        content.addView(row("필터 목록 관리", "") { showFilterSources() })
        content.addView(row("필터 지금 갱신", "") { Maintenance.refreshFilter(this); toast("필터 갱신을 요청했습니다.") })
        content.addView(settingSwitch("필터 자동 갱신", "auto_filter"))
        section("앱 업데이트")
        detach(updateStatus); content.addView(updateStatus.apply { setPadding(0, dp(2), 0, dp(4)) })
        content.addView(row("업데이트 확인·설치", "") { showUpdates() })
        content.addView(settingSwitch("새 버전 자동 확인", "auto_updates"))
        content.addView(settingSwitch("무제한 네트워크에서 자동 다운로드", "auto_download"))
        content.addView(settingSwitch("검토용 사전 릴리스 포함", "include_prerelease", false) { if (it) Maintenance.checkUpdates(this) })
        section("기타")
        content.addView(row("유튜브 광고 자동 건너뛰기", "") { showSkipSetup() })
        content.addView(row("작동 방식과 한계", "") { showInfo() })
        content.addView(label("DNS over HTTPS · ${BuildConfig.VERSION_NAME}", 12, muted).apply { setPadding(0, dp(16), 0, dp(4)) })
        refresh()
        AlertDialog.Builder(this).setTitle("설정")
            .setView(ScrollView(this).apply { addView(content) })
            .setPositiveButton("닫기", null).show()
    }

    /** 설정 안의 한 줄 항목: 왼쪽 제목, 오른쪽 현재 값과 화살표. */
    private fun row(title: String, value: String, click: () -> Unit): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(14), 0, dp(14))
        addView(label(title, 15, Color.WHITE), LinearLayout.LayoutParams(0, -2, 1f))
        if (value.isNotEmpty()) addView(label(value, 14, muted).apply { setPadding(0, 0, dp(8), 0) })
        addView(label("›", 18, muted))
        isFocusable = true; isClickable = true; setOnClickListener { click() }
    }

    private fun action(title: String, subtitle: String, click: () -> Unit): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = shape(Color.rgb(24, 38, 46), 14)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        addView(label("$title  ›", 16, Color.WHITE, true))
        addView(label(subtitle, 12, muted).apply { setPadding(0, dp(3), 0, 0) })
        isFocusable = true; isClickable = true; setOnClickListener { click() }
    }

    private fun label(text: String, size: Int, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text; textSize = size.toFloat(); setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }
    private fun shape(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
