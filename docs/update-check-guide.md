# 앱 업데이트 확인·다운로드 수정 가이드

작성일: 2026-12-01
대상: `AppUpdates.kt`, `Maintenance.kt`, `MainActivity.kt`(앱 업데이트 대화상자), `.github/workflows/release.yml`

## 요약

**업데이트 확인이 새 버전을 찾지 못하는 원인은 하나로 확인됐습니다.** 앱이 GitHub의 `releases/latest` API만 조회하는데, 이 API는 사전 릴리스(prerelease)를 절대 돌려주지 않습니다. 저장소의 릴리스 4개(v0.2.0~v0.2.3)가 모두 사전 릴리스라서 항상 404가 오고, 앱은 이것을 "새 버전 없음"으로 처리합니다. 화면에는 오류 없이 "확인된 새 버전이 없습니다. 최근 확인 (방금)"이 뜨기 때문에 정상 동작하는 것처럼 보입니다.

다운로드 자체는 정상입니다. 최신 릴리스(v0.2.3)의 `update.json`과 APK를 내려받아 크기와 SHA-256이 `update.json`과 일치하는 것을 확인했습니다. 다운로드가 안 되는 것처럼 보이는 것은 확인 단계에서 새 버전을 못 찾아 다운로드 버튼이 꺼져 있기 때문입니다.

> 설치된 앱이 이미 v0.2.3(versionCode 5)이면 "새 버전 없음"이 맞는 결과입니다. 아래 문제는 v0.2.2 이하가 설치된 기기에서 나타납니다.

## 1. 확인된 사실

### 1.1 최신 릴리스 API (인증 없이, 앱과 같은 방식)

| 호출 | 결과 |
|---|---|
| `GET /repos/Jang1117/AdShield/releases/latest` | **404 Not Found** |
| `GET /repos/Jang1117/AdShield/releases` | 200, 릴리스 목록 반환 |

- 저장소는 공개(PUBLIC)입니다. 비공개 때문에 404가 나는 것이 아닙니다.
- `releases/latest`는 GitHub 문서상 사전 릴리스와 초안을 제외한 가장 최근 릴리스만 돌려줍니다.

### 1.2 릴리스 상태

| 릴리스 | 종류 |
|---|---|
| v0.2.3, v0.2.2, v0.2.1, v0.2.0 | 모두 Pre-release |

사전 릴리스로 올라가는 이유는 `release.yml`의 `gh release create ... --prerelease`입니다. README에도 Play Protect 설치 차단 검토 때문에 사전 릴리스를 기본값으로 둔다고 적혀 있습니다. 즉 **의도된 보류가 자동 업데이트를 막고 있는 상태**입니다.

### 1.3 코드에서 막히는 지점

`AppUpdates.check()` (`AppUpdates.kt`):

```kotlin
.url("https://api.github.com/repos/$repo/releases/latest")
...
if (result.code == 404) return@synchronized noRelease(context)   // ← 여기서 조용히 종료
...
check(!response.getBoolean("draft") && !response.getBoolean("prerelease"))  // ← 이중으로 사전 릴리스 거부
```

- 404를 `noRelease()`로 처리합니다. 이 함수는 저장된 오류를 지우고 `last_check`를 현재 시각으로 갱신합니다. 그래서 화면에 오류가 보이지 않습니다.
- 설령 목록 API로 바꿔도 아래의 `prerelease` 검사가 사전 릴리스를 다시 거부합니다.

### 1.4 다운로드 경로 (정상 확인)

| 항목 | 결과 |
|---|---|
| `update.json` 다운로드 | HTTP 200, 값이 `AppRelease.parse` 조건에 맞음 (`tag == "v" + versionName`) |
| APK 다운로드 | HTTP 200, 리다이렉트 1회, 2,575,114바이트, 약 1.1초 |
| 크기 일치 | `update.json`의 `size`와 동일 |
| SHA-256 일치 | `ed4654663e4c…a317`로 동일 |

앱의 OkHttp 클라이언트로 직접 실행해 본 것은 아닙니다. 리다이렉트가 https→https라 `followSslRedirects(false)`와 충돌하지 않는 것으로 코드를 읽어 판단했습니다.

## 2. 수정 방법 (택일)

