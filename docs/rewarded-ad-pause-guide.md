# 보상형 광고 "잠시 허용" 개선 가이드

작성일: 2026-12-01
대상: `DnsVpnService.kt`, `DnsPacket.kt`, `ShieldState.kt`, `MainActivity.kt`

## 요약

사용자가 보고한 두 가지 현상을 다룹니다.

1. **1분 허용이 너무 짧아 게임 광고가 나오지 않는다.**
2. **허용이 끝나 차단이 재개된 뒤에도 광고가 계속 나온다.**

코드를 읽어 보면 **허용 처리 자체는 의도대로 동작합니다.** 허용 중에는 차단 검사를 건너뛰고 모든 조회를 Cloudflare DoH로 보내며, 시간이 지나면 자동으로 차단이 재개됩니다. 앱 코드의 버그는 찾지 못했습니다. 두 현상은 DNS 차단의 구조적 한계와 허용 시간 설계에서 나옵니다. 이 문서의 원인은 기기에서 직접 확인한 것이 아니라 코드와 DNS 측정에서 도출한 후보입니다.

## 1. 확인한 사실

### 1.1 허용 동작 (코드)

`DnsVpnService.readPackets()`:

```kotlin
if (!ShieldState.paused() && ShieldState.rules.blocks(query.domain)) {
    write(current, query, DnsPacket.error(query, 3))      // 차단: NXDOMAIN
} else {
    // 허용 중이거나 차단 대상이 아님 → DoH로 조회 후 응답을 그대로 전달
}
```

- 허용 시간은 `pauseUntil`(`elapsedRealtime` 기준)로 관리하고 `coerceIn(1000, 300000)`으로 제한합니다. 최대 5분입니다.
- 화면 메뉴는 1·3·5분을 고를 수 있지만, **알림 버튼은 1분 허용뿐**입니다 (`notification()`의 `putExtra("duration", 60000L)`).

### 1.2 광고 도메인의 DNS TTL (Cloudflare DoH로 실측, 2026-12-01)

| 도메인 | TTL |
|---|---|
| `googleads.g.doubleclick.net` | 35초 |
| `pagead2.googlesyndication.com` | 36초 |
| `a.applovin.com` | 63초 |
| `applovin.com` | 120초 |
| `ads.mopub.com` | 137초 |
| `unityads.unity3d.com` | 300초 |

허용 중에 받은 응답은 이 TTL만큼 Android 시스템과 앱이 기억합니다. 응답은 DoH 결과를 그대로 전달하므로(`resolve()` 이후 수정 없음) TTL도 그대로입니다.

## 2. 원인 후보

| # | 현상 | 후보 | 근거 | 확신도 |
|---|---|---|---|---|
| A | 1분 허용으로 광고가 안 나옴 | 광고를 불러오고 영상을 받아 끝까지 보기 전에 허용이 끝남 | 사용자가 "1분이 짧았던 것 같다"고 확인. 영상 서버 조회가 다시 차단되면 도중에 끊김 | 높음 |
| B | 광고 SDK가 실패를 기억 | 차단 상태에서 초기화에 실패한 SDK가 앱을 다시 켜기 전까지 재시도하지 않음 | 일반적인 SDK 동작이며 README에도 "게임에서 광고를 다시 요청해야 할 수 있다"고 명시 | 중간 |
| C | 차단 재개 후에도 광고가 나옴 | 허용 중 받은 주소를 TTL(최대 5분) 동안 기억 | 위 TTL 실측. 캐시된 주소로는 DNS 조회가 일어나지 않아 차단할 수 없음 | 중간 |
| D | 차단 재개 후에도 광고가 나옴 | 허용 중 맺은 연결을 SDK가 계속 재사용 | 연결은 DNS와 무관하게 유지됨 | 중간 |
| E | 차단 재개 후에도 광고가 나옴 | SDK가 미리 내려받아 둔 광고를 인터넷 없이 재생 | 보상형 광고 SDK가 다음 광고를 미리 캐시하는 것은 일반적인 설계 | 중간 |

C·D·E는 허용을 쓰는 한 DNS 차단 앱이 완전히 막을 수 없는 부분이 있습니다. 개선은 C를 줄이고 A를 완화하는 데 집중합니다.

## 3. 개선안

### 3.1 허용 중 응답의 TTL 줄이기 (C 완화)

허용 중에 내려가는 DNS 응답의 TTL을 짧게 고치면, 차단이 재개된 뒤 남은 주소가 몇 초 안에 만료됩니다.

`DnsPacket.kt`에 추가:

