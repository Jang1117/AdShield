# AdShield Android

Android 8.0 이상용 로컬 VPN 기반 광고·추적 DNS 차단 앱입니다. Kotlin으로 구현하며 기기 전체의 기본 DNS 요청을 처리합니다.

[검토용 APK와 변경 사항](https://github.com/Jang1117/AdShield/releases/tag/v0.3.0)

**현재 설치 검증 제한:** Android 16 에뮬레이터의 Google Play Protect가 공식 0.2.1 APK를 “Harmful app blocked”로 분류했습니다. AdShield의 VPN을 끈 일반 연결에서도 같은 결과였습니다. 자동 다운로드·알림·APK 해시/버전/서명 검증·Android 설치 승인 화면 진입까지 확인했으며, 실제 설치 완료와 설정 보존은 확인하지 못했습니다. 원인을 특정하지 못했으므로 검토용 사전 릴리스로 표시하고 자동 업데이트 대상에서 제외했습니다. [Google 공식 분류 재검토 안내](https://developers.google.com/android/play-protect/warning-dev-guidance)를 통해 검토가 필요합니다.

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

## 0.3.0: 앱별 제외와 DNS 도메인 기록

0.2.7의 기본 제외 목록과 최근 차단 20개 표시를 확장했습니다. 실행 아이콘이 있는 앱을 검색하며 저장된 앱이 현재 목록에서 사라져도 제외 해제가 가능하도록 표시합니다. 취소하면 변경하지 않고, 선택을 바꾸지 않은 적용은 VPN을 재연결하지 않습니다. 전체 앱 조회 권한을 추가하지 않습니다.

기록은 도메인과 결과 등 최대 200건을 프로세스 메모리에만 보관합니다. 기록 사용 여부(불리언)만 설정에 저장하며 도메인 기록을 파일·Logcat·서버로 내보내지 않습니다. 복사는 사용자가 직접 요청한 도메인만 클립보드에 전달합니다. 기록 삭제·사용 중지·VPN 종료·재연결 전의 늦은 응답은 세션/세대 검증으로 폐기합니다. 기록 화면에 남아 있는 행과 도메인 대화상자도 초기화하고, 화면이 배경으로 가면 표시용 복사본을 비웁니다.

v0.3.0에서 앱별 제외와 최근 기록을 보강했습니다. IPv6 패킷 처리·새 DNS 프리셋·추가 필터·새 접근성 기능은 이번 변경에 포함하지 않습니다. 이전 버전의 기존 기능은 유지합니다.

## 0.2.7: 유튜브 광고 자동 건너뛰기 추가

유튜브 앱에서 건너뛰기 버튼이 나타났을 때 대신 눌러주는 접근성 기능을 추가했습니다.

- **자동 건너뛰기 (YouTubeSkipService)**: 약 5초 후 버튼이 활성화되면 1초 안에 자동 클릭
- **개인정보 및 접근성 제한 강제**: 이벤트 대상을 유튜브 앱(`com.google.android.youtube`) 하나로 한정하며 화면 내용을 저장·전송하지 않고 건너뛴 횟수(숫자)만 기록
- **오작동 방지**: 알려진 버튼 ID 및 정규화된 텍스트 완전 일치, 1초 쿨다운 적용
- **스폰서 광고 제외**: 피드 광고 카드와 영상 내 협찬 구간(SponsorBlock)은 지원 범위에서 명시적으로 제외
- 상세 분석은 [docs/youtube-auto-skip-guide.md](docs/youtube-auto-skip-guide.md)를 참고하세요.

## 0.2.6: 유료 앱 격차 해소 4가지 핵심 기능 추가

유료 광고 차단 앱과의 기능 격차를 좁히는 4가지 핵심 기능과 VPN 재시작 동작을 추가했습니다.

- **앱별 제외 (Per-app exclusion)**: VPN에서 특정 앱을 제외(`addDisallowedApplication`)하여 해당 앱은 기기 원래 DNS로 통신하도록 설정
- **최근 차단 도메인 보기**: 이번 연결 중 차단된 도메인 20개를 메모리에서 확인하고 원클릭으로 허용 목록에 추가
- **암호화 DNS 서버 선택**: Cloudflare, Google Public DNS, AdGuard DNS 프리셋 선택 지원
- **필터 목록 관리**: 기본 필터 On/Off, 추천 필터(HaGeZi Pro, Gambling Medium) 추가, 사용자 HTTPS 필터 목록 추가(최대 5개) 및 단일 도메인 줄바꿈 형식 파서 지원
- **VPN 세션 즉시 재시작**: 설정 변경 시 VPN 연결 중단 없이 새 세션을 재구성하는 `RESTART` 액션 추가
- 상세 분석은 [docs/feature-parity-guide.md](docs/feature-parity-guide.md)를 참고하세요.

## 0.2.5: 보상형 광고 "잠시 허용" 개선 및 잔존 캐시 완화

보상형 광고 시청을 위해 차단을 잠시 허용했을 때 시간이 너무 짧거나, 재개 후에도 광고가 계속 나오는 문제를 완화했습니다.

- 허용 중 전달되는 DNS 응답의 TTL을 최대 5초로 제한(`DnsPacket.capTtl`)하여 차단 재개 후 남은 주소 캐시 만료 유도
- 알림에 "5분 허용" 액션 버튼 추가 (1분 허용과 함께 제공)
- 화면 메뉴 기본 권장 옵션을 "3분 허용 (권장)"으로 보완
- 차단 재개 직후 화면과 알림에 "차단을 재개했습니다. 허용 중 받은 광고 주소가 만료되려면 최대 몇 분 걸릴 수 있습니다" 안내 표시
- 상세 분석은 [docs/rewarded-ad-pause-guide.md](docs/rewarded-ad-pause-guide.md)를 참고하세요.

## 0.2.4: 앱 업데이트 확인 개선 및 사전 릴리스 옵션 추가

이전 버전에서 모든 릴리스가 사전 릴리스(prerelease)로 배포될 때 GitHub `releases/latest` API가 404를 반환하여 새 버전을 찾지 못하던 문제를 해결했습니다.

- GitHub 릴리스 목록 API(`releases?per_page=5`)를 조회하도록 변경
- ‘검토용 사전 릴리스 포함’ 설정 스위치 추가 (기본값 꺼짐)
- 사전 릴리스만 존재해 제외된 경우 화면에 명확한 안내 문구 표시
- 수동 새 버전 확인 시 기존 대기 작업을 즉시 대체(`ExistingWorkPolicy.REPLACE`)
- 대용량/저속 네트워크 환경을 위해 APK 다운로드 시 전체 통신 타임아웃(callTimeout) 제한 해제
- 상세 분석은 [docs/update-check-guide.md](docs/update-check-guide.md)를 참고하세요.

## 0.2.3: 뉴토끼 추적기 및 도박 배너 목적지 보완

뉴토끼(`newtoki1.org` 등)에서 관찰된 방문·클릭 추적 호스트 `whoas.xyz`와 배너 클릭 목적지 도박 도메인 26개를 기본 차단 목록에 추가했습니다.

배너 이미지는 웹툰 썸네일과 같은 호스트(`apitk.peertrk.com`)에서 제공되므로 DNS 수준에서 호스트를 차단하면 콘텐츠 이미지까지 사라집니다. 따라서 해당 호스트는 허용을 유지합니다. 배너 자체의 시각적 숨김에는 화면 요소 숨김 규칙(브라우저 확장 uBlock Origin 등)이 필요합니다. 상세 분석 및 브라우저 규칙은 [docs/newtoki-banner-guide.md](docs/newtoki-banner-guide.md)를 참고하세요.

공식 이전 설치본에는 같은 서명의 0.2.3 APK를 업데이트할 수 있습니다.

## 0.2.2: aagag.com 광고 누락 수정

기존 약 8만 개 범용 필터는 `external-api.impression-neo.naver.com`, `nam.veta.naver.com`, 사이트의 광고 중계 서버 `nva.aagag.com`을 허용하고 있었습니다. 모바일 페이지의 광고 JSONP와 광고 이미지 요청이 그대로 성공하는 것을 확인했습니다. 관찰된 광고 전용 호스트만 보완하며 `ssl.pstatic.net`, `search.pstatic.net`, `a.aagag.com`, `i.aagag.com` 같은 공용 CDN·본문 서버는 차단하지 않습니다.

모바일 화면을 재현한 Chromium(412×915)에서 실제 홈페이지에 도메인 규칙을 적용해 비교했습니다. 확인된 한국 광고 도메인의 성공 응답은 10건에서 0건으로, 상단 광고 링크는 1개에서 0개로 줄었고 게시글 링크 28개와 본문 이미지 응답 26건은 유지됐습니다. DNS 차단은 빈 광고 컨테이너를 숨기지 못합니다. 이 검사는 Android 기기의 VPN을 직접 경유한 검사가 아닙니다. 게시글 상세 페이지는 Cloudflare 접근 확인이 떠 검증 범위에 포함하지 않았습니다.

[전후 비교와 검증 범위](diagnostics/aagag-2026-12-01/report.json) · [기존 화면](diagnostics/aagag-2026-12-01/before.png) · [수정 규칙 화면](diagnostics/aagag-2026-12-01/after.png)

공식 0.2.1 설치본에는 같은 서명의 0.2.2 APK를 업데이트할 수 있습니다. 업데이트 후 차단을 껐다 켜고 Chrome을 완전히 종료한 뒤 사이트를 다시 열어 DNS·연결 캐시의 영향을 줄이세요. Chrome에서 별도로 지정한 보안 DNS는 여전히 DNS 필터 경로를 우회할 수 있습니다. 0.2.1의 Play Protect 차단 기록은 위에 보관하며, 0.2.2의 설치 검증은 아직 수행하지 않았습니다.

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

- `DnsVpnService`, `DnsPacket`: 가상 DNS `10.73.0.2/32`만 TUN으로 라우팅하고 IPv4/UDP 패킷을 검증합니다. 일반 통신과 IPv6는 직접 연결합니다.
- `EncryptedDns`: 고정 부트스트랩 IP와 보호된 소켓으로 DNS 조회 루프를 피하고 TLS 연결을 재사용합니다. 중지 시 요청을 취소합니다.
- `ShieldState`: 조회마다 경과 시간 기준으로 해제 기한을 확인합니다. VPN 중지는 해제를 초기화하며, 앱 제외·DNS 설정 적용을 위한 재연결은 기존 기한을 유지합니다.
- `DnsQueryLog`, `TrafficActivity`: 세션과 요청 시점의 기록 세대를 검사하는 동기화된 메모리 큐, 결과별 검색, 도메인 설정을 제공합니다. 기록 끄기·지우기와 재연결 뒤 늦은 응답이 기록을 되살리지 않습니다.
- `AppExclusionsDialog`, `UserRules`: 검색과 독립적인 앱 선택 상태, 저장 시 적용, 동시 규칙 편집 직렬화를 담당합니다.
- `FilterRepository`: 크기·항목 수 제한, 검증 후 원자적 파일 교체, 이전 필터 유지, 사용자 예외 병합을 담당합니다. 출처 주석을 포함한 원본을 기기에 보관합니다.
- `Maintenance`: WorkManager 네트워크 제약과 재시도로 백그라운드 작업을 수행합니다. APK 다운로드 중 제약 해제·작업 취소를 감지합니다.
- `AppUpdates`, `AppRelease`: 고정 GitHub 릴리스, 비공개 저장, APK 검증, 제한된 FileProvider URI를 사용합니다. 설치 직전에 백그라운드에서 다시 검증합니다.

단위 테스트는 DNS·체크섬·EDNS·비정상 입력, 규칙 우선순위, hosts 파싱, 일시 해제 기한, 릴리스 메타데이터와 다운로드 상한을 확인합니다. Android 통합 테스트는 실제 DoH·해제 만료, 필터 다운로드, APK 해시·버전·서명 검사를 확인합니다. `scripts/smoke_test.py`는 폐기 가능한 에뮬레이터에서 실제 UI와 VPN의 차단·허용 편집 및 반복 연결을 검사합니다.

0.3.0의 단위 테스트 45개와 Debug/Release 빌드·Lint를 통과했습니다. 기록 상한, 동시 작성, 삭제·사용 중지 뒤 늦은 응답, 이전 세션 차단을 검증합니다. 앱 제외 설정 및 빠른 규칙 편집의 Android 통합 테스트는 작성·빌드했으며 실행하지 않았습니다. 실제 앱별 라우팅과 화면 조작은 기기에서 아직 확인하지 않았습니다. 이전 에뮬레이터 설치·Chrome 연결 명령은 자동 승인 검사에서 `blocked by policy`로 거부됐으며 이번에 재시도하지 않았습니다. 의존성·KTX 등 Lint 경고는 남아 있고 오류는 없습니다.

통합 테스트 픽스처는 `app/build/update-test-assets/`의 `valid-update.apk`와 `wrong-signer.apk`입니다. 현재 버전의 개발용/배포용 APK를 각각 복사한 뒤 `-PupgradeTestBase`로 코드 1의 개발용 설치본과 테스트 APK를 빌드하세요. **이 옵션의 APK는 배포하지 마세요.** VPN 권한을 한 번 승인해야 합니다. `ADSHIELD_BOOTSTRAP_ONLY=1`로 smoke 스크립트를 실행하면 권한 승인까지만 진행합니다. 테스트는 실제 외부 네트워크를 사용합니다.

## 한계와 개인정보

앱 자체 DoH/DoT, 다른 DNS 직접 조회, 직접 IP, 캐시된 주소는 우회할 수 있습니다. Android 비공개 DNS에 따라 기본 조회 경로가 달라질 수 있습니다. 같은 도메인의 광고를 구분하거나 HTML 요소를 숨기지는 않습니다. 사이트가 자기 서버에서 직접 보여주는 배너(예: 뉴토끼의 상단 배너)는 콘텐츠 이미지와 같은 호스트를 쓰기 때문에 DNS 차단으로 막을 수 없습니다. 호스트를 막으면 웹툰 표지도 함께 사라집니다. 이 경우 배너를 숨기려면 화면 요소 필터를 지원하는 브라우저 확장이 필요합니다. 보상형 광고를 자동 판별하는 기능은 없으며 사용자가 허용 시간을 정합니다. 앱별 제외 목록에 추가된 앱은 기기 원래 DNS를 사용하므로 광고와 추적이 차단되지 않습니다. AdGuard DNS 서버 선택 시 서버 자체 광고 차단으로 인해 '잠시 허용'이나 허용 목록이 해당 도메인에 적용되지 않을 수 있습니다.

유튜브 광고 자동 건너뛰기는 '건너뛰기' 버튼이 제공되는 광고에 한해 접근성 서비스로 대신 클릭하며, 약 5초간의 광고 재생은 불가피합니다. 건너뛸 수 없는 광고, 피드/검색 스폰서 카드, 영상 내 크리에이터 협찬(스폰서) 구간은 지원하지 않습니다. 접근성 서비스는 유튜브 앱 화면 이벤트만 수신하며 화면 내용을 저장하거나 네트워크로 전송하지 않습니다.

클라이언트 TCP DNS, IPv6 DNS 패킷, 단편 재조립, 압축 질문은 미지원입니다. 응답은 EDNS 한도(기본 512바이트)와 MTU 안으로 제한하고 초과 시 SERVFAIL을 반환합니다. AAAA 조회는 IPv4 UDP로 받을 수 있습니다. 사설 도메인, 캡티브 포털, 공용 DoH 차단망, 실기기 절전·네트워크 전환은 추가 검증이 필요합니다.

웹 콘텐츠는 저장하지 않습니다. 최근 DNS 도메인 200건과 통계는 메모리에만 보관하고 VPN 종료·재연결 시 삭제합니다. 기록 사용 여부와 사용자가 직접 추가한 허용·차단 규칙은 로컬 설정에 저장합니다. 기록 끄기는 기존 기록도 삭제합니다. 허용된 DNS 질의는 선택한 DoH 서버(Cloudflare/Google/AdGuard)로 전달되며, 필터·릴리스 요청은 GitHub에 전달됩니다. 일반 인터넷 IP를 숨기거나 통신을 암호화하는 VPN은 아닙니다. IPv4 부트스트랩을 사용하므로 IPv6 전용망은 별도 대응이 필요합니다.

[오픈소스 고지](THIRD_PARTY_NOTICES.md) · [Android VPN](https://developer.android.com/develop/connectivity/vpn) · [Cloudflare DoH](https://developers.cloudflare.com/1.1.1.1/encryption/dns-over-https/make-api-requests/dns-wireformat/) · [WorkManager](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work)
