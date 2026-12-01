# AdShield 기능 보강 가이드 (유료 앱과의 격차 중 구현 가능한 4가지)

작성일: 2026-12-01
기준 버전: v0.2.5
대상: `DnsVpnService.kt`, `ShieldState.kt`, `EncryptedDns.kt`, `FilterRepository.kt`, `MainActivity.kt`, `AndroidManifest.xml`

## 요약

유료 DNS·광고 차단 앱과 비교했을 때 DNS 방식으로도 따라잡을 수 있는 항목은 아래 네 가지입니다. 화면 요소 숨김, HTTPS 필터링, 클라우드 동기화는 구조상 제외합니다.

| 순서 | 기능 | 해결하는 문제 | 난이도 | 위험 |
|---|---|---|---|---|
| 0 | VPN 재시작 동작(공통 준비) | 설정 변경 후 즉시 반영 | 낮음 | 낮음 |
| 1 | 앱별 제외 | 게임 보상형 광고마다 전체 허용을 누르는 불편 | 중간 | 중간 (기기 확인 필요) |
| 2 | 최근 차단 도메인 보기 | 무엇이 막혔는지 몰라 원인을 못 찾음 | 낮음 | 낮음 |
| 3 | DNS 서버 선택 | Cloudflare 고정 | 중간 | 중간 (제공자별 동작 차이) |
| 4 | 필터 목록 추가·선택 | StevenBlack·YousList 고정 | 높음 | 중간 (메모리, 형식) |

권장 순서는 0 → 1 → 2 → 3 → 4입니다. 0은 1과 3이 함께 쓰고, 1이 사용자에게 가장 큰 이득을 줍니다.

> 이 문서의 코드는 현재 저장소 코드를 읽고 작성한 설계안입니다. 아직 빌드하거나 기기에서 실행해 보지 않았습니다. 확인하지 못한 가정은 각 절의 "확인 필요"에 적었습니다.

## 0. 공통 준비: VPN 재시작 동작

앱 제외 목록과 DNS 서버는 VPN을 만들 때(`Builder().establish()`) 한 번만 적용됩니다. 설정을 바꿨을 때 실행 중인 VPN에 반영하려면 세션을 다시 만들어야 합니다.

`DnsVpnService`에 `RESTART` 동작을 추가합니다. 기존 시작 흐름을 그대로 재사용하므로 변경이 작습니다.

```kotlin
// companion object
const val RESTART = "com.jang.adshield.RESTART"

// onStartCommand 맨 위, STOP 처리 바로 아래
if (intent?.action == RESTART) {
    session?.close(); session = null
    ShieldState.active = false
    // return 하지 않고 아래의 시작 흐름(startForeground ... establish)을 그대로 실행
}
```

`MainActivity`:

```kotlin
private fun restartIfActive() {
    if (ShieldState.active)
        startForegroundService(Intent(this, DnsVpnService::class.java).setAction(DnsVpnService.RESTART))
}
```

- VPN 권한은 이미 승인된 상태라 다시 묻지 않습니다. 새 `establish()`가 이전 VPN을 대체합니다.
- 재시작하는 짧은 순간에는 DNS가 응답하지 않아 앱의 조회가 한두 번 실패할 수 있습니다. 설정 화면에서만 실행되므로 허용 가능한 수준입니다.
- **확인 필요:** 재시작 중 차단이 비는 구간의 길이는 기기에서 측정해야 합니다.

## 1. 앱별 제외

### 현황

차단을 끄는 방법이 기기 전체 허용(1·3·5분)뿐입니다. 게임 하나 때문에 모든 앱의 광고 차단이 열립니다. AdGuard는 앱별로 보호를 끌 수 있습니다.

### 방법

Android `VpnService.Builder.addDisallowedApplication(패키지명)`으로 특정 앱의 통신을 VPN에서 뺍니다. 이 앱은 AdShield의 DNS(10.73.0.2)를 거치지 않고 기기의 원래 DNS를 쓰므로 필터가 적용되지 않습니다. 나머지 앱은 그대로 필터링됩니다.

