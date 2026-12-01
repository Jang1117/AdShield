# 유튜브 광고 자동 건너뛰기 구현 가이드

작성일: 2026-12-01
기준 버전: v0.2.5
대상: 새 접근성 서비스, `AndroidManifest.xml`, `MainActivity.kt`, `res/xml`, README

## 요약

유튜브 광고는 영상과 같은 서버(`googlevideo.com`)에서 영상 스트림에 끼워져 내려온다고 알려져 있어 DNS 차단으로는 막을 수 없습니다. 그래서 "건너뛰기"를 구현하는 방법은 **Android 접근성 서비스가 유튜브 앱 화면의 '건너뛰기' 버튼을 찾아 대신 누르는 방식**뿐입니다.

이 방식으로 줄일 수 있는 광고와 없는 광고가 분명히 나뉩니다.

| 광고 종류 | 처리 |
|---|---|
| 5초 뒤 건너뛰기 버튼이 뜨는 광고 | 버튼이 뜨면 자동으로 누름 (그 5초는 광고가 재생됨) |
| 건너뛸 수 없는 광고(15~30초) | **처리 못 함** |
| 화면 위 배너·오버레이 광고, 쇼츠 광고 | **처리 못 함** |
| 피드·검색의 '스폰서' 광고 카드, 영상 안 협찬 구간 | **보류·제외** (처리 못 함, 5.1절 참고) |

> 이 문서의 코드는 설계안이며 아직 빌드하거나 기기에서 실행하지 않았습니다. 유튜브 앱의 현재 버튼 식별자와 문구는 **확인하지 못했습니다.** 2절의 방법으로 먼저 확인해야 합니다.

## 1. 먼저 결정할 것

### 1.1 같은 앱에 넣을 것인가, 별도 앱으로 만들 것인가

| | 같은 앱(AdShield)에 추가 | 별도 앱으로 분리 (권장) |
|---|---|---|
| 개인정보 방침 | "화면 내용을 읽지 않는다"는 지금의 설명과 충돌 | 광고 차단 앱은 그대로, 접근성 앱만 별도 안내 |
| Play Protect | 접근성 권한을 요청하는 직접 설치 앱은 더 엄격하게 검사받는다고 알려져 있음. 이미 0.2.1이 설치 차단된 기록이 있어 **위험 증가** | 위험이 새 앱에만 한정 |
| 유지보수 | 한 곳 | 저장소·서명·릴리스 파이프라인이 하나 더 필요 |
| 사용자 | 설치 한 번 | 앱 두 개 |

Play Protect 판정 기준은 이번 조사로 확인하지 못했습니다. 위 평가는 일반적으로 알려진 동작을 기준으로 한 우려입니다. 이미 설치 차단 문제를 안고 있으므로, **별도 앱으로 분리하는 것을 권합니다.** 아래 코드는 어느 쪽이든 그대로 쓸 수 있습니다.

### 1.2 약관과 보안

- 구글은 광고 차단과 자동 건너뛰기가 유튜브 이용약관 위반일 수 있다고 안내합니다. 사용자가 감수할 판단이라는 점을 앱 안내에 적습니다.
- 접근성 권한은 화면의 내용을 읽을 수 있는 강한 권한입니다. 이 앱은 아래 제한을 코드와 설정으로 강제합니다.

## 2. 구현 전 확인: 유튜브 건너뛰기 버튼 찾기

유튜브 앱의 버튼 식별자와 문구는 앱 업데이트로 바뀔 수 있습니다. 추측으로 넣지 말고 광고가 재생 중인 기기에서 화면 구조를 직접 떠서 확인합니다.

1. USB 디버깅을 켜고 PC에 연결합니다.
2. 유튜브에서 건너뛰기 버튼이 보이는 광고를 재생합니다.
3. 버튼이 보이는 상태에서 PC에서 실행합니다.
   ```powershell
   adb shell uiautomator dump /sdcard/ui.xml
   adb pull /sdcard/ui.xml
   ```
4. `ui.xml`에서 `skip` 또는 "건너뛰기"가 들어간 노드를 찾아 다음을 기록합니다.
   - `resource-id` (예: `com.google.android.youtube:id/...`)
   - `text`와 `content-desc`
   - `clickable` 값, 부모 노드가 눌리는지
   - 유튜브 앱 버전 (설정 → 앱 정보)
