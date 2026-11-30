뉴토끼(newtoki) 추적기 및 도박 배너 목적지 도메인을 기본 차단 목록에 추가했습니다.

- 방문·클릭 추적 호스트 `whoas.xyz` 차단
- 배너 클릭 목적지 도박 도메인 26개(`tokki.casino`, `ptt-111.com`, `danf-0010.com` 등) 차단
- 웹툰 썸네일과 공용으로 쓰이는 배너 이미지 서버(`apitk.peertrk.com`, `toki.peertrk.com`)는 정상 서빙 유지를 위해 허용 유지
- DNS 차단 한계(배너와 썸네일이 같은 호스트 공유) 설명 및 브라우저 확장(uBlock Origin) 요소 숨김 규칙 가이드 추가
- README에 사이트 자체 서버 배너의 DNS 차단 한계 문구 명시

단위 테스트 16개, 빌드와 Lint를 통과했습니다. 추가 Android 통합 테스트는 빌드만 확인했습니다.

**AdShield-v0.2.3.apk**는 기존 공식 0.2.2와 같은 서명의 업데이트입니다. 업데이트 후 차단을 다시 켜고 Chrome을 완전히 종료한 뒤 사이트를 다시 열어 주세요.

**검토용 사전 릴리스:** 이전 0.2.1 APK는 Android 16 에뮬레이터의 Google Play Protect에 의해 설치 차단된 기록이 있습니다. 원인을 특정하지 못했으므로 검토용 사전 릴리스로 배포합니다.

[배너 차단 개선 가이드](https://github.com/Jang1117/AdShield/blob/main/docs/newtoki-banner-guide.md)