#### 1-1. 설치된 앱 목록 읽기: 매니페스트

Android 11부터 다른 앱의 목록은 선언 없이 볼 수 없습니다. 실행 가능한 앱(게임 포함)만 보면 되므로 전체 목록 권한(`QUERY_ALL_PACKAGES`) 대신 실행 아이콘이 있는 앱만 조회하도록 선언합니다.

```xml
<manifest ...>
    <queries>
        <intent>
            <action android:name="android.intent.action.MAIN" />
            <category android:name="android.intent.category.LAUNCHER" />
        </intent>
    </queries>
    ...
</manifest>
```

#### 1-2. 저장: 설정 `apps`

```kotlin
object AppExclusions {
    private fun prefs(c: Context) = c.getSharedPreferences("apps", Context.MODE_PRIVATE)
    fun get(c: Context): Set<String> = prefs(c).getStringSet("excluded", emptySet()).orEmpty()
    fun set(c: Context, packages: Set<String>) =
        prefs(c).edit().putStringSet("excluded", packages - c.packageName).apply()
}
```

`getStringSet`이 돌려준 집합은 수정하지 않고 새 집합을 저장합니다(Android 문서의 주의사항).

#### 1-3. VPN에 적용: `DnsVpnService`

```kotlin
val tunnel = Builder().setSession("AdShield · DNS 필터")
    .setMtu(32767).addAddress("10.73.0.1", 32)
    .addDnsServer("10.73.0.2").addRoute("10.73.0.2", 32)
    .allowFamily(OsConstants.AF_INET6)
    .setBlocking(false)
    .setConfigureIntent(openApp())
    .apply {
        if (android.os.Build.VERSION.SDK_INT >= 29) setMetered(false)
        AppExclusions.get(this@DnsVpnService).forEach { pkg ->
            try { addDisallowedApplication(pkg) } catch (_: PackageManager.NameNotFoundException) { /* 삭제된 앱 */ }
        }
    }
    .establish() ?: error("VPN 연결 권한이 없습니다.")
```

`PackageManager` import가 필요합니다. 앱이 삭제되어 패키지가 없으면 예외가 나므로 건너뜁니다.

#### 1-4. 선택 화면: `MainActivity`

"내 필터" 아래에 항목을 추가합니다.

```kotlin
column.addView(action("앱별 제외", "선택한 앱은 차단하지 않고 원래 DNS를 사용합니다") { showExcludedApps() })

private fun showExcludedApps() {
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val apps = packageManager.queryIntentActivities(launcher, 0)
        .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
        .filter { it.first != packageName }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
    val selected = AppExclusions.get(this).toMutableSet()
    val checked = BooleanArray(apps.size) { apps[it].first in selected }
    AlertDialog.Builder(this).setTitle("차단에서 제외할 앱")
        .setMultiChoiceItems(apps.map { it.second }.toTypedArray(), checked) { _, i, on ->
            if (on) selected += apps[i].first else selected -= apps[i].first
        }
        .setNegativeButton("취소", null)
        .setPositiveButton("저장") { _, _ -> AppExclusions.set(this, selected); restartIfActive(); toast("저장했습니다.") }
        .show()
}
```

### 주의와 확인 필요

- 제외한 앱의 광고와 추적은 **전혀 차단되지 않습니다.** 게임 전용으로 쓰는 것을 전제로 합니다. 화면 문구에 이 점을 명시합니다.
- 광고가 게임이 아닌 다른 프로세스(예: Google Play 서비스)를 통해 나가면 게임만 제외해서는 풀리지 않을 수 있습니다. **확인 필요:** 실제 게임에서 보상형 광고가 나오는지 검증합니다.
- 게임 안의 웹뷰가 앱과 같은 사용자 식별(UID)로 처리되는지 확인하지 못했습니다. **확인 필요.**
- 검증 방법: 게임을 제외 목록에 넣고 실행한 뒤, AdShield 화면의 "이번 실행" 조회 수가 게임 플레이 중 늘지 않는지 봅니다(앱 통신이 VPN을 우회했다는 증거).