5. 광고가 아닌 일반 영상 화면에서도 같은 덤프를 떠서, 같은 식별자나 문구가 광고 외 화면에 나오지 않는지 확인합니다.

이 과정에서 얻은 값을 아래 코드의 `SKIP_IDS`와 `SKIP_LABELS`에 넣습니다.

## 3. 구현

### 3.1 서비스 설정: `res/xml/youtube_skip_service.xml`

```xml
<?xml version="1.0" encoding="utf-8"?>
<accessibility-service xmlns:android="http://schemas.android.com/apk/res/android"
    android:description="@string/skip_service_description"
    android:packageNames="com.google.android.youtube"
    android:accessibilityEventTypes="typeWindowContentChanged|typeWindowStateChanged"
    android:accessibilityFeedbackType="feedbackGeneric"
    android:accessibilityFlags="flagReportViewIds"
    android:canRetrieveWindowContent="true"
    android:notificationTimeout="300" />
```

- `packageNames`가 **유튜브 앱 하나로 제한**합니다. 다른 앱의 화면 이벤트는 서비스에 전달되지 않습니다.
- `flagReportViewIds`는 버튼의 `resource-id`를 읽기 위해 필요합니다.
- `notificationTimeout`(300ms)으로 이벤트가 몰려도 처리 빈도를 제한합니다.

`res/values/strings.xml`:

```xml
<string name="skip_service_description">유튜브 앱에서 건너뛰기 버튼이 나타나면 대신 눌러 줍니다. 유튜브 앱 화면만 확인하며 내용을 저장하거나 전송하지 않습니다.</string>
```

### 3.2 매니페스트

```xml
<service android:name=".YouTubeSkipService"
    android:label="유튜브 광고 건너뛰기"
    android:exported="true"
    android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE">
    <intent-filter>
        <action android:name="android.accessibilityservice.AccessibilityService" />
    </intent-filter>
    <meta-data android:name="android.accessibilityservice" android:resource="@xml/youtube_skip_service" />
</service>
```

`exported="true"`는 시스템이 서비스를 연결해야 하기 때문입니다. `BIND_ACCESSIBILITY_SERVICE` 권한이 있어 시스템만 연결할 수 있습니다.

### 3.3 서비스 본체

```kotlin
package com.jang.adshield

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class YouTubeSkipService : AccessibilityService() {
    private var lastClick = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.packageName != YOUTUBE || !SkipSettings.enabled(this)) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastClick < 1000) return                 // 연속 클릭 방지
        val root = rootInActiveWindow ?: return
        try {
            val button = findSkipButton(root) ?: return
            if (click(button)) { lastClick = now; SkipSettings.countSkip(this) }
            release(button)
        } finally { release(root) }
    }

    override fun onInterrupt() {}

    private fun findSkipButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        // 1순위: 2절에서 확인한 식별자
        for (id in SKIP_IDS) {
            root.findAccessibilityNodeInfosByViewId(id).firstOrNull { it.isVisibleToUser }?.let { return it }
        }
        // 2순위: 문구가 '정확히' 일치하는 보이는 노드 (노드 수 제한)
        val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        var visited = 0
        while (queue.isNotEmpty() && visited++ < MAX_NODES) {
            val node = queue.removeFirst()
            if (node.isVisibleToUser && (matchesSkipLabel(node.text) || matchesSkipLabel(node.contentDescription))) return node
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        return null
    }

    private fun click(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        repeat(4) {                                         // 눌리는 부모까지 최대 4단계
            val candidate = current ?: return false
            if (candidate.isClickable) return candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            current = candidate.parent
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun release(node: AccessibilityNodeInfo) { if (Build.VERSION.SDK_INT < 33) node.recycle() }

    companion object {
        const val YOUTUBE = "com.google.android.youtube"
        const val MAX_NODES = 300
        val SKIP_IDS = listOf<String>()              // 2절에서 확인한 resource-id를 넣으세요
        val SKIP_LABELS = listOf("건너뛰기", "광고 건너뛰기", "skip", "skip ad", "skip ads")   // 2절에서 확인한 문구로 조정

        /** 문구는 공백 제거·소문자 변환 후 정확히 일치할 때만 허용합니다 (댓글 등의 다른 글에 반응하지 않도록). */
        fun matchesSkipLabel(text: CharSequence?): Boolean =
            text?.toString()?.trim()?.lowercase()?.let { it in SKIP_LABELS } ?: false
    }
}
```

