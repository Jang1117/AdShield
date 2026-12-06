package com.jang.adshield

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import java.util.Locale

/** A resizeable full-screen picker; selecting never depends on ListView choice-mode dispatch. */
class AppExclusionsActivity : Activity() {
    private data class App(val pkg: String, val label: String)
    private lateinit var original: Set<String>
    private val selected = mutableSetOf<String>()
    private var apps = emptyList<App>()
    private var visible = emptyList<App>()
    private var loaded = false
    private lateinit var search: EditText
    private lateinit var selectedOnly: CheckBox
    private lateinit var status: TextView
    private lateinit var empty: TextView
    private lateinit var apply: Button
    private lateinit var list: ListView
    private val rows by lazy { Rows() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        original = AppExclusions.get(this)
        selected.addAll(savedInstanceState?.getStringArrayList("selected")?.toSet() ?: original)
        val column = LinearLayout(this).apply {
            id = R.id.exclusions_root
            orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; isFocusableInTouchMode = true
            setBackgroundColor(Color.rgb(16, 26, 32)); setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        val header = LinearLayout(this).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
        header.addView(Button(this).apply { text = "‹"; contentDescription = "취소하고 돌아가기"; setOnClickListener { finish() } })
        header.addView(label("앱별 제외", 24))
        column.addView(header)
        column.addView(label("선택한 앱은 광고 차단·암호화 DNS를 우회합니다. 적용한 뒤 실행 중인 게임을 다시 실행해 주세요.", 13))
        search = EditText(this).apply {
            id = R.id.exclusions_search; hint = "앱 이름 또는 패키지명 검색"; setSingleLine(true)
            setText(savedInstanceState?.getString("query", "") ?: "")
        }
        column.addView(search)
        selectedOnly = CheckBox(this).apply {
            id = R.id.exclusions_selected_only; text = "제외한 앱만 보기"
            isChecked = savedInstanceState?.getBoolean("selected_only", false) ?: false
        }
        column.addView(selectedOnly)
        status = label("앱 목록을 불러오는 중…", 13).apply { id = R.id.exclusions_status }
        column.addView(status)
        val frame = FrameLayout(this)
        list = ListView(this).apply { id = R.id.exclusions_list; adapter = rows; dividerHeight = dp(1) }
        empty = label("앱 목록을 불러오는 중…", 15).apply { gravity = android.view.Gravity.CENTER }
        frame.addView(list, FrameLayout.LayoutParams(-1, -1))
        frame.addView(empty, FrameLayout.LayoutParams(-1, -1))
        column.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        val buttons = LinearLayout(this)
        buttons.addView(Button(this).apply { id = R.id.exclusions_cancel; text = "취소"; setOnClickListener { finish() } }, LinearLayout.LayoutParams(0, -2, 1f))
        buttons.addView(Button(this).apply { id = R.id.exclusions_clear; text = "모두 해제"; setOnClickListener { selected.clear(); refresh() } }, LinearLayout.LayoutParams(0, -2, 1f))
        apply = Button(this).apply {
            id = R.id.exclusions_apply; text = "적용"; isEnabled = false
            setOnClickListener {
                if (selected != original) {
                    AppExclusions.set(this@AppExclusionsActivity, selected)
                    if (ShieldState.active) startForegroundService(Intent(this@AppExclusionsActivity, DnsVpnService::class.java).setAction(DnsVpnService.RESTART))
                    Toast.makeText(this@AppExclusionsActivity, "제외 설정을 저장했습니다. 실행 중인 게임을 다시 실행해 주세요.", Toast.LENGTH_LONG).show()
                }
                finish()
            }
        }
        buttons.addView(apply, LinearLayout.LayoutParams(0, -2, 1f))
        column.addView(buttons)
        setContentView(column)
        column.requestFocus()
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { refresh() }
            override fun afterTextChanged(s: Editable?) {}
        })
        selectedOnly.setOnCheckedChangeListener { _, _ -> refresh() }
        loadApps()
    }

    private fun loadApps() {
        Thread({
            val result = runCatching {
                packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    .map { App(it.activityInfo.packageName, it.loadLabel(packageManager).toString()) }
                    .filter { it.pkg != packageName && it.pkg !in AppExclusions.ALWAYS }.distinctBy { it.pkg }.sortedBy { it.label.lowercase(Locale.getDefault()) }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.fold(onSuccess = { found ->
                    val names = found.map { it.pkg }.toSet()
                    apps = found + selected.filter { it !in names }.map { App(it, "저장된 앱 · 현재 실행 목록에 없음") }
                    loaded = true; apply.isEnabled = true; refresh()
                }, onFailure = {
                    empty.text = "앱 목록을 읽지 못했습니다. 화면을 다시 열어 주세요."
                    status.text = "앱 목록 읽기 실패"
                })
            }
        }, "adshield-app-list").start()
    }

    private fun refresh() {
        if (!loaded) return
        val query = search.text.toString().trim().lowercase(Locale.ROOT)
        visible = apps.filter { (!selectedOnly.isChecked || it.pkg in selected) &&
            (it.label.lowercase(Locale.ROOT).contains(query) || it.pkg.lowercase(Locale.ROOT).contains(query)) }
        rows.notifyDataSetChanged()
        status.text = "제외 ${selected.size}개 · 검색 결과 ${visible.size}개"
        empty.visibility = if (visible.isEmpty()) View.VISIBLE else View.GONE
        empty.text = when {
            apps.isEmpty() -> "실행 아이콘이 있는 앱을 찾지 못했습니다."
            selectedOnly.isChecked && selected.isEmpty() -> "제외한 앱이 없습니다. 필터를 끄고 앱을 선택하세요."
            else -> "검색 조건에 맞는 앱이 없습니다."
        }
    }

    private fun change(pkg: String, checked: Boolean) {
        if (checked) selected.add(pkg) else selected.remove(pkg)
        if (selectedOnly.isChecked) refresh() else status.text = "제외 ${selected.size}개 · 검색 결과 ${visible.size}개"
    }

    private inner class Rows : BaseAdapter() {
        override fun getCount() = visible.size
        override fun getItem(position: Int) = visible[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val app = visible[position]
            val row = convertView as? LinearLayout ?: LinearLayout(this@AppExclusionsActivity).apply {
                gravity = android.view.Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(12), dp(8), dp(12))
                val texts = LinearLayout(this@AppExclusionsActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(label("", 17)); addView(label("", 12))
                }
                addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
                addView(CheckBox(this@AppExclusionsActivity).apply { id = R.id.exclusions_row_check; isFocusable = false })
            }
            val texts = row.getChildAt(0) as LinearLayout
            (texts.getChildAt(0) as TextView).text = app.label
            (texts.getChildAt(1) as TextView).text = app.pkg
            val checkbox = row.getChildAt(1) as CheckBox
            checkbox.setOnCheckedChangeListener(null)
            checkbox.contentDescription = "${app.label} 제외"
            checkbox.isChecked = app.pkg in selected
            checkbox.setOnCheckedChangeListener { _, checked -> change(app.pkg, checked) }
            row.setOnClickListener { checkbox.isChecked = !checkbox.isChecked }
            return row
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putStringArrayList("selected", ArrayList(selected))
        outState.putString("query", search.text.toString())
        outState.putBoolean("selected_only", selectedOnly.isChecked)
        super.onSaveInstanceState(outState)
    }
    private fun label(value: String, size: Int) = TextView(this).apply { text = value; textSize = size.toFloat(); setTextColor(Color.WHITE) }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
}