### 테스트

- 단위 테스트: `AppExclusions.set`이 자기 패키지를 저장하지 않는지.
- 기기 테스트: 제외 앱을 지정하고 VPN 재시작 후 해당 앱의 DNS 조회가 AdShield를 거치지 않는지.

## 2. 최근 차단 도메인 보기

### 현황

도메인 기록을 저장하지 않아서 어떤 광고 도메인이 막혀 게임이나 사이트가 실패했는지 알 수 없습니다. 이번 작업에서도 직접 측정해야만 원인을 알 수 있었습니다.

### 방법

이번 연결 동안 차단한 도메인 최근 20개를 **메모리에만** 보관하고, 연결이 끝나면 지웁니다. 파일이나 설정에는 쓰지 않습니다. 앱에는 이미 조회·차단 횟수를 메모리에만 두는 통계가 있습니다.

`ShieldState`에 추가:

```kotlin
private val recent = java.util.concurrent.ConcurrentLinkedDeque<String>()

fun noteBlocked(domain: String) {
    recent.remove(domain); recent.addFirst(domain)
    while (recent.size > 20) recent.pollLast()
}
fun recentBlocked(): List<String> = recent.toList()
fun clearRecent() = recent.clear()

/** 허용 목록에 도메인 하나를 정규화해서 추가하고 규칙을 다시 읽습니다. 백그라운드 스레드에서 호출하세요. */
@Synchronized fun allow(context: Context, domain: String) {
    val host = DomainRules.normalize(domain) ?: return
    val prefs = context.getSharedPreferences("rules", Context.MODE_PRIVATE)
    val lines = prefs.getString("allowed", "")!!.lineSequence().map(String::trim).filter { it.isNotEmpty() }.toMutableList()
    if (host !in lines) lines += host
    prefs.edit().putString("allowed", lines.joinToString("\n")).apply()
    reload(context)
}
```

`DnsVpnService.readPackets()`의 차단 분기에 기록을 추가합니다.

```kotlin
if (!ShieldState.paused() && ShieldState.rules.blocks(query.domain)) {
    ShieldState.blocked.incrementAndGet()
    ShieldState.noteBlocked(query.domain)          // 추가
    write(current, query, DnsPacket.error(query, 3))
}
```

연결 시작과 종료 때 비웁니다: 통계를 0으로 초기화하는 줄(`ShieldState.queries.set(0)` 근처)과 `stop()`에 `ShieldState.clearRecent()`를 추가합니다.

`MainActivity` 화면:

```kotlin
column.addView(action("최근 차단 도메인", "이번 연결에서 막은 도메인 20개 · 저장하지 않음") { showRecentBlocked() })

private fun showRecentBlocked() {
    val items = ShieldState.recentBlocked()
    if (items.isEmpty()) { toast("이번 연결에서 차단한 도메인이 아직 없습니다."); return }
    AlertDialog.Builder(this).setTitle("최근 차단한 도메인")
        .setItems(items.toTypedArray()) { _, i -> confirmAllow(items[i]) }
        .setNegativeButton("닫기", null).show()
}

private fun confirmAllow(domain: String) = AlertDialog.Builder(this).setTitle("허용 목록에 추가")
    .setMessage("$domain 과 하위 도메인을 허용합니다. 광고·추적 도메인이면 광고가 다시 나올 수 있습니다.")
    .setNegativeButton("취소", null)
    .setPositiveButton("허용") { _, _ ->
        Thread { ShieldState.allow(applicationContext, domain) }.start(); toast("허용 목록에 추가했습니다.")
    }.show()
```

### 주의

