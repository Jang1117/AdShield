# AdShield Android

Android 8.0 이상용 로컬 VPN 기반 광고·추적 DNS 차단 앱입니다. Kotlin으로 구현하며 기기 전체의 기본 DNS 요청을 처리합니다.

[검토용 APK와 변경 사항](https://github.com/Jang1117/AdShield/releases/tag/v0.2.1)

**현재 설치 검증 제한:** Android 16 에뮬레이터의 Google Play Protect가 공식 0.2.1 APK를 “Harmful app blocked”로 분류했습니다. AdShield의 VPN을 끈 일반 연결에서도 같은 결과였습니다. 자동 다운로드·알림·APK 해시/버전/서명 검증·Android 설치 승인 화면 진입까지 확인했으며, 실제 설치 완료와 설정 보존은 확인하지 못했습니다. 원인을 특정하지 못했으므로 검토용 사전 릴리스로 표시하고 자동 업데이트 대상에서 제외했습니다. [Google 공식 분류 재검토 안내](https://developers.google.com/android/play-protect/warning-dev-guidance)를 통해 검토가 필요합니다.

[정확한 배포 APK 해시·서명과 검증 결과](diagnostics/play-protect-v0.2.1/report.json), 차단 화면 및 제출하지 않은 재검토 요청 초안을 `diagnostics/play-protect-v0.2.1/`에 보관했습니다. Google 또는 VirusTotal에 재검토 자료를 제출하지 않았습니다.

## 사용

공식 릴리스의 `AdShield-v버전.apk`를 설치하고 **차단 켜기**를 누른 뒤 Android VPN 연결을 승인하세요. 다른 VPN과는 동시에 사용할 수 없습니다. Android의 **VPN 없는 연결 차단**은 꺼 두세요. DNS만 VPN을 거치므로 해당 설정을 켜면 일반 인터넷 연결이 차단됩니다.

- **보상형 광고 · 잠시 허용**: 1분·3분·5분 동안 기기 전체의 도메인 차단을 해제합니다. VPN과 DNS 암호화는 유지됩니다. 시간이 지나면 자동으로 차단하며 **지금 차단 재개**로 즉시 복귀할 수도 있습니다. 알림에도 1분 허용/재개 버튼이 있습니다. 게임에서 광고를 다시 요청해야 할 수 있고 보상 지급은 게임이 결정합니다.
- **암호화 DNS**: 허용된 조회를 Cloudflare DNS over HTTPS로 보냅니다. TLS 인증서와 호스트 이름을 검증하며 실패해도 평문 DNS로 전환하지 않습니다.
- **필터**: StevenBlack/hosts의 광고·추적 기본 목록을 매일 HTTPS로 갱신합니다. 수동 갱신도 가능하며 실패 시 이전 목록을 유지합니다. 기본 시작 목록은 오프라인에서도 적용됩니다.
- **차단/허용 목록**: 한 줄에 도메인 하나를 입력합니다. 하위 도메인에도 적용되며 허용 목록이 우선합니다. 실행 중 변경할 수 있습니다.
- **앱 업데이트**: 12시간 주기로 GitHub 최신 정식 릴리스를 확인합니다. 자동 다운로드는 Android가 무제한으로 분류한 네트워크에서만 진행합니다. 종량제로 설정된 Wi-Fi는 제외되며 무제한 모바일 연결은 포함될 수 있습니다. 수동 다운로드는 현재 연결을 사용합니다.
- **설치**: 알림 또는 앱 업데이트 화면에서 설치를 선택하세요. 필요한 경우 Android의 **이 출처 허용**과 설치 승인을 받습니다. 앱 ID, 높은 versionCode, 버전 이름, SHA-256, 기존 앱과 같은 서명을 확인한 APK만 설치 화면에 전달합니다. 무인 설치는 하지 않습니다. 알림 권한을 거부해도 앱 안에서 확인할 수 있습니다.

처음 실행하면 필터와 업데이트 확인을 예약합니다. 자동 작업은 Android 절전·네트워크 정책에 따라 늦어질 수 있습니다. 자동 동작을 기능별로 끌 수 있으며 최근 성공 시각과 오류 상태를 확인할 수 있습니다.

**0.1.0 개발용 APK에서 최초 전환:** 배포용 키로 서명을 시작했으므로 기존 개발용 앱을 삭제한 후 공식 APK를 설치해야 합니다. 이때 기존 설정이 삭제됩니다. 이후 공식 릴리스 간에는 같은 서명으로 설정을 유지하며 업데이트합니다. 앱 교체 중 VPN이 종료될 수 있으므로 업데이트 후 다시 켜 주세요.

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
- `ShieldState`: 조회마다 경과 시간 기준으로 해제 기한을 확인하므로 화면 꺼짐이나 지연된 UI 타이머와 관계없이 만료 후 차단합니다. 재시작과 VPN 중지는 해제 상태를 초기화합니다.
- `FilterRepository`: 크기·항목 수 제한, 검증 후 원자적 파일 교체, 이전 필터 유지, 사용자 예외 병합을 담당합니다. 출처 주석을 포함한 원본을 기기에 보관합니다.
- `Maintenance`: WorkManager 네트워크 제약과 재시도로 백그라운드 작업을 수행합니다. APK 다운로드 중 제약 해제·작업 취소를 감지합니다.
- `AppUpdates`, `AppRelease`: 고정 GitHub 릴리스, 비공개 저장, APK 검증, 제한된 FileProvider URI를 사용합니다. 설치 직전에 백그라운드에서 다시 검증합니다.

단위 테스트는 DNS·체크섬·EDNS·비정상 입력, 규칙 우선순위, hosts 파싱, 일시 해제 기한, 릴리스 메타데이터와 다운로드 상한을 확인합니다. Android 통합 테스트는 실제 DoH·해제 만료, 필터 다운로드, APK 해시·버전·서명 검사를 확인합니다. `scripts/smoke_test.py`는 폐기 가능한 에뮬레이터에서 실제 UI와 VPN의 차단·허용 편집 및 반복 연결을 검사합니다.

단위 테스트 14개, Android 16 에뮬레이터 통합 테스트 3개와 UI 검사를 통과했습니다. VPN이 실제 Wi-Fi 연결의 종량제 여부를 따르는지도 통합 테스트에서 확인합니다. Lint 오류는 없으며 의존성 새 버전 및 KTX 사용 제안 경고가 남아 있습니다. `scripts/update_smoke_test.py`는 같은 배포용 서명의 낮은 테스트 버전에서 실제 GitHub 업데이트 확인, 자동 다운로드, 알림, 시스템 설치 승인, 설정 보존을 확인합니다.

통합 테스트 픽스처는 `app/build/update-test-assets/`의 `valid-update.apk`와 `wrong-signer.apk`입니다. 현재 버전의 개발용/배포용 APK를 각각 복사한 뒤 `-PupgradeTestBase`로 코드 1의 개발용 설치본과 테스트 APK를 빌드하세요. **이 옵션의 APK는 배포하지 마세요.** VPN 권한을 한 번 승인해야 합니다. `ADSHIELD_BOOTSTRAP_ONLY=1`로 smoke 스크립트를 실행하면 권한 승인까지만 진행합니다. 테스트는 실제 외부 네트워크를 사용합니다.

## 한계와 개인정보

앱 자체 DoH/DoT, 다른 DNS 직접 조회, 직접 IP, 캐시된 주소는 우회할 수 있습니다. Android 비공개 DNS에 따라 기본 조회 경로가 달라질 수 있습니다. 같은 도메인의 광고를 구분하거나 HTML 요소를 숨기지는 않습니다. 보상형 광고를 자동 판별하는 기능은 없으며 사용자가 허용 시간을 정합니다.

클라이언트 TCP DNS, IPv6 DNS 패킷, 단편 재조립, 압축 질문은 미지원입니다. 응답은 EDNS 한도(기본 512바이트)와 MTU 안으로 제한하고 초과 시 SERVFAIL을 반환합니다. AAAA 조회는 IPv4 UDP로 받을 수 있습니다. 사설 도메인, 캡티브 포털, 공용 DoH 차단망, 실기기 절전·네트워크 전환은 추가 검증이 필요합니다.

방문 도메인 기록과 웹 콘텐츠는 저장하지 않으며 통계는 메모리에만 보관합니다. 허용된 DNS는 Cloudflare, 필터·릴리스 요청은 GitHub에 전달됩니다. 일반 인터넷 IP를 숨기거나 통신을 암호화하는 VPN은 아닙니다. IPv4 부트스트랩을 사용하므로 IPv6 전용망은 별도 대응이 필요합니다.

[오픈소스 고지](THIRD_PARTY_NOTICES.md) · [Android VPN](https://developer.android.com/develop/connectivity/vpn) · [Cloudflare DoH](https://developers.cloudflare.com/1.1.1.1/encryption/dns-over-https/make-api-requests/dns-wireformat/) · [WorkManager](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work)