```kotlin
/**
 * Lowers answer/authority/additional TTLs to at most [maxTtl] seconds.
 * The EDNS OPT pseudo-record (type 41) stores flags in its TTL field and is left alone.
 * Malformed input is returned unchanged.
 */
fun capTtl(response: ByteArray, maxTtl: Int): ByteArray {
    if (response.size < 12) return response
    val out = response.copyOf()
    var pos = 12
    repeat(u16(out, 4)) {                       // question section
        pos = skipName(out, pos) ?: return response
        pos += 4
        if (pos > out.size) return response
    }
    repeat(u16(out, 6) + u16(out, 8) + u16(out, 10)) {   // answer + authority + additional
        pos = skipName(out, pos) ?: return response
        if (pos + 10 > out.size) return response
        if (u16(out, pos) != 41) {
            val ttl = (u16(out, pos + 4).toLong() shl 16) or u16(out, pos + 6).toLong()
            if (ttl > maxTtl) { put16(out, pos + 4, maxTtl ushr 16); put16(out, pos + 6, maxTtl and 0xffff) }
        }
        pos += 10 + u16(out, pos + 8)
        if (pos > out.size) return response
    }
    return out
}

private fun skipName(b: ByteArray, start: Int): Int? {
    var pos = start
    while (pos < b.size) {
        val length = b[pos].toInt() and 255
        when {
            length == 0 -> return pos + 1
            length and 0xc0 == 0xc0 -> return if (pos + 2 <= b.size) pos + 2 else null
            length and 0xc0 != 0 -> return null
            else -> pos += 1 + length
        }
    }
    return null
}
```

`DnsVpnService.readPackets()`의 DoH 응답 처리에서 허용 중일 때만 적용합니다.

```kotlin
val resolved = current.dns.resolve(query)
// ... 예외 처리 그대로 ...
write(current, query, if (ShieldState.paused()) DnsPacket.capTtl(resolved, 5) else resolved)
```

주의:

- 허용 중에는 같은 도메인을 5초마다 다시 조회하므로 DoH 요청이 늘어납니다. 허용 시간이 최대 5분이라 부담은 작습니다.
- Android 시스템 DNS 캐시가 응답의 TTL을 그대로 따르는지는 이 환경에서 확인하지 못했습니다. Chrome과 일부 앱은 자체 DNS 캐시를 가지고 있어 이 TTL을 무시할 수 있습니다. **기기에서 효과를 확인해야 합니다.**
- 허용 직전에 받아 둔 기존 응답은 줄어들지 않습니다.

### 3.2 알림에 5분 허용 버튼 추가 (A 완화)

알림 버튼은 최대 3개까지 표시됩니다. 현재 두 개(1분 허용 또는 재개, 중지)를 세 개로 늘립니다.

`DnsVpnService.notification()`:

```kotlin
val longPause = PendingIntent.getService(this, 4,
    Intent(this, DnsVpnService::class.java).setAction(PAUSE).putExtra("duration", 300000L),
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
// ... 기존 Builder 체인 ...
    .addAction(Notification.Action.Builder(null, if (paused) "지금 차단 재개" else "1분 허용", pauseIntent).build())
    .apply { if (!paused) addAction(Notification.Action.Builder(null, "5분 허용", longPause).build()) }
    .addAction(Notification.Action.Builder(null, "중지", stopIntent).build()).build()
```

- `requestCode`(4)를 기존 값(0~3)과 겹치지 않게 둡니다. 같은 요청 코드면 `FLAG_UPDATE_CURRENT`가 이전 알림 버튼의 시간까지 덮어씁니다.
- 앱 안의 메뉴 기본 선택을 3분으로 두는 것도 검토합니다. 보상형 광고는 불러오기·재생·보상 확인에 1분 이상 걸리는 경우가 많습니다.

### 3.3 차단 재개 안내 표시 (C·D·E 안내)

차단이 재개된 직후에는 광고가 남아 있을 수 있다는 점을 화면에 알립니다.

`ShieldState`에 추가:

```kotlin
val resumedAt = AtomicLong()      // 최근 재개 시각(elapsedRealtime), 0이면 없음
fun recentlyResumed(now: Long = SystemClock.elapsedRealtime()) = resumedAt.get() != 0L && now - resumedAt.get() < 300_000
```

`DnsVpnService`:

```kotlin
// 허용 시작(PAUSE)할 때
ShieldState.resumedAt.set(0)

// 지금 차단 재개(RESUME)할 때
ShieldState.resumedAt.set(SystemClock.elapsedRealtime())

// pauseRefresh의 만료 분기
else { ShieldState.resumedAt.set(SystemClock.elapsedRealtime()); updateNotification() }
```

표시 문구(알림 본문과 `MainActivity` 설명 영역):

> 차단을 재개했습니다. 허용 중 받은 광고 주소가 만료되려면 최대 5분 걸릴 수 있습니다. 바로 적용하려면 차단을 껐다 켜고 게임을 다시 실행하세요.