- DNS 요청에는 **어느 앱이 물었는지가 없습니다.** 도메인만 보이므로 게임 전용 도메인을 찾으려면 게임을 실행한 직후 목록을 보는 식으로 추정해야 합니다.
- 허용 목록은 하위 도메인까지 적용됩니다. 목록에 보이는 정확한 호스트(예: `googleads.g.doubleclick.net`)만 추가하고 상위(`doubleclick.net`)는 추가하지 않도록 안내합니다.
- `reload()`가 파일을 읽으므로 반드시 메인 스레드 밖에서 호출합니다.
- README와 정보 화면의 "조회 도메인 기록을 저장하지 않습니다" 문구에 "이번 연결 중 최근 차단 20개를 메모리에만 표시하며 연결이 끝나면 지웁니다"를 추가합니다.

### 테스트

- 단위 테스트: 21개째를 넣으면 가장 오래된 것이 빠지는지, 같은 도메인을 다시 넣으면 맨 앞으로 오고 중복되지 않는지, `allow`가 중복과 잘못된 도메인을 거르는지.

## 3. DNS 서버 선택

### 현황

`EncryptedDns`가 `cloudflare-dns.com`과 `1.1.1.1`/`1.0.0.1`을 코드에 고정하고, DNS 조회에서 호스트 이름이 다르면 거부합니다.

### 프리셋 검증 결과 (2026-12-01)

각 서버의 부트스트랩 IP로 `example.com` 조회를 보내 응답을 확인했습니다.

| 서버 | 호스트 / 경로 | 부트스트랩 IP | 결과 |
|---|---|---|---|
| Cloudflare | `cloudflare-dns.com/dns-query` | 1.1.1.1, 1.0.0.1 | 200 정상 |
| Google | `dns.google/dns-query` | 8.8.8.8, 8.8.4.4 | 200 정상 |
| AdGuard DNS | `dns.adguard-dns.com/dns-query` | 94.140.14.14, 94.140.15.15 | 200 정상 |
| Quad9 | `dns.quad9.net/dns-query` | 9.9.9.9, 149.112.112.112 | **HTTP/1.1 요청은 505** |

Quad9는 확인용 도구(HTTP/2 미지원 curl)로 요청했을 때 505를 돌려줬습니다. OkHttp는 TLS에서 HTTP/2를 협상하므로 정상 동작할 가능성이 높지만, **기기에서 확인하기 전에는 프리셋에 넣지 않습니다.**

### 구현

#### 3-1. 서버 정의

```kotlin
data class DohServer(val id: String, val label: String, val host: String, val path: String, val bootstrap: List<String>) {
    val url get() = "https://$host$path"
    companion object {
        val all = listOf(
            DohServer("cloudflare", "Cloudflare", "cloudflare-dns.com", "/dns-query", listOf("1.1.1.1", "1.0.0.1")),
            DohServer("google", "Google Public DNS", "dns.google", "/dns-query", listOf("8.8.8.8", "8.8.4.4")),
            DohServer("adguard", "AdGuard DNS (자체 광고 차단 포함)", "dns.adguard-dns.com", "/dns-query",
                listOf("94.140.14.14", "94.140.15.15")),
        )
        fun byId(id: String?) = all.firstOrNull { it.id == id } ?: all.first()
    }
}
```

#### 3-2. `EncryptedDns`

생성자에 서버를 받고, 고정값을 서버 값으로 바꿉니다.

```kotlin
class EncryptedDns(private val server: DohServer, protect: (Socket) -> Boolean) {
    // ...
    .dns(object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            check(hostname == server.host)
            return server.bootstrap.map { InetAddress.getByName(it) }   // IP 문자열이라 DNS 조회가 일어나지 않음
        }
    })
    // resolve()
    val request = Request.Builder().url(server.url)
```

`DnsVpnService`:

```kotlin
val server = DohServer.byId(getSharedPreferences("ui", MODE_PRIVATE).getString("doh_server", null))
val current = Session(tunnel, EncryptedDns(server) { protect(it) })
```

