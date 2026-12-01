package com.jang.adshield

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.widget.*
import java.util.Locale

object AppExclusionsDialog {
    private data class App(val pkg: String, val label: String)
    @Volatile private var loading = false
    fun show(activity: Activity, applied: () -> Unit) {
        if (loading) return
        loading = true
        Toast.makeText(activity, "앱 목록을 불러옵니다.", Toast.LENGTH_SHORT).show()
        Thread({
            val result = runCatching {
                val pm = activity.packageManager
                val selected = AppExclusions.get(activity)
                val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    .map { App(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
                    .filter { it.pkg != activity.packageName }.distinctBy { it.pkg }.toMutableList()
                val visible = apps.map { it.pkg }.toSet()
                selected.filter { it !in visible }.forEach { apps += App(it, "저장된 앱 · 현재 실행 목록에 없음") }
                apps.sortedBy { it.label.lowercase(Locale.getDefault()) }
            }
            activity.runOnUiThread {
                loading = false
                if (!activity.isFinishing && !activity.isDestroyed) result.fold(
                    onSuccess = { render(activity, it, applied) },
                    onFailure = { Toast.makeText(activity, "앱 목록을 읽을 수 없습니다.", Toast.LENGTH_LONG).show() })
            }
        }, "adshield-app-list").start()
    }

    private fun render(activity: Activity, apps: List<App>, applied: () -> Unit) {
        fun dp(n: Int) = (n * activity.resources.displayMetrics.density).toInt()
        val original = AppExclusions.get(activity)
        val selected = original.toMutableSet()
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), 0, dp(20), 0)
        }
        val search = EditText(activity).apply { hint = "앱 이름 또는 패키지명 검색"; setSingleLine(true) }
        val count = TextView(activity).apply { setTextColor(Color.WHITE); setPadding(0, dp(8), 0, dp(8)) }
        val selectedOnly = CheckBox(activity).apply { text = "제외한 앱만 보기" }
        val list = ListView(activity).apply { choiceMode = ListView.CHOICE_MODE_MULTIPLE }
        column.addView(search); column.addView(count); column.addView(selectedOnly)
        column.addView(list, LinearLayout.LayoutParams(-1, dp(300).coerceAtMost(activity.resources.displayMetrics.heightPixels / 3)))
        var visible = emptyList<App>()
        fun refresh() {
            val query = search.text.toString().trim().lowercase(Locale.ROOT)
            visible = apps.filter { (!selectedOnly.isChecked || it.pkg in selected) &&
                (it.label.lowercase(Locale.ROOT).contains(query) || it.pkg.lowercase(Locale.ROOT).contains(query)) }
            list.adapter = ArrayAdapter(activity, android.R.layout.simple_list_item_multiple_choice,
                visible.map { "${it.label}\n${it.pkg}" })
            list.clearChoices()
            visible.forEachIndexed { i, app -> list.setItemChecked(i, app.pkg in selected) }
            count.text = "제외 ${selected.size}개 · 검색 결과 ${visible.size}개"
        }
        list.setOnItemClickListener { _, _, index, _ ->
            val app = visible[index]
            if (!selected.add(app.pkg)) selected.remove(app.pkg)
            if (selectedOnly.isChecked) refresh() else count.text = "제외 ${selected.size}개 · 검색 결과 ${visible.size}개"
        }
        selectedOnly.setOnCheckedChangeListener { _, _ -> refresh() }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { refresh() }
            override fun afterTextChanged(s: Editable?) {}
        })
        val dialog = AlertDialog.Builder(activity).setTitle("앱별 제외")
            .setMessage("선택한 앱은 VPN 전체를 우회해 광고 차단과 AdShield의 암호화 DNS를 사용하지 않습니다. 보상형 광고 게임만 선택해 보세요. 실행 아이콘이 있는 앱을 표시합니다. 적용하면 VPN을 다시 연결하고 최근 기록을 비웁니다.")
            .setView(column).setNegativeButton("취소", null).setNeutralButton("모두 해제", null)
            .setPositiveButton("적용", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { selected.clear(); refresh() }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (selected != original) {
                    AppExclusions.set(activity, selected)
                    applied()
                }
                dialog.dismiss()
            }
        }
        refresh(); dialog.show()
    }
}
