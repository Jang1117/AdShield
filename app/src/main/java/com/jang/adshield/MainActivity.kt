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
import android.view.View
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
    private lateinit var status: TextView
    private lateinit var description: TextView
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
        column.addView(label("AdShield", 28, Color.WHITE, true))
        column.addView(label("내 기기에서 시작하는 광고 차단", 14, muted).apply { setPadding(0, dp(6), 0, dp(28)) })

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(26), dp(24), dp(26))
            background = shape(Color.rgb(29, 46, 53), 24)
        }
        card.addView(label("◈   DNS PROTECTION", 12, mint, true))
        status = label("차단이 꺼져 있습니다", 26, Color.WHITE, true).apply { setPadding(0, dp(20), 0, dp(10)) }
        card.addView(status)
        description = label("", 14, muted)
        card.addView(description)
        toggle = Button(this).apply {
            isAllCaps = false; textSize = 17f; setTextColor(ink); background = shape(mint, 16)
            setOnClickListener {
                if (ShieldState.active) startService(Intent(this@MainActivity, DnsVpnService::class.java).setAction(DnsVpnService.STOP))
                else prepareVpn()
                refresh()
            }
        }
        card.addView(toggle, LinearLayout.LayoutParams(-1, dp(58)).apply { topMargin = dp(24) })
        pauseButton = Button(this).apply {
            isAllCaps = false; textSize = 15f; setTextColor(mint); background = shape(Color.rgb(39, 62, 68), 16)
            setOnClickListener {
                if (ShieldState.paused()) {
                    startService(Intent(this@MainActivity, DnsVpnService::class.java).setAction(DnsVpnService.RESUME))
                } else showPauseOptions()
            }
        }
        card.addView(pauseButton, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(12) })
        column.addView(card)

        column.addView(label("이번 실행", 15, muted, true).apply { setPadding(0, dp(28), 0, dp(12)) })
        stats = label("", 21, Color.WHITE, true).apply { setLineSpacing(dp(7).toFloat(), 1f) }
        column.addView(stats)
        rulesCount = label("", 13, muted).apply { setPadding(0, dp(10), 0, dp(24)) }
        column.addView(rulesCount)

        column.addView(label("내 필터", 20, Color.WHITE, true))
        column.addView(action("차단 목록", "추가로 차단할 도메인을 관리합니다") { editRules("blocked", "차단 목록") })
        column.addView(action("허용 목록", "차단에서 제외할 도메인을 관리합니다") { editRules("allowed", "허용 목록") })
        column.addView(action("앱별 제외", "선택한 앱은 차단하지 않고 원래 DNS를 사용합니다") { showExcludedApps() })
        column.addView(action("최근 차단 도메인", "이번 연결에서 막은 도메인 20개 · 저장하지 않음") { showRecentBlocked() })
        column.addView(action("필터 목록 관리", "기본 목록 켜기/끄기 · 추천 목록 · 사용자 목록 추가") { showFilterSources() })
        column.addView(label("자동 관리", 20, Color.WHITE, true).apply { setPadding(0, dp(28), 0, dp(8)) })
        maintenanceStatus = label("", 13, muted)
        column.addView(maintenanceStatus)
        column.addView(action("필터 지금 갱신", "StevenBlack + 한국 사이트용 YousList · 매일 갱신") {
            Maintenance.refreshFilter(this); toast("필터 갱신을 요청했습니다.")
        })
        column.addView(settingSwitch("필터 자동 갱신", "auto_filter"))
        column.addView(action("DNS 서버", "허용된 조회를 보낼 암호화 DNS 서버") { showDnsServers() })
        updateStatus = label("", 14, mint).apply { setPadding(0, dp(20), 0, dp(8)) }
        column.addView(updateStatus)
        column.addView(action("앱 업데이트", "GitHub 릴리스 확인 · 다운로드 · 설치") { showUpdates() })
        column.addView(settingSwitch("새 버전 자동 확인", "auto_updates"))
        column.addView(settingSwitch("무제한 네트워크에서 자동 다운로드", "auto_download"))
        column.addView(settingSwitch("검토용 사전 릴리스 포함", "include_prerelease", false) { if (it) Maintenance.checkUpdates(this) })
        column.addView(label("유튜브", 20, Color.WHITE, true).apply { setPadding(0, dp(28), 0, dp(8)) })
        column.addView(action("유튜브 광고 자동 건너뛰기", "건너뛰기 버튼이 뜨는 광고 자동 클릭 · 접근성 권한 필요") { showSkipSetup() })
        column.addView(action("작동 방식과 한계", "연결·개인정보·지원 범위 안내") { showInfo() })
        column.addView(label("DNS over HTTPS · ${BuildConfig.VERSION_NAME}", 12, muted).apply { setPadding(0, dp(28), 0, 0) })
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
        pauseButton.isEnabled = active
        pauseButton.alpha = if (active) 1f else 0.5f
        pauseButton.text = if (paused) "지금 차단 재개" else "보상형 광고 · 잠시 허용"
        toggle.text = if (active) "차단 끄기" else "차단 켜기"
        stats.text = getString(R.string.stats, ShieldState.blocked.get(), ShieldState.queries.get())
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
        updateStatus.text = when {
            AppUpdates.busy -> "업데이트를 확인하거나 내려받고 있습니다…"
            available != null -> "새 버전 ${available.name}" + if (AppUpdates.ready(this)) " · 설치 준비 완료" else " · 다운로드 가능"
            else -> "현재 버전 ${BuildConfig.VERSION_NAME} · 자동 업데이트 확인"
        }
    }

    private fun prepareVpn() {
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)
        val server = DohServer.byId(prefs.getString("doh_server", null))
        if (!prefs.getBoolean("disclosure_doh", false)) {
            AlertDialog.Builder(this).setTitle("DNS 필터 연결 안내")
                .setMessage("AdShield는 로컬 VPN으로 기본 DNS 요청만 처리합니다. 광고·추적 도메인은 기기에서 차단하며, 허용된 조회는 ${server.label}로 HTTPS 암호화하여 전송합니다. 웹페이지와 HTTPS 내용을 복호화하지 않고 조회 도메인 기록을 저장하지 않습니다.\n\n보상형 광고를 위해 잠시 허용하면 선택한 시간 동안 기기 전체의 도메인 차단이 해제됩니다. DNS 암호화는 유지되며 시간이 지나면 차단이 자동 재개됩니다. 광고 시청 보상은 게임이 결정합니다.\n\n다른 VPN과 동시에 사용할 수 없습니다. 자체 보안 DNS를 쓰는 앱과 일부 광고는 차단되지 않습니다. Android VPN 설정의 ‘VPN 없는 연결 차단’은 꺼 두세요.")
                .setNegativeButton("취소", null).setPositiveButton("계속") { _, _ ->
                    prefs.edit().putBoolean("disclosure_doh", true).apply(); requestConnection()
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
                    val parsed = DomainRules.parse(input.text.toString())
                    prefs.edit().putString(key, parsed.joinToString("\n")).apply()
                    ShieldState.reload(this); refresh(); dialog.dismiss()
                } catch (e: IllegalArgumentException) { input.error = e.message }
            }
        }
        dialog.show()
    }

    private fun showInfo() {
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)
        val server = DohServer.byId(prefs.getString("doh_server", null))
        AlertDialog.Builder(this).setTitle("AdShield ${BuildConfig.VERSION_NAME}")
            .setMessage("기본 DNS를 통한 광고·추적 도메인 조회를 기기에서 차단합니다.\n\n• 허용된 조회는 암호화 DNS(${server.label})로 HTTPS 전송합니다. 실패해도 평문 DNS로 전환하지 않으며 제공자마다 정책이 다를 수 있습니다.\n• 유튜브 광고 자동 건너뛰기를 켜면 접근성 서비스를 통해 유튜브 앱 화면에서 건너뛰기 버튼만 확인해 대신 누르며, 화면 내용을 저장하거나 전송하지 않습니다. (영상 내 스폰서 협찬 구간이나 피드 광고 카드는 지원하지 않습니다)\n• 보상형 광고를 위한 잠시 허용은 기기 전체에 적용됩니다. DNS 암호화는 유지되고 시간이 지나면 자동으로 차단합니다. 시청 보상을 보장하지는 않습니다. (AdGuard DNS 사용 시 서버 차단으로 인해 허용되지 않을 수 있습니다)\n• 필터는 StevenBlack + YousList 및 사용자/추천 필터를 HTTPS로 내려받습니다. 오류가 있으면 이전 목록을 유지합니다. 사용자 허용 목록이 우선합니다.\n• 특정 앱을 '앱별 제외'에 등록하면 해당 앱은 원래 DNS를 사용해 우회합니다.\n• 필터·업데이트 주기는 Android 절전 정책에 따라 늦어질 수 있습니다.\n• 조회 도메인 기록과 웹 콘텐츠를 저장하지 않습니다. 단, 이번 연결 중 최근 차단 20개는 메모리에만 임시 보관하여 표시하며 연결 종료 시 완전히 삭제됩니다.\n• 앱 자체 보안 DNS, 직접 IP 통신, 캐시된 주소는 우회할 수 있습니다.\n• 같은 도메인의 광고 구분, 광고 자리 숨김, 클라이언트 TCP DNS는 아직 지원하지 않습니다.\n• 다른 VPN과 동시 사용, 항상 연결, ‘VPN 없는 연결 차단’은 지원하지 않습니다. IP를 숨기거나 일반 트래픽을 암호화하는 VPN은 아닙니다.\n• 앱 교체 시 VPN이 중단될 수 있어 업데이트 후 다시 연결해야 합니다.\n\n필터 출처·라이선스: github.com/StevenBlack/hosts / github.com/yous/YousList (MIT, CC BY 4.0 및 원본 소스별 라이선스)\n네트워크 라이브러리: OkHttp (Apache-2.0), AndroidX (Apache-2.0)")
            .setNeutralButton("오픈소스", { _, _ ->
                val text = assets.open("licenses.txt").bufferedReader().use { it.readText() }
                AlertDialog.Builder(this).setTitle("오픈소스 라이선스").setMessage(text).setPositiveButton("확인", null).show()
            }).setPositiveButton("확인", null).show()
    }

    private fun showSkipSetup() {
        val serviceOn = SkipSettings.serviceEnabled(this)
        val appOn = SkipSettings.enabled(this)
        val count = SkipSettings.count(this)
        AlertDialog.Builder(this).setTitle("유튜브 광고 자동 건너뛰기")
            .setMessage("""
                유튜브 앱에서 '건너뛰기' 버튼이 나타나면 대신 눌러 줍니다.

                • 건너뛸 수 없는 광고(15~30초)와 피드/검색 광고 카드는 건너뛰지 못합니다.
                • 건너뛰기 버튼이 뜨기까지 약 5초간은 광고가 정상 재생됩니다.
                • 영상 안의 자체 협찬(스폰서) 구간 건너뛰기는 지원하지 않습니다.
                • 접근성 권한을 사용합니다. 유튜브 앱(com.google.android.youtube) 화면 이벤트만 확인하며 화면 내용을 저장하거나 전송하지 않습니다.
                • 안드로이드 13 이상에서 직접 설치한 앱은 시스템 설정 > 앱 정보에서 '제한된 설정 허용'이 먼저 필요할 수 있습니다.

                • 지금까지 건너뛴 횟수: ${count}회
                • 시스템 접근성 서비스 상태: ${if (serviceOn) "켜짐" else "꺼짐 (설정 필요)"}
                • 앱 내 동작 상태: ${if (appOn) "사용 중" else "꺼짐"}
            """.trimIndent())
            .setNegativeButton("닫기", null)
            .setNeutralButton(if (appOn) "앱 동작 끄기" else "앱 동작 켜기") { _, _ ->
                SkipSettings.setEnabled(this, !appOn)
                toast(if (!appOn) "자동 건너뛰기를 켰습니다." else "자동 건너뛰기를 껐습니다.")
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
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .filter { it.first != packageName }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
        if (apps.isEmpty()) {
            toast("실행 가능한 앱을 찾을 수 없습니다.")
            return
        }
        val selected = AppExclusions.get(this).toMutableSet()
        val checked = BooleanArray(apps.size) { apps[it].first in selected }
        AlertDialog.Builder(this).setTitle("차단에서 제외할 앱")
            .setMessage("선택한 앱은 광고 차단과 암호화 DNS를 거치지 않고 원래 DNS를 사용합니다. 게임 전용으로 권장합니다.")
            .setMultiChoiceItems(apps.map { it.second }.toTypedArray(), checked) { _, i, on ->
                if (on) selected += apps[i].first else selected -= apps[i].first
            }
            .setNegativeButton("취소", null)
            .setPositiveButton("저장") { _, _ ->
                AppExclusions.set(this, selected)
                restartIfActive()
                toast("제외 앱 목록을 저장했습니다.")
            }
            .show()
    }

    private fun showRecentBlocked() {
        val items = ShieldState.recentBlocked()
        if (items.isEmpty()) {
            toast("이번 연결에서 차단한 도메인이 아직 없습니다.")
            return
        }
        AlertDialog.Builder(this).setTitle("최근 차단한 도메인")
            .setItems(items.toTypedArray()) { _, i -> confirmAllow(items[i]) }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun confirmAllow(domain: String) {
        AlertDialog.Builder(this).setTitle("허용 목록에 추가")
            .setMessage("$domain 과 하위 도메인을 허용합니다. 광고·추적 도메인이면 광고가 다시 나올 수 있습니다.")
            .setNegativeButton("취소", null)
            .setPositiveButton("허용") { _, _ ->
                Thread({
                    ShieldState.allow(applicationContext, domain)
                    runOnUiThread { refresh(); toast("허용 목록에 추가했습니다.") }
                }, "adshield-allow").start()
            }.show()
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

    private fun action(title: String, subtitle: String, click: () -> Unit): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(18), dp(18), dp(18))
        background = shape(Color.rgb(24, 38, 46), 16)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        addView(label("$title  ›", 17, Color.WHITE, true))
        addView(label(subtitle, 13, muted).apply { setPadding(0, dp(5), 0, 0) })
        isFocusable = true; isClickable = true; setOnClickListener { click() }
    }

    private fun label(text: String, size: Int, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text; textSize = size.toFloat(); setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }
    private fun shape(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