#### 3-3. 선택 화면

```kotlin
column.addView(action("DNS 서버", "허용된 조회를 보낼 암호화 DNS 서버") { showDnsServers() })

private fun showDnsServers() {
    val prefs = getSharedPreferences("ui", MODE_PRIVATE)
    val current = DohServer.all.indexOf(DohServer.byId(prefs.getString("doh_server", null)))
    AlertDialog.Builder(this).setTitle("DNS 서버")
        .setSingleChoiceItems(DohServer.all.map { it.label }.toTypedArray(), current) { dialog, i ->
            prefs.edit().putString("doh_server", DohServer.all[i].id).apply()
            restartIfActive(); dialog.dismiss()
        }.setNegativeButton("닫기", null).show()
}
```

### 주의 (중요)

- **AdGuard DNS를 고르면 보상형 광고 허용이 듣지 않습니다.** 확인해 보니 AdGuard DNS는 `googleads.g.doubleclick.net`에 `0.0.0.0`을 돌려줍니다. AdShield가 허용해도 서버가 막으므로 "잠시 허용"과 허용 목록이 그 도메인에는 소용이 없습니다. 선택 화면에 이 사실을 적습니다.
- 조회 내용이 선택한 제공자에게 전달됩니다. 개인정보 안내(README, `showInfo`, 연결 안내 대화상자)의 "Cloudflare"를 선택된 서버 이름으로 바꾸고, 제공자마다 정책이 다르다는 문구를 추가합니다.
- 사용자 정의 URL은 제공하지 않습니다. 호스트 이름의 IP를 알아내려고 DNS를 쓰면 DNS 조회 순환이 생기므로, 부트스트랩 IP를 코드에 고정하는 현재 구조를 유지합니다.
- 서버에 연결하지 못해도 평문 DNS로 바꾸지 않는 현재 동작(오류 응답)을 유지합니다.
- **확인 필요:** 제공자의 IP와 경로는 바뀔 수 있습니다. 반영할 때 각 제공자의 공식 문서로 다시 확인합니다.

### 테스트

- 단위 테스트: 프리셋의 `id`가 중복되지 않는지, 부트스트랩이 모두 IPv4 문자열인지, `byId(null)`과 알 수 없는 id가 첫 항목(Cloudflare)을 돌려주는지.
- 기기 테스트: 서버를 바꾸고 재시작한 뒤 일반 사이트 접속과 필터 동작을 확인합니다.

## 4. 필터 목록 추가·선택

### 현황

`FilterRepository.sources`가 StevenBlack과 YousList 두 개로 고정이고, `parseHosts`가 hosts 형식(`0.0.0.0 도메인`)만 읽습니다.

### 측정으로 확인한 내용

| 후보 목록 | 주소 | 형식 | 항목 수 | 비고 |
|---|---|---|---|---|
| StevenBlack gambling 확장 | `.../StevenBlack/hosts/master/alternates/gambling/hosts` | hosts | 약 87,688줄 | 기본 목록(약 8만)의 상위 집합이라 **교체용**. 추가분은 약 7천 |
| HaGeZi Pro | `.../hagezi/dns-blocklists/main/wildcard/pro-onlydomains.txt` | **도메인만 한 줄씩** | 227,295 | 크기 약 4.6MB |
| HaGeZi Gambling Medium | `.../hagezi/dns-blocklists/main/wildcard/gambling.medium-onlydomains.txt` | **도메인만 한 줄씩** | 108,163 | 크기 약 1.9MB |

- HaGeZi 저장소에는 hosts 형식 폴더가 없고 `wildcard/`의 도메인 목록 형식뿐이었습니다. 현재 파서로는 읽지 못하므로 파서 확장이 필요합니다.
- **효과 기대치:** 뉴토끼 배너 목적지 26개가 HaGeZi Pro와 Gambling Medium에 **0/26**으로 들어 있지 않았습니다. 앞서 확인한 StevenBlack 계열도 0/27이었습니다. 이 목록들을 추가해도 해당 사이트의 배너 목적지는 막히지 않습니다. 목록 추가는 일반적인 차단 범위를 넓히는 용도입니다.

