# AdShield Android

Android 8.0 이상용 로컬 VPN 기반 광고·추적 DNS 차단 앱입니다. Kotlin으로 구현하며 기기 전체의 기본 DNS 요청을 처리합니다.

[검토용 APK와 변경 사항](https://github.com/Jang1117/AdShield/releases/tag/v0.4.0) · [변경 이력](CHANGELOG.md)

**설치 검증 제한(Play Protect):** Android 16 에뮬레이터의 Google Play Protect가 공식 0.2.1 APK를 “Harmful app blocked”로 분류했습니다. AdShield의 VPN을 끈 일반 연결에서도 같은 결과였고 원인은 특정하지 못했습니다. 그 뒤 접근성 서비스와 앱 내 설치 권한이 추가됐으므로 최신 버전의 판정은 새로 확인해야 합니다. 0.4.0 준비 중 에뮬레이터에 `adb install`로 0.3.1을 설치했을 때는 차단되지 않았지만, 이 경로는 Play Protect의 설치 전 검사를 거치지 않아 판정 결과로 볼 수 없습니다. 그래서 계속 검토용 사전 릴리스로 표시하고 자동 업데이트 대상에서 제외합니다. 설치 중 경고가 나오면 [Google 안내](https://developers.google.com/android/play-protect/warning-dev-guidance)의 재검토 절차를 따르세요. 접근성 서비스를 별도 앱으로 분리하는 방안은 [docs/youtube-auto-skip-guide.md](docs/youtube-auto-skip-guide.md)에 있으며 아직 적용하지 않았습니다.

[정확한 배포 APK 해시·서명과 검증 결과](diagnostics/play-protect-v0.2.1/report.json), 차단 화면 및 제출하지 않은 재검토 요청 초안을 `diagnostics/play-protect-v0.2.1/`에 보관했습니다. Google 또는 VirusTotal에 재검토 자료를 제출하지 않았습니다.

## 사용

공식 릴리스의 `AdShield-v버전.apk`를 설치하고 **차단 켜기**를 누른 뒤 Android VPN 연결을 승인하세요. 다른 VPN과는 동시에 사용할 수 없습니다. Android의 **VPN 없는 연결 차단**은 꺼 두세요. DNS만 VPN을 거치므로 해당 설정을 켜면 일반 인터넷 연결이 차단됩니다.

- **유튜브 광고 자동 건너뛰기**: 유튜브 앱에서 약 5초 후 나타나는 '건너뛰기' 버튼을 접근성 서비스를 통해 자동으로 대신 눌러 줍니다. 유튜브 앱 화면 이벤트만 수신하며 화면 내용을 저장하거나 전송하지 않습니다. 건너뛸 수 없는 광고(15~30초), 피드/검색 스폰서 광고 카드, 영상 내 크리에이터 협찬(스폰서) 구간은 제외됩니다.
- **앱별 제외**: 이름·패키지명으로 앱을 검색하고 제외할 게임을 선택한 뒤 **적용**합니다. ‘제외한 앱만 보기’와 ‘모두 해제’를 지원하며 검색으로 숨겨진 선택도 유지합니다. 적용 시 실제 변경이 있으면 VPN을 재연결하고 최근 기록을 초기화합니다. 진행 중인 일시 허용 기한은 유지합니다. 제외한 앱은 AdShield의 DNS 차단·암호화를 우회해 기기의 원래 DNS를 사용합니다. 실행 중인 게임은 다시 실행해 주세요. 보상 지급은 게임과 원래 네트워크의 정책에 달려 있습니다.
- **최근 DNS 도메인**: 최근 200건의 차단·통과·일시 허용·오류를 메모리에서 확인합니다. 도메인 검색과 결과별 필터, 시각·요청 종류·처리 시간·DNS 응답 코드를 표시합니다. ‘통과’는 AdShield가 조회를 허용했다는 뜻으로, DNS 서버 자체의 차단 여부와는 다릅니다. 제외 앱과 브라우저 자체 보안 DNS는 이 목록에 나타나지 않습니다. 기록을 끄거나 지울 수 있으며 VPN 종료·재연결 시 삭제됩니다.
- **기록에서 도메인 관리**: 행을 탭하거나 길게 눌러 복사·항상 허용·차단·직접 설정 해제를 선택합니다. 규칙은 하위 도메인에도 적용되고 허용 목록이 우선합니다. 직접 추가한 규칙은 로컬 설정에 영구 보관합니다. 상위 도메인의 허용이 새 차단 규칙보다 우선하면 안내하며, 규칙으로 표현할 수 없는 DNS 이름에는 복사만 제공합니다.
- **암호화 DNS 선택**: Cloudflare (기본), Google Public DNS, AdGuard DNS(자체 광고 차단) 중 원하는 DNS over HTTPS 서버를 선택할 수 있습니다.
- **필터 목록 관리**: 기본 목록(StevenBlack, YousList) 켜기/끄기, 추천 목록(HaGeZi Pro, HaGeZi Gambling Medium) 추가, 그리고 HTTPS URL 직접 입력(최대 5개)을 지원합니다. hosts 형식과 줄당 1개 도메인 형식을 모두 파싱합니다.
- **보상형 광고 · 잠시 허용**: 1분·3분·5분 동안 기기 전체의 도메인 차단을 해제합니다. VPN과 DNS 암호화는 유지됩니다. 허용 중 내려받는 DNS 응답의 TTL을 5초로 제한하여 차단 재개 후 잔존 주소가 빠르게 만료되도록 돕습니다. 시간이 지나면 자동으로 차단하며 **지금 차단 재개**로 즉시 복귀할 수도 있습니다. 알림에는 1분 허용/재개 외에 5분 허용 버튼이 제공됩니다.
- **차단/허용 목록**: 한 줄에 도메인 하나를 입력합니다. 하위 도메인에도 적용되며 허용 목록이 우선합니다. 실행 중 변경할 수 있습니다.
- **앱 업데이트**: 12시간 주기로 GitHub 릴리스를 확인합니다. 기본적으로 정식 릴리스를 확인하며, ‘검토용 사전 릴리스 포함’ 설정을 켜면 사전 릴리스도 업데이트 대상에 포함됩니다. 자동 다운로드는 Android가 무제한으로 분류한 네트워크에서만 진행합니다.
- **설치**: 알림 또는 앱 업데이트 화면에서 설치를 선택하세요. 필요한 경우 Android의 **이 출처 허용**과 설치 승인을 받습니다.

처음 실행하면 필터와 업데이트 확인을 예약합니다. 자동 작업은 Android 절전·네트워크 정책에 따라 늦어질 수 있습니다. 자동 동작을 기능별로 끌 수 있으며 최근 성공 시각과 오류 상태를 확인할 수 있습니다.

**0.1.0 개발용 APK에서 최초 전환:** 배포용 키로 서명을 시작했으므로 기존 개발용 앱을 삭제한 후 공식 APK를 설치해야 합니다. 이때 기존 설정이 삭제됩니다. 이후 공식 릴리스 간에는 같은 서명으로 설정을 유지하며 업데이트합니다. 앱 교체 중 VPN이 종료될 수 있으므로 업데이트 후 다시 켜 주세요.

- **DNS 캐시·서버 자동 전환**: 응답을 TTL만큼 보관하고 같은 질문의 동시 조회를 합칩니다. 선택한 DNS 서버가 연속 실패하면 Cloudflare·Google 중 남은 서버로 자동 전환하며 설정에서 끌 수 있습니다.
- **CNAME 위장 추적기 차단**: 정상 도메인이 차단 목록의 도메인으로 CNAME 연결되면 막습니다. 설정에서 끌 수 있습니다.
- **비공개 DNS 경고**: 비공개 DNS가 호스트로 고정되어 AdShield를 우회하는 경우 홈 화면에 알립니다.
- **안드로이드 오토**: 항상 VPN에서 제외합니다.

## 개발과 빌드

JDK 17, Android SDK 36과 `ANDROID_HOME` 또는 `local.properties`의 `sdk.dir` 설정이 필요합니다.

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

개발용 APK: `app/build/outputs/apk/debug/app-debug.apk`. 개발용 서명은 공식 배포용 서명과 달라 공식 APK로의 앱 내 업데이트가 거부됩니다.

## 릴리스 관리

저장소: https://github.com/Jang1117/AdShield

최초 한 번 `JAVA_HOME`을 설정하고 `python scripts/create_signing.py`를 실행하면 개인 홈 `.android/`에 전용 키와 서명 설정을 만듭니다. 기존 파일은 덮어쓰지 않습니다. **`adshield-release.jks`와 `adshield-signing.properties`를 안전하게 백업하세요.** 두 파일은 Git에 포함하지 않습니다. 키를 잃으면 기존 설치본과 호환되는 업데이트를 만들 수 없습니다.

`python scripts/upload_signing_secrets.py`는 키를 GitHub Actions의 `ADSHIELD_KEYSTORE_B64`, `ADSHIELD_STORE_PASSWORD`, `ADSHIELD_KEY_PASSWORD` 비밀값으로 등록합니다. 값을 출력하지 않으며 저장소 소유자의 GitHub CLI 로그인이 필요합니다.

1. `app/build.gradle.kts`의 `versionCode`를 증가시키고 `versionName`과 `RELEASE_NOTES.md`를 갱신합니다.
2. 변경을 커밋하고 `main`에 푸시합니다. 자동 빌드·테스트·Lint가 실행됩니다.
3. 버전과 같은 `v버전` 태그를 만들어 푸시합니다. 예: `v0.2.0`.
4. Release 워크플로가 테스트·Lint·서명 빌드 후 APK, `update.json`, `SHA256SUMS`를 GitHub 사전 릴리스에 올립니다. 현재 Play Protect 설치 차단 검토 때문에 사전 릴리스가 기본값입니다.
5. 설치 검토가 해결된 배포본은 GitHub에서 정식 릴리스로 전환할 수 있습니다. 앱은 정식 릴리스만 자동 업데이트 대상으로 사용합니다.

로컬 배포용 확인:

```powershell
.\gradlew.bat testDebugUnitTest lintRelease assembleRelease
python scripts/package_release.py
```

파일은 Git에서 제외되는 `dist/`에 생성됩니다. CI와 로컬은 같은 전용 키를 사용합니다. `update.json`은 정수 versionCode, versionName, 태그, 크기, SHA-256을 포함합니다. 다운로드 주소는 고정 저장소와 검증된 태그로 구성하며 앱에 인증 토큰을 포함하지 않습니다.

## 구조와 검증

- `DnsVpnService`, `DnsPacket`: 가상 DNS `10.73.0.2/32`만 TUN으로 라우팅하고 IPv4/UDP 패킷을 검증하며 응답의 CNAME 대상도 검사합니다. 안드로이드 오토는 항상 제외합니다. 일반 통신과 IPv6는 직접 연결합니다.
- `EncryptedDns`: 고정 부트스트랩 IP와 보호된 소켓으로 DNS 조회 루프를 피하고 TLS 연결을 재사용합니다. 중지 시 요청을 취소합니다.
- `DnsResolver`, `DnsCache`: TTL 캐시, 같은 질문의 동시 조회 합치기, 서버 장애 시 자동 전환과 복귀를 담당합니다. 규칙 검사는 캐시 앞에 있습니다.
- `PrivateDns`: Android 비공개 DNS 엄격 모드를 감지해 경고 문구를 만듭니다.
- `ShieldState`: 조회마다 경과 시간 기준으로 해제 기한을 확인합니다. VPN 중지는 해제를 초기화하며, 앱 제외·DNS 설정 적용을 위한 재연결은 기존 기한을 유지합니다.
- `DnsQueryLog`, `TrafficActivity`: 세션과 요청 시점의 기록 세대를 검사하는 동기화된 메모리 큐, 결과별 검색, 도메인 설정을 제공합니다. 기록 끄기·지우기와 재연결 뒤 늦은 응답이 기록을 되살리지 않습니다.
- `AppExclusionsDialog`, `UserRules`: 검색과 독립적인 앱 선택 상태, 저장 시 적용, 동시 규칙 편집 직렬화를 담당합니다.
- `FilterRepository`: 크기·항목 수 제한, 검증 후 원자적 파일 교체, 이전 필터 유지, 사용자 예외 병합을 담당합니다. 출처 주석을 포함한 원본을 기기에 보관합니다.
- `Maintenance`: WorkManager 네트워크 제약과 재시도로 백그라운드 작업을 수행합니다. APK 다운로드 중 제약 해제·작업 취소를 감지합니다.
- `AppUpdates`, `AppRelease`: 고정 GitHub 릴리스, 비공개 저장, APK 검증, 제한된 FileProvider URI를 사용합니다. 설치 직전에 백그라운드에서 다시 검증합니다.

단위 테스트는 DNS·체크섬·EDNS·비정상 입력, 규칙 우선순위, hosts 파싱, 일시 해제 기한, 릴리스 메타데이터와 다운로드 상한을 확인합니다. Android 통합 테스트는 실제 DoH·해제 만료, 필터 다운로드, APK 해시·버전·서명 검사를 확인합니다. `scripts/smoke_test.py`는 폐기 가능한 에뮬레이터에서 실제 UI와 VPN의 차단·허용 편집 및 반복 연결을 검사합니다.

0.4.0은 단위 테스트 61개와 Debug 빌드를 통과했고 Release 빌드·Lint는 릴리스 CI에서 실행합니다. 새 테스트는 캐시 만료·TTL 감소·ID 재작성, 오류·0 TTL 비저장, 질문 유형 구분, 용량 제한, 16개 동시 조회 합치기, 실패 전파, 서버 전환·건너뛰기·복귀, 전 서버 실패 안내, CNAME 압축 이름·순환 포인터, 비공개 DNS 경고 조건을 확인합니다.

에뮬레이터(Android 16)에서는 `scripts/smoke_test.py`(차단·허용·규칙 편집·잠시 허용·재시작 3회)가 통과했고, 비공개 DNS를 `dns.google`로 고정했을 때 홈 화면 경고가 표시되는 것을 확인했습니다. 서로 다른 20개 이름을 60개 동시 UDP 질의로 보냈을 때 59개가 6.8초 안에 응답했습니다(나머지 1개는 클라이언트 도구 시간 제한으로 보이지만 원인은 확인하지 않았습니다). **확인하지 못한 것:** 실제 휴대전화의 VPN 라우팅·절전·네트워크 전환, DNS 서버 장애 시 자동 전환의 실제 네트워크 시험(단위 테스트의 가짜 서버로만 검증), 안드로이드 오토 연결 상태에서의 동작(제외 목록 적용만 코드로 확인), Play Protect 판정. 앱 제외 설정 및 빠른 규칙 편집의 Android 통합 테스트는 작성·빌드했으나 실행하지 않았습니다. 의존성·KTX 등 Lint 경고는 남아 있고 오류는 없습니다.

통합 테스트 픽스처는 `app/build/update-test-assets/`의 `valid-update.apk`와 `wrong-signer.apk`입니다. 현재 버전의 개발용/배포용 APK를 각각 복사한 뒤 `-PupgradeTestBase`로 코드 1의 개발용 설치본과 테스트 APK를 빌드하세요. **이 옵션의 APK는 배포하지 마세요.** VPN 권한을 한 번 승인해야 합니다. `ADSHIELD_BOOTSTRAP_ONLY=1`로 smoke 스크립트를 실행하면 권한 승인까지만 진행합니다. 테스트는 실제 외부 네트워크를 사용합니다.

## 한계와 개인정보

앱 자체 DoH/DoT, 다른 DNS 직접 조회, 직접 IP, 캐시된 주소는 우회할 수 있습니다. Android 비공개 DNS에 따라 기본 조회 경로가 달라질 수 있습니다. 같은 도메인의 광고를 구분하거나 HTML 요소를 숨기지는 않습니다. 사이트가 자기 서버에서 직접 보여주는 배너(예: 뉴토끼의 상단 배너)는 콘텐츠 이미지와 같은 호스트를 쓰기 때문에 DNS 차단으로 막을 수 없습니다. 호스트를 막으면 웹툰 표지도 함께 사라집니다. 이 경우 배너를 숨기려면 화면 요소 필터를 지원하는 브라우저 확장이 필요합니다. 보상형 광고를 자동 판별하는 기능은 없으며 사용자가 허용 시간을 정합니다. 앱별 제외 목록에 추가된 앱은 기기 원래 DNS를 사용하므로 광고와 추적이 차단되지 않습니다. AdGuard DNS 서버 선택 시 서버 자체 광고 차단으로 인해 '잠시 허용'이나 허용 목록이 해당 도메인에 적용되지 않을 수 있습니다.

유튜브 광고 자동 건너뛰기는 '건너뛰기' 버튼이 제공되는 광고에 한해 접근성 서비스로 대신 클릭하며, 약 5초간의 광고 재생은 불가피합니다. 건너뛸 수 없는 광고, 피드/검색 스폰서 카드, 영상 내 크리에이터 협찬(스폰서) 구간은 지원하지 않습니다. 접근성 서비스는 유튜브 앱 화면 이벤트만 수신하며 화면 내용을 저장하거나 네트워크로 전송하지 않습니다.

클라이언트 TCP DNS, IPv6 DNS 패킷, 단편 재조립, 압축 질문은 미지원입니다. DNS 캐시는 VPN을 끄면 사라집니다. 비공개 DNS 엄격 모드는 감지해 알리기만 하며 AdShield가 대신 바꿀 수 없습니다. CNAME 검사는 CNAME 레코드만 보며 HTTPS/SVCB 대상 이름은 보지 않습니다. 응답은 EDNS 한도(기본 512바이트)와 MTU 안으로 제한하고 초과 시 SERVFAIL을 반환합니다. AAAA 조회는 IPv4 UDP로 받을 수 있습니다. 사설 도메인, 캡티브 포털, 공용 DoH 차단망, 실기기 절전·네트워크 전환은 추가 검증이 필요합니다.

웹 콘텐츠는 저장하지 않습니다. 최근 DNS 도메인 200건과 통계는 메모리에만 보관하고 VPN 종료·재연결 시 삭제합니다. 기록 사용 여부와 사용자가 직접 추가한 허용·차단 규칙은 로컬 설정에 저장합니다. 기록 끄기는 기존 기록도 삭제합니다. 허용된 DNS 질의는 선택한 DoH 서버(Cloudflare/Google/AdGuard)로 전달되고, 서버 자동 전환을 켜 두면 장애 때 Cloudflare 또는 Google로도 전달됩니다. 응답은 최대 5분 메모리에 보관합니다. 필터·릴리스 요청은 GitHub에 전달됩니다. 일반 인터넷 IP를 숨기거나 통신을 암호화하는 VPN은 아닙니다. IPv4 부트스트랩을 사용하므로 IPv6 전용망은 별도 대응이 필요합니다.

[오픈소스 고지](THIRD_PARTY_NOTICES.md) · [Android VPN](https://developer.android.com/develop/connectivity/vpn) · [Cloudflare DoH](https://developers.cloudflare.com/1.1.1.1/encryption/dns-over-https/make-api-requests/dns-wireformat/) · [WorkManager](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work)
