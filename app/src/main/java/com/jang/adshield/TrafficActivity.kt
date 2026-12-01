package com.jang.adshield

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TrafficActivity : Activity() {
    private val ink = Color.rgb(16, 26, 32)
    private val mint = Color.rgb(145, 231, 196)
    private val muted = Color.rgb(164, 184, 191)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var search: EditText
    private lateinit var results: Spinner
    private lateinit var status: TextView
    private lateinit var list: ListView
    private var touching = false
    private var shown = emptyList<DnsQueryLog.Entry>()
    private var revision = -1L
    private var lastFilter = ""
    private var domainDialog: AlertDialog? = null
    private val clock = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private val adapter by lazy { Rows() }
    private val tick = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 1000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(ink)
            setPadding(dp(20), dp(20), dp(20), dp(12)); fitsSystemWindows = true
        }
        column.addView(Button(this).apply { text = "‹ 돌아가기"; isAllCaps = false; setOnClickListener { finish() } })
        column.addView(text("최근 DNS 도메인", 25, Color.WHITE))
        column.addView(text("이 VPN을 통과한 최근 200건입니다. 제외 앱·브라우저 자체 보안 DNS는 나타나지 않습니다. 통과는 AdShield가 조회를 허용했다는 뜻입니다.", 13, muted))
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        @Suppress("UseSwitchCompatOrMaterialCode")
        val record = Switch(this).apply {
            text = "기록 켜기"; setTextColor(mint); isChecked = ShieldState.queryLog.isEnabled()
            setOnCheckedChangeListener { _, enabled ->
                getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean("traffic_logging", enabled).apply()
                ShieldState.queryLog.setEnabled(enabled); refresh()
            }
        }
        controls.addView(record, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(Button(this).apply { text = "기록 지우기"; setOnClickListener { ShieldState.queryLog.clear(); refresh() } })
        column.addView(controls)
        search = EditText(this).apply { hint = "도메인 검색"; setSingleLine(true) }
        column.addView(search)
        results = Spinner(this).apply {
            adapter = ArrayAdapter(this@TrafficActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("전체", "차단", "통과", "일시 허용", "오류"))
        }
        column.addView(results)
        status = text("", 13, muted); column.addView(status)
        list = ListView(this).apply { dividerHeight = dp(1); adapter = this@TrafficActivity.adapter }
        list.setOnTouchListener { _, event ->
            touching = event.actionMasked != MotionEvent.ACTION_UP && event.actionMasked != MotionEvent.ACTION_CANCEL
            false
        }
        list.setOnItemClickListener { _, _, position, _ -> actions(shown[position]) }
        list.setOnItemLongClickListener { _, _, position, _ -> touching = false; actions(shown[position]); true }
        column.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        column.addView(text("도메인은 메모리에만 보관하며 VPN 종료·재연결 시 삭제합니다. 직접 추가한 허용·차단 규칙은 설정에 저장합니다.", 12, muted))
        setContentView(column)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { refresh() }
            override fun afterTextChanged(s: Editable?) {}
        })
        results.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) { refresh() }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }
    override fun onResume() { super.onResume(); handler.post(tick) }
    override fun onPause() {
        handler.removeCallbacks(tick); domainDialog?.dismiss(); domainDialog = null
        shown = emptyList(); adapter.notifyDataSetChanged(); touching = false
        super.onPause()
    }
    private fun refresh() {
        if (!::list.isInitialized) return
        val currentRevision = ShieldState.queryLog.version()
        if (currentRevision != revision) {
            revision = currentRevision; touching = false
            shown = emptyList(); adapter.notifyDataSetChanged()
            domainDialog?.dismiss(); domainDialog = null
        }
        if (touching) return
        val query = search.text.toString().trim().lowercase(Locale.ROOT)
        val all = ShieldState.queryLog.snapshot()
        val filtered = all.filter { it.domain.contains(query, ignoreCase = true) &&
            (results.selectedItemPosition <= 0 || it.decision.ordinal == results.selectedItemPosition - 1) }
        val filter = "${results.selectedItemPosition}:$query"
        if (filtered != shown) {
            val atTop = list.firstVisiblePosition == 0 && (list.getChildAt(0)?.top ?: 0) >= list.paddingTop
            shown = filtered; adapter.notifyDataSetChanged()
            if (atTop || filter != lastFilter) list.setSelection(0)
        }
        lastFilter = filter
        status.text = when {
            !ShieldState.queryLog.isEnabled() -> "기록이 꺼져 있습니다."
            !ShieldState.active -> "VPN을 켜면 새 요청이 표시됩니다."
            all.isEmpty() -> "아직 처리한 DNS 요청이 없습니다."
            filtered.isEmpty() -> "검색 조건에 맞는 요청이 없습니다."
            else -> "최근 ${all.size}건 중 ${filtered.size}건 · 탭하거나 길게 눌러 관리"
        }
    }
    private fun actions(entry: DnsQueryLog.Entry) {
        val valid = DomainRules.normalize(entry.domain) != null
        val options = if (valid) arrayOf("도메인 복사", "이 도메인 항상 허용", "이 도메인 차단", "직접 설정 해제") else arrayOf("도메인 복사")
        domainDialog = AlertDialog.Builder(this).setTitle(entry.domain).setItems(options) { _, which ->
            if (which == 0) {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("DNS domain", entry.domain))
                toast("도메인을 복사했습니다.")
            } else {
                val action = arrayOf(UserRules.Action.ALLOW, UserRules.Action.BLOCK, UserRules.Action.REMOVE)[which - 1]
                domainDialog = AlertDialog.Builder(this).setTitle(options[which])
                    .setMessage("${entry.domain}\n\n이 도메인과 하위 도메인에 적용됩니다. 허용 목록이 우선하며, DNS 서버 자체의 차단은 해제할 수 없습니다. 이미 캐시된 주소는 바로 바뀌지 않을 수 있습니다.")
                    .setNegativeButton("취소", null).setPositiveButton("적용") { _, _ ->
                        Thread({
                            val outcome = runCatching { UserRules.apply(applicationContext, entry.domain, action) }
                            runOnUiThread {
                                if (!isFinishing && !isDestroyed) outcome.fold(onSuccess = {
                                    toast(if (action == UserRules.Action.BLOCK && !ShieldState.rules.blocks(it))
                                        "상위 도메인의 허용 규칙이 우선하고 있습니다. 허용 목록을 확인해 주세요."
                                    else "규칙을 저장했습니다. 새 DNS 조회부터 적용됩니다.")
                                }, onFailure = { toast(it.localizedMessage ?: "규칙 저장 실패") })
                            }
                        }, "adshield-domain-rule").start()
                    }.show()
            }
        }.setNegativeButton("닫기", null).show()
    }
    private inner class Rows : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = shown[position].id
        override fun hasStableIds() = true
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val entry = shown[position]
            val row = convertView as? LinearLayout ?: LinearLayout(this@TrafficActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(0, dp(12), 0, dp(12))
                addView(text("", 16, Color.WHITE)); addView(text("", 12, mint))
            }
            val label = when (entry.decision) {
                DnsQueryLog.Decision.BLOCKED -> "차단"
                DnsQueryLog.Decision.ALLOWED -> "통과"
                DnsQueryLog.Decision.PAUSED -> "일시 허용"
                DnsQueryLog.Decision.ERROR -> "오류"
            }
            val color = when (entry.decision) {
                DnsQueryLog.Decision.BLOCKED, DnsQueryLog.Decision.ERROR -> Color.rgb(255, 174, 159)
                else -> mint
            }
            val type = when (entry.queryType) { 1 -> "A"; 28 -> "AAAA"; 65 -> "HTTPS"; else -> "TYPE ${entry.queryType}" }
            (row.getChildAt(0) as TextView).text = entry.domain
            (row.getChildAt(1) as TextView).apply {
                text = "${clock.format(Date(entry.timeMillis))} · $label · $type · ${entry.durationMillis}ms · 응답 ${entry.responseCode}"
                setTextColor(color)
            }
            return row
        }
    }
    private fun text(value: String, size: Int, color: Int) = TextView(this).apply { text = value; textSize = size.toFloat(); setTextColor(color) }
    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
    private fun toast(value: String) = Toast.makeText(this, value, Toast.LENGTH_LONG).show()
}