### 방법 A. 릴리스를 정식으로 전환 (코드 변경 없음, 가장 빠름)

```powershell
gh release edit v0.2.3 --repo Jang1117/AdShield --prerelease=false --latest
```

- 이후 `releases/latest`가 v0.2.3을 돌려주고, 기존 앱 코드가 그대로 동작합니다.
- **결정이 필요한 점:** 정식 릴리스로 바꾸면 이 앱이 설치된 모든 기기가 자동 확인·다운로드 대상이 됩니다. README에는 Play Protect 설치 차단 검토가 끝나지 않았고 0.2.2 이후 설치 검증은 수행하지 않았다고 적혀 있습니다. 본인 기기에서만 쓰는 상황이면 큰 문제가 없지만, 이 보류를 풀겠다는 판단이 먼저입니다.
- 앞으로도 이 방식을 유지하려면 `release.yml`의 `--prerelease`를 빼거나, 릴리스 후 위 명령을 수동으로 실행해야 합니다.

### 방법 B. 사전 릴리스를 허용하는 설정을 앱에 추가 (권장)

보류 정책을 유지하면서 본인 기기만 사전 릴리스를 받게 할 수 있습니다.

#### B-1. 목록 API로 변경하고 사전 릴리스를 옵션으로 허용

```kotlin
// AppUpdates.check() 안
val includePre = context.getSharedPreferences("maintenance", Context.MODE_PRIVATE)
    .getBoolean("include_prerelease", false)
val releases = RemoteFiles.client.newCall(okhttp3.Request.Builder()
    .url("https://api.github.com/repos/$repo/releases?per_page=5")
    .header("Accept", "application/vnd.github+json")
    .header("User-Agent", "AdShield/${BuildConfig.VERSION_NAME}").build())
    .execute().use { result ->
        check(result.isSuccessful) { "릴리스 확인 실패 (HTTP ${result.code})" }
        JSONArray(result.body!!.byteStream().readBounded(1024 * 1024).toString(Charsets.UTF_8))
    }
val response = (0 until releases.length()).map { releases.getJSONObject(it) }.firstOrNull { r ->
    !r.getBoolean("draft") && (includePre || !r.getBoolean("prerelease")) &&
        Regex("v[0-9]+\\.[0-9]+\\.[0-9]+").matches(r.getString("tag_name")) &&
        r.getJSONArray("assets").let { a ->
            val names = (0 until a.length()).map { a.getJSONObject(it).getString("name") }.toSet()
            "update.json" in names && "AdShield-${r.getString("tag_name")}.apk" in names
        }
} ?: return@synchronized noRelease(context)
```

- 기존의 `check(!prerelease)` 줄과 `404` 분기는 삭제합니다.
- `import org.json.JSONArray`를 추가합니다.
- 릴리스는 생성 시각 내림차순으로 오므로 첫 번째 유효한 항목이 최신입니다.
- 이후의 `update.json` 내려받기, `tag` 일치 검사, `versionCode` 비교는 그대로 둡니다.

#### B-2. 설정 스위치 추가

`MainActivity`의 자동 동작 스위치(`maintenance` 설정)에 `include_prerelease`를 추가합니다. 기존 스위치 코드와 같은 패턴을 씁니다. 기본값은 `false`이고, 켜면 즉시 `Maintenance.checkUpdates(this)`를 호출합니다.

#### B-3. 안내 문구 수정

대화상자의 "…의 공식 릴리스를 사용합니다"를 실제 동작에 맞게 바꿉니다.

> 정식 릴리스만 확인합니다. ‘사전 릴리스 포함’을 켜면 검토용 사전 릴리스도 받습니다.

## 3. 함께 고칠 문제

### 3.1 "새 버전 확인" 버튼이 아무 일도 안 할 수 있음

`Maintenance.checkUpdates()`가 `ExistingWorkPolicy.KEEP`을 씁니다. 이전 확인 작업이 대기 중이거나 재시도 대기 중이면 새 요청이 무시되는데, 화면에는 "새 버전 확인을 요청했습니다"가 뜹니다.

```kotlin
fun checkUpdates(context: Context) {
    WorkManager.getInstance(context).enqueueUniqueWork("update-manual", ExistingWorkPolicy.REPLACE,
        OneTimeWorkRequestBuilder<CheckUpdateWorker>().setConstraints(
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
}
```

