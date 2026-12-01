보상형 광고 "잠시 허용" 기능을 개선하고, 차단 재개 후 광고가 지속되는 캐시 현상을 완화했습니다.

- 잠시 허용 중 전달되는 DNS 응답의 TTL을 최대 5초로 제한(`DnsPacket.capTtl`)하여 재개 후 광고 도메인 캐시 만료 유도
- 알림에 "5분 허용" 버튼 추가 (기존 1분 허용과 함께 제공)
- 화면 일시 허용 메뉴의 기본 권장 선택지를 "3분 허용 (권장)"으로 보완
- 차단 재개 직후 앱 화면과 알림에 잔존 주소 만료 안내 표시
- 알림 action PendingIntent requestCode 충돌 방지

단위 테스트 24개, 빌드와 Lint를 통과했습니다.

**AdShield-v0.2.5.apk**는 기존 공식 릴리스와 같은 서명의 업데이트입니다.

**검토용 사전 릴리스:** 이전 0.2.1 APK는 Android 16 에뮬레이터의 Google Play Protect에 의해 설치 차단된 기록이 있습니다. 원인을 특정하지 못했으므로 검토용 사전 릴리스로 배포합니다.

[보상형 광고 잠시 허용 개선 가이드](https://github.com/Jang1117/AdShield/blob/main/docs/rewarded-ad-pause-guide.md)