설계 의도:

- **이벤트 기반**입니다. 주기적으로 화면을 훑지 않고, 유튜브 화면이 바뀔 때만 확인해 배터리 사용을 줄입니다.
- **정확히 일치하는 문구만** 허용해 영상 제목이나 댓글에 들어 있는 "건너뛰기"를 잘못 누르지 않게 합니다.
- **화면에 보이는 노드만** 누릅니다 (`isVisibleToUser`).
- 노드 탐색은 300개로 제한합니다.
- 화면의 글자는 저장·전송·로그 출력을 하지 않습니다. 비교한 뒤 버립니다.

### 3.4 설정과 상태: `SkipSettings`

```kotlin
object SkipSettings {
    private fun prefs(c: Context) = c.getSharedPreferences("skip", Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean("enabled", false)           // 기본값은 꺼짐
    fun setEnabled(c: Context, on: Boolean) = prefs(c).edit().putBoolean("enabled", on).apply()
    fun countSkip(c: Context) { prefs(c).edit().putLong("count", prefs(c).getLong("count", 0) + 1).apply() }
    fun count(c: Context) = prefs(c).getLong("count", 0)

    /** 접근성 서비스가 시스템 설정에서 켜져 있는지 */
    fun serviceEnabled(c: Context): Boolean {
        val list = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val name = ComponentName(c, YouTubeSkipService::class.java).flattenToString()
        return list.split(':').any { it.equals(name, ignoreCase = true) }
    }
}
```

저장하는 것은 켜기 여부와 건너뛴 횟수(숫자)뿐입니다.

### 3.5 화면: `MainActivity`

```kotlin
column.addView(label("유튜브", 20, Color.WHITE, true).apply { setPadding(0, dp(28), 0, dp(8)) })
column.addView(action("유튜브 광고 자동 건너뛰기", "건너뛰기 버튼이 뜨는 광고만 · 접근성 권한 필요") { showSkipSetup() })

private fun showSkipSetup() {
    val enabled = SkipSettings.serviceEnabled(this)
    AlertDialog.Builder(this).setTitle("유튜브 광고 자동 건너뛰기")
        .setMessage("""
            유튜브 앱에서 '건너뛰기' 버튼이 나타나면 대신 눌러 줍니다.

            • 건너뛸 수 없는 광고, 배너, 쇼츠 광고는 처리하지 못합니다.
            • 건너뛰기 버튼이 뜨기까지 약 5초는 광고가 재생됩니다.
            • 접근성 권한을 사용합니다. 유튜브 앱 화면만 확인하며 화면 내용을 저장하거나 전송하지 않습니다.
            • 유튜브 앱이 바뀌면 동작하지 않을 수 있고, 유튜브 이용약관에 위배될 수 있습니다.

            지금까지 건너뛴 횟수: ${SkipSettings.count(this)}회
            현재 상태: ${if (enabled) "접근성 서비스 켜짐" else "접근성 서비스 꺼짐"}
        """.trimIndent())
        .setNegativeButton("닫기", null)
        .setPositiveButton(if (enabled) "접근성 설정 열기" else "켜기") { _, _ ->
            SkipSettings.setEnabled(this, true)
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }.show()
}
```

- 버튼을 눌러도 접근성 서비스는 **사용자가 시스템 설정에서 직접 켜야** 합니다. 앱이 대신 켤 수 없습니다.
- 끄려면 시스템의 접근성 설정에서 서비스를 끄거나, 앱의 `SkipSettings.enabled`를 `false`로 바꾸는 항목을 추가합니다. 후자를 켜 두면 서비스가 켜져 있어도 동작하지 않습니다.

## 4. Android 버전과 설치 경로의 제약