### 3.2 결과가 구분되지 않음

지금은 "확인된 새 버전이 없습니다"가 아래 세 경우에 똑같이 나옵니다.

1. 정말 최신 버전
2. 사전 릴리스만 있어서 제외됨
3. 확인 자체가 실패함 (이 경우는 오류 줄이 따로 뜨긴 함)

`check()`가 끝날 때 결과를 저장하고 대화상자에 보여 주면 이번 같은 문제를 바로 알아챌 수 있습니다.

```kotlin
// noRelease() 호출부 대신
prefs(context).edit().putString("last_result", if (skippedPre) "사전 릴리스만 있어 제외했습니다" else "최신 버전입니다").apply()
```

`skippedPre`는 목록에서 `prerelease`라서 걸러진 항목이 있었는지로 계산합니다.

### 3.3 APK 다운로드 전체에 90초 제한

`RemoteFiles.client`의 `callTimeout(90초)`가 APK 내려받기에도 적용됩니다. 현재 APK는 약 2.5MB라 보통은 문제없지만, 약 28KB/s 이하의 느린 연결에서는 중간에 끊깁니다. 다운로드에는 `callTimeout`을 끄고 `readTimeout(20초)`만 쓰는 편이 안전합니다.

```kotlin
RemoteFiles.client.newBuilder().retryOnConnectionFailure(false)
    .callTimeout(0, java.util.concurrent.TimeUnit.SECONDS).build()   // download()의 call 생성부
```

### 3.4 확인 실패 시 재시도 횟수

`CheckUpdateWorker`는 `runAttemptCount < 2`일 때만 재시도합니다. 그 후에는 실패로 끝나고 다음 주기(12시간)까지 기다립니다. 일시적 오류에는 충분하지만, 오류가 `last_check`에 반영되지 않아 사용자가 언제 마지막으로 성공했는지 알기 어렵습니다. `error`에 시각을 함께 저장하면 구분됩니다.

### 3.5 GitHub API 호출 한도

인증 없는 호출은 IP당 시간당 60회로 제한됩니다. 공용 IP(회사·통신사 NAT) 환경에서는 403이 나올 수 있고, 이때 오류는 `릴리스 확인 실패 (HTTP 403)`로 표시됩니다. 12시간 주기라 일반 사용에는 충분합니다.

## 4. 검증 방법

1. **서버 쪽:** 아래 명령으로 앱이 볼 응답을 확인합니다.
   ```powershell
   curl.exe -s -o NUL -w "%{http_code}" https://api.github.com/repos/Jang1117/AdShield/releases/latest
   ```
   방법 A 후에는 200이어야 합니다. 방법 B는 목록 API(항상 200)를 쓰므로 이 검사가 필요 없습니다.
2. **단위 테스트:** 릴리스 선택 로직을 순수 함수로 분리해 아래 경우를 시험합니다.
   - 정식만 있음 / 사전 릴리스만 있음 / 둘 다 있음
   - 옵션 켬/끔
   - `update.json` 또는 APK 자산이 빠진 릴리스는 건너뛰는지
3. **기기 확인:** v0.2.2 이하를 설치한 기기에서 앱 업데이트 대화상자를 열고 `새 버전 확인` → `다운로드` → `업데이트 설치` 순서로 진행합니다.
   - 확인 후 "새 버전 0.2.3 · 다운로드 가능"이 떠야 합니다.
   - 다운로드 후 "설치 준비 완료"로 바뀌어야 합니다.
4. **기존 스크립트:** `scripts/update_smoke_test.py`는 실제 GitHub 릴리스 업그레이드를 확인하는 용도입니다. 이번 수정 후 동작을 확인하는 데 재사용할 수 있는지는 확인하지 않았습니다.

## 5. 한계

- 이번 확인은 GitHub API와 릴리스 파일, 소스 코드를 대상으로 했습니다. 기기에서 앱을 실행해 재현한 것은 아닙니다.
- 사용자 기기에 설치된 버전과 실제로 표시되는 화면 문구는 확인하지 못했습니다.
- Play Protect 설치 차단 여부는 이 문서의 범위 밖이며, v0.2.2 이후는 아직 검증되지 않았습니다.