### 3.4 선택: 재개 시 VPN 자동 재시작 (위험 있음)

차단 재개 때 VPN 세션을 새로 만들면 Android의 DNS 캐시가 새로 시작됩니다. 효과는 가장 확실하지만 아래 위험이 있어 **기본 동작으로 넣지 않고 설정으로만 제공**하는 것을 권합니다.

- 앱들이 네트워크 변경을 감지해 진행 중인 통신이 잠깐 끊길 수 있습니다.
- 앱 교체 때처럼 VPN이 잠시 내려가는 동안 차단이 비어 있는 구간이 생길 수 있습니다.
- 이 동작은 에뮬레이터와 실제 기기에서 확인하기 전에는 켜지 않습니다.

### 3.5 선택: 연결 중 최근 차단 도메인 보기

게임이 어떤 광고 도메인을 막혀서 실패했는지 알 수 있으면, 그 도메인만 허용 목록에 넣어 허용 시간을 따로 누를 필요가 없어집니다. 최근 차단 도메인 20개를 **메모리에만** 보관하고 연결이 끝나면 지웁니다. README의 "조회 도메인 기록을 저장하지 않는다"는 방침과 충돌하지 않도록, 파일·설정에 쓰지 않고 앱 안내 문구에 이 사실을 적어야 합니다. 작업량이 있으므로 3.1~3.3 반영 후 필요할 때 진행합니다.

## 4. 사용자가 지금 할 수 있는 것

1. 게임을 완전히 종료합니다 (최근 앱에서 밀어서 종료).
2. AdShield에서 **5분 허용**을 누릅니다.
3. 게임을 새로 실행해서 광고를 봅니다.
4. 광고를 본 뒤 차단이 계속 우회되면 **차단을 껐다 켜고 게임을 다시 실행**합니다.

AdShield를 완전히 끄고도 같은 광고가 나오지 않으면 AdShield 때문이 아닙니다 (광고 재고, 하루 시청 한도, 지역, 구글 플레이 서비스 등).

## 5. 검증 방법

1. **단위 테스트** (`DnsPacketTest`에 추가):

   ```kotlin
   private fun bytes(vararg v: Int) = v.map { it.toByte() }.toByteArray()

   @Test fun capTtlLowersAnswerButKeepsOptFlags() {
       val response = bytes(
           0x12, 0x34, 0x81, 0x80, 0, 1, 0, 1, 0, 0, 0, 1,        // 헤더: 질문 1, 응답 1, 추가 1
           1, 'a'.code, 3, 'c'.code, 'o'.code, 'm'.code, 0, 0, 1, 0, 1,   // 질문 a.com A IN
           0xc0, 12, 0, 1, 0, 1, 0, 0, 1, 0x2c, 0, 4, 1, 2, 3, 4,         // 응답, TTL 300
           0, 0, 41, 0x10, 0, 0, 0, 0x80, 0, 0, 0)                          // OPT, 플래그 DO
       val capped = DnsPacket.capTtl(response, 5)
       assertArrayEquals(bytes(0, 0, 0, 5), capped.copyOfRange(29, 33))        // 응답 TTL
       assertArrayEquals(response.copyOfRange(44, 48), capped.copyOfRange(44, 48))  // OPT 플래그 유지
   }

   @Test fun capTtlReturnsMalformedInputUnchanged() {
       val broken = bytes(0x12, 0x34, 0x81, 0x80, 0, 1, 0, 1, 0, 0, 0, 0, 1, 'a'.code)
       assertArrayEquals(broken, DnsPacket.capTtl(broken, 5))
   }
   ```

   추가로 TTL이 이미 5 이하인 응답이 그대로인지, 압축 포인터 이름이 있는 응답에서 TTL 위치가 맞는지 확인하는 테스트를 넣습니다.
2. **빌드와 Lint:** `.\gradlew.bat testDebugUnitTest lintDebug`
3. **기기 확인:** 허용 후 차단이 재개되었을 때, 허용 중 방문한 광고 도메인이 몇 초 안에 다시 차단되는지 확인합니다 (Chrome 자체 캐시는 별개).
4. 버전과 `RELEASE_NOTES.md`를 갱신하고, README의 "보상형 광고 · 잠시 허용" 항목에 재개 직후 안내를 한 줄 추가합니다.

## 6. 한계

- 앱 코드의 버그는 찾지 못했고, 위 원인은 기기에서 재현해 확인하지 않았습니다.
- Android DNS 캐시와 각 게임·광고 SDK의 캐시·재시도 동작은 확인하지 못했습니다.
- 3.1의 TTL 줄이기가 실제 기기에서 효과가 있는지는 구현 후 확인이 필요합니다.
- 연결 재사용(D)과 광고 사전 캐시(E)는 DNS 차단으로 해결할 수 없습니다.