- **제한된 설정(Restricted settings):** Android 13 이상에서는 스토어 밖에서 설치한 앱이 접근성 서비스를 켤 때 "제한된 설정" 안내가 나오고, 앱 정보 화면의 메뉴에서 "제한된 설정 허용"을 먼저 해야 할 수 있다고 알려져 있습니다. AdShield의 자체 업데이트 설치 경로가 이 제한의 예외인지 **확인하지 못했습니다.** 기기에서 확인하고 필요하면 앱 안에 켜는 순서를 안내합니다.
- **Android 14 이상:** 접근성 서비스 선언 관련 변경이 있으므로 최소·타깃 SDK(현재 최소 26, 타깃 36)에서 서비스 설정을 점검합니다.
- **제조사별 차이:** 제조사의 절전 정책이 서비스를 종료시킬 수 있습니다. 서비스가 꺼지면 "서비스 꺼짐"이 화면에 보여야 합니다.

## 5. 한계

| 한계 | 설명 |
|---|---|
| 건너뛸 수 없는 광고 | 버튼이 없으므로 처리하지 못합니다. 끝날 때까지 재생됩니다 |
| 광고가 5초 재생됨 | 버튼이 뜰 때까지는 광고가 재생됩니다. 소리를 줄이는 기능은 이 문서에서 제외했습니다 (소리를 줄인 채 서비스가 중단되면 복구가 어려움) |
| 유튜브 업데이트 | 버튼 식별자·문구가 바뀌면 동작하지 않습니다. 유튜브 앱 버전을 기록하고 정기적으로 확인합니다 |
| 화면이 꺼지거나 백그라운드 재생 | 화면 구조가 없으면 버튼을 찾을 수 없습니다 |
| 유튜브 뮤직·다른 앱 | 지원하지 않습니다 (패키지 이름을 제한) |
| 약관 | 자동 건너뛰기가 약관 위반일 수 있습니다 |

## 5.1 스폰서 광고: 보류 (이번 구현 범위에서 제외)

**결정(2026-12-01): 스폰서 광고 처리는 보류하고 이 가이드의 구현 범위에서 제외합니다.** 아래는 나중에 다시 검토할 때 쓸 수 있도록 남겨 둔 분석입니다. 지금은 구현하지 않습니다.

"스폰서 광고"는 두 가지를 뜻할 수 있고, 둘 다 위의 자동 건너뛰기로는 처리되지 않습니다.

| 종류 | 무엇인가 | 위 방식으로 | 현실적인 방법 |
|---|---|---|---|
| **A. 피드·검색의 '스폰서' 표시 광고 카드** | 홈·검색 결과 목록에 섞여 나오는 광고 | 불가. 접근성 서비스는 화면의 요소를 지우거나 숨기지 못합니다. 자동으로 스크롤해 넘기는 방법은 사용을 크게 해칩니다 | 브라우저에서 보는 경우 화면 요소 숨김 규칙(Firefox + uBlock Origin 등)이 필요합니다. 유튜브 앱 안에서는 방법이 없습니다 |
| **B. 영상 안의 협찬 구간** | 크리에이터가 영상에 직접 넣은 제품 소개나 후원 안내 | 불가. 광고 서버와 무관한 영상 자체의 일부입니다 | 커뮤니티 데이터(SponsorBlock)로 구간을 건너뛰는 앱이 필요합니다 |

**B의 SponsorBlock에 대해 확인한 것** (검색 결과 기준):

- SponsorBlock은 사용자들이 제보한 협찬 구간 데이터를 바탕으로 해당 구간을 자동으로 건너뜁니다. 데이터는 SponsorBlock API에서 가져옵니다.
- 프로젝트 위키는 Android에서 `m.youtube.com`(웹)을 공식 경로로 안내하고, 순정 유튜브 앱은 ReVanced로 패치해야 지원된다고 설명합니다. 순정 앱 자체는 지원하지 않는 것으로 보이지만, 자료에 명시되어 있지는 않아 이것은 추론입니다.
- NewPipe 원본은 SponsorBlock을 넣지 않았고, NewPipe X, PipePipe, LibreTube, SkyTube 같은 대체 클라이언트들이 지원합니다.

**AdShield에서 직접 구현하기 어려운 이유:**

1. 접근성 서비스로는 순정 유튜브 앱이 재생 중인 영상의 ID와 현재 재생 시간을 안정적으로 알 수 없습니다. SponsorBlock 데이터를 쓰려면 둘 다 필요합니다.
2. 건너뛰려면 재생 위치를 옮겨야 하는데, 접근성 동작으로 탐색 막대를 정확히 움직이는 것은 화면 구성에 크게 의존해 매우 깨지기 쉽습니다.
3. 접근성 서비스가 읽는 범위를 영상 정보까지 넓히면 이 서비스의 "버튼 문구만 비교하고 버린다"는 제한이 무너집니다.