### 구현

#### 4-1. 도메인만 있는 목록 읽기

`FilterRepository`:

```kotlin
/** 한 줄에 도메인 하나. '#' 주석은 무시하고, hosts 줄과 Adblock 문법은 건너뜁니다. */
fun parseDomainList(text: String): Set<String> {
    val domains = mutableSetOf<String>()
    for (line in text.lineSequence()) {
        val token = line.substringBefore('#').trim()
        if (token.isEmpty() || token.any { it.isWhitespace() }) continue
        val domain = DomainRules.normalize(token) ?: continue
        domains += domain
        check(domains.size <= 500000) { "필터 항목이 너무 많습니다." }
    }
    return domains
}

fun parseList(text: String): Set<String> = parseHosts(text).ifEmpty { parseDomainList(text) }
```

`refresh()` 안의 `parseHosts(...)` 호출을 `parseList(...)`로 바꿉니다. 먼저 hosts 형식으로 읽고, 비어 있을 때만 도메인 목록으로 읽습니다.

#### 4-2. 목록을 설정으로 관리

고정 `sources` 대신 설정을 읽는 함수로 바꿉니다.

```kotlin
private data class Source(val id: String, val label: String, val url: String, val filename: String, val minimum: Int)

private val builtin = listOf(
    Source("stevenblack", "StevenBlack", SOURCE, "downloaded-hosts.txt", 1000),
    Source("youslist", "YousList", KOREAN_SOURCE, "downloaded-hosts-youslist.txt", 100),
)

private fun sources(context: Context): List<Source> {
    val prefs = context.getSharedPreferences("filters", Context.MODE_PRIVATE)
    val off = prefs.getStringSet("disabled_builtin", emptySet()).orEmpty()
    val custom = JSONArray(prefs.getString("custom", "[]")!!).let { array ->
        (0 until array.length()).map { array.getJSONObject(it) }.map { o ->
            val url = o.getString("url")
            val key = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
                .joinToString("") { "%02x".format(it) }.take(12)
            Source("custom-$key", o.optString("name", url), url, "downloaded-hosts-custom-$key.txt", 10)
        }
    }
    return builtin.filter { it.id !in off } + custom
}
```

`cachedDomains()`와 `refresh()`가 `sources` 대신 `sources(context)`를 쓰도록 바꿉니다. 이미 출처별 실패 격리, 크기 제한, 원자적 교체, `filter_success_<id>`·`filter_count_<id>` 설정이 `id`로 일반화되어 있어 나머지 로직은 그대로 쓰입니다.

사용자 URL 검증:

```kotlin
fun validCustomUrl(value: String): Boolean {
    val url = value.toHttpUrlOrNull() ?: return false
    return url.isHttps && url.host.contains('.') && !url.host.all { it.isDigit() || it == '.' }   // IP 주소 직접 입력 금지
}
```

- 사용자 목록은 최대 5개로 제한합니다.
- 삭제한 목록은 `downloaded-hosts-custom-*.txt` 파일도 지웁니다.
- 목록을 바꾼 뒤 `Maintenance.refreshFilter(context)`를 호출하고, `cached = null`로 캐시를 비웁니다.

#### 4-3. 화면

"내 필터" 아래에 "필터 목록 관리"를 추가해 대화상자에서 다음을 제공합니다.

- 기본 두 목록의 켜기·끄기
- 추천 목록 추가(HaGeZi Pro, Gambling Medium)
- 주소 직접 추가(https 전용, hosts 형식 또는 도메인 목록)
- 항목별 삭제와 현재 항목 수 표시(`filter_count_<id>`)

### 주의