**권장:**

- 영상 안 협찬 구간이 목적이면 SponsorBlock을 지원하는 클라이언트를 따로 쓰는 편이 맞습니다. 이 가이드의 서비스에 포함하지 않습니다.
- 피드의 스폰서 카드가 목적이면 앱에서는 막을 수 없고, 브라우저에서 시청하는 방법 외에는 대안이 없습니다.

## 6. 개인정보와 문서 반영

1. README와 앱 안내의 "조회 도메인 기록과 웹 콘텐츠를 저장하지 않습니다" 문구에 다음을 추가합니다: "유튜브 자동 건너뛰기를 켜면 접근성 서비스가 유튜브 앱 화면만 확인하며, 화면 내용을 저장하거나 전송하지 않고 건너뛴 횟수만 기록합니다."
2. `THIRD_PARTY_NOTICES.md`는 외부 코드를 쓰지 않으므로 변경이 필요 없습니다.
3. 접근성 권한은 기본 꺼짐으로 두고, 설정 화면에서 사용자가 명시적으로 켠 경우에만 동작합니다.
4. 서비스는 네트워크를 사용하지 않습니다. 이 서비스 코드에서 `INTERNET`을 사용하는 클래스(`OkHttp` 등)를 참조하지 않는지 확인합니다.

## 7. 테스트

### 7.1 단위 테스트

문구 일치 함수는 순수 함수라 단위 테스트가 쉽습니다.

```kotlin
@Test fun matchesExactSkipLabelsOnly() {
    assertTrue(YouTubeSkipService.matchesSkipLabel("건너뛰기"))
    assertTrue(YouTubeSkipService.matchesSkipLabel("  Skip  "))
    assertFalse(YouTubeSkipService.matchesSkipLabel("이 영상은 건너뛰기 좋아요"))   // 다른 글에 반응하지 않음
    assertFalse(YouTubeSkipService.matchesSkipLabel(null))
}
```

### 7.2 기기 시나리오

| 시나리오 | 기대 결과 |
|---|---|
| 건너뛰기 버튼이 뜨는 광고 | 버튼이 뜬 뒤 1초 안에 건너뜀, 횟수 +1 |
| 건너뛸 수 없는 광고 | 아무 동작 없음, 클릭 시도 없음 |
| 광고 없는 영상, 댓글에 "건너뛰기" 문구 | 아무 동작 없음 |
| 다른 앱(브라우저 등) | 서비스에 이벤트가 전달되지 않음 |
| 설정에서 끔 | 서비스가 켜져 있어도 동작하지 않음 |
| 화면 회전·전체 화면 | 버튼을 찾아 누름 |
| 한 시간 사용 후 배터리 사용량 | 설정의 배터리 사용 내역에서 비정상적으로 높지 않은지 확인 |

각 확인 때 유튜브 앱 버전을 함께 기록합니다.

## 8. 반영 후 공통 작업

1. 새 앱으로 분리하면 별도 저장소·서명 키·릴리스 흐름을 만들고, 같은 앱이면 `versionCode`·`versionName`을 이전보다 크게 올립니다.
2. `RELEASE_NOTES.md`와 README에 기능, 한계, 약관 안내를 추가합니다.
3. `.\gradlew.bat testDebugUnitTest lintDebug`를 통과시킵니다. 접근성 서비스 선언에 대한 Lint 경고가 나오면 내용을 확인하고 필요하면 사유를 문서에 적습니다.
4. 릴리스는 기존 흐름대로 사전 릴리스로 올립니다. Play Protect 검토 결과를 기록합니다.

## 9. 한계 (이 문서)

- 코드는 설계안이며 빌드·실행하지 않았습니다.
- 유튜브 앱의 건너뛰기 버튼 식별자와 문구는 확인하지 못했습니다. 2절의 확인이 선행되어야 합니다.
- Android 13 이상의 제한된 설정과 Play Protect의 접근성 검사 동작은 조사로 확인하지 못했고, 일반적으로 알려진 내용에 근거합니다.
- 접근성 서비스가 유튜브의 현재 버전에서 계속 동작할지는 보장할 수 없습니다.