- **메모리:** 지금은 약 9만 개를 읽고 있습니다. HaGeZi Pro를 더하면 항목이 약 3배가 됩니다. `ShieldState.reload()`가 목록을 합칠 때 중간 복사본(`bundled + downloaded + ...`)을 만들어 일시적으로 메모리를 더 씁니다. 사용자 목록 항목 합계 상한(예: 40만)을 두고, `reload()`를 하나의 `HashSet`에 바로 넣도록 바꾸는 것을 권합니다. 저사양 기기의 실제 사용량은 **확인 필요.**
- **오탐:** 큰 목록은 정상 사이트를 막을 수 있습니다. 앞의 "최근 차단 도메인 보기"와 허용 목록이 그 대응 수단이라 2번을 먼저 구현하는 편이 좋습니다.
- **라이선스:** 추천 목록을 앱에서 안내하면 `THIRD_PARTY_NOTICES.md`와 `licenses.txt`, README에 출처와 라이선스를 기록합니다. 각 저장소의 `LICENSE`를 직접 확인하고 적습니다.
- **형식 안전:** 현재 정책(Adblock 문법과 임의 URL을 읽지 않음)을 유지합니다. 새 파서도 도메인 형태만 통과시킵니다.

### 테스트

- 단위 테스트: `parseDomainList`가 주석, 빈 줄, hosts 줄, `||example.com^` 같은 Adblock 줄을 걸러내는지, `parseList`가 hosts 형식을 우선하는지, 상한을 넘으면 오류가 나는지, `validCustomUrl`이 http와 IP 직접 입력을 거부하는지.
- 통합 테스트: 사용자 목록 하나를 추가·삭제했을 때 파일과 설정이 정리되는지, 한 목록의 다운로드 실패가 다른 목록에 영향을 주지 않는지.

## 5. 반영 후 공통 작업

1. `app/build.gradle.kts`의 `versionCode`·`versionName`을 이전보다 크게 올리고 `RELEASE_NOTES.md`를 갱신합니다.
2. README에 새 기능과 한계(제외 앱은 차단되지 않음, AdGuard DNS 선택 시 허용 불가, 큰 목록의 메모리)를 추가합니다.
3. `.\gradlew.bat testDebugUnitTest lintDebug`를 통과시킵니다.
4. 기기에서 아래를 확인합니다.
   - 앱 제외: 게임의 보상형 광고 재생, 조회 수가 늘지 않는지
   - 최근 차단 보기: 연결 종료 후 목록이 비는지
   - DNS 서버: 각 서버 전환 후 일반 접속과 차단 동작
   - 필터 목록: 큰 목록을 추가했을 때 메모리와 갱신 시간
5. 이 앱의 릴리스 흐름(사전 릴리스)을 따릅니다. 설정의 "검토용 사전 릴리스 포함"을 켠 기기만 자동 업데이트를 받습니다.

## 6. 하지 않는 것

| 항목 | 이유 |
|---|---|
| 화면 요소 숨김, 유저스크립트 | DNS 방식으로는 불가능합니다. Firefox와 uBlock Origin 같은 브라우저 도구를 함께 쓰는 방식을 권합니다 |
| HTTPS 필터링 | 기기 안에서 HTTPS를 해독하고 인증서를 설치해야 하며, 보안 부담이 크고 이 앱의 "해독하지 않음" 방침과 반대입니다 |
| 클라우드 동기화, 계정 | 서비스 운영이 필요한 영역입니다 |

## 7. 한계

- 이 문서의 코드는 설계안이며 빌드·실행하지 않았습니다.
- 앱별 제외가 실제 게임 광고에서 동작하는지, 웹뷰나 다른 프로세스를 통한 광고가 어떻게 처리되는지는 기기 확인이 필요합니다.
- DNS 서버 4곳 중 3곳만 응답을 확인했고, Quad9은 HTTP/2 확인이 필요합니다.
- 필터 목록의 주소와 항목 수는 2026-12-01 기준이며 바뀔 수 있습니다.
