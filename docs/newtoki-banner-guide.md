# Newtoki 배너 차단 개선 가이드

작성일: 2026-12-01
대상 페이지: `https://newtoki1.org/webtoon/__q/dG9vbj0lRUMlODQlQjElRUMlOUQlQjglRUMlOUIlQjklRUQlODglQjA` (성인웹툰 최신순)

## 요약

이 페이지의 광고는 외부 광고망이 아니라 **사이트가 직접 보여주는 도박 배너**입니다. 배너 이미지가 웹툰 썸네일과 같은 호스트에서 내려오기 때문에, DNS 차단만으로는 배너만 골라 막을 수 없습니다. 앱 안에서는 추적 호스트와 클릭 후 목적지만 줄일 수 있고, 배너 자체를 없애려면 화면 요소를 숨기는 규칙을 지원하는 브라우저가 필요합니다.

## 1. 측정 방법과 범위

- 모바일 크기(412×915)의 격리된 Chromium으로 위 페이지를 열고 나가는 요청의 호스트를 기록했습니다.
- 스크립트: `scripts/audit_site.cjs`와 같은 방식으로 만든 일회용 프로브입니다. 저장소에는 포함하지 않았습니다.
- 이 측정은 **Android 기기에서 AdShield VPN을 직접 거친 검사가 아닙니다.**
- 목록 페이지만 확인했습니다. 작품 상세·뷰어 페이지는 확인하지 않았습니다.

## 2. 측정 결과

### 2.1 광고의 정체

| 항목 | 내용 |
|---|---|
| 배너 수 | 화면 상단 약 26개(도박·토토), 텔레그램 안내 2개 |
| 배너 요소 | `section#main-banner-view` 안의 `button[data-banner-href]`, 페이지에서 28개 일치 |
| 배너 이미지 호스트 | `apitk.peertrk.com` (`/board_uploads/...`) |
| 클릭 동작 | `window.open(data-banner-href, "_blank")`으로 새 탭을 열고, `/api/banners/click`으로 클릭을 기록 |
| 외부 광고망 | 없음 (Google·네이버 광고 호스트 요청 0건) |
| 추적 호스트 | `whoas.xyz` (`/live/track.js`, `/collect`, `/beacon`) |
| 분석 | `www.googletagmanager.com`, `www.google-analytics.com` |

### 2.2 `apitk.peertrk.com`을 막았을 때

`apitk.peertrk.com`과 `whoas.xyz`를 함께 막고 비교했습니다.

| | 막기 전 | 막은 후 |
|---|---|---|
| 배너 이미지 로드 | 26/26 | 0/26 |
| 그 외 이미지 로드 | 127/152 | 70/152 |

배너는 사라졌지만 같은 호스트의 웹툰 썸네일(`/black/thumbs` 등)도 함께 사라졌습니다. 배너 자리에는 깨진 이미지와 대체 문구(도박 사이트 주소)가 그대로 남았습니다. 따라서 **이 호스트는 차단 목록에 넣지 않습니다.**

### 2.3 기존 필터와의 겹침

- StevenBlack 기본 목록, StevenBlack gambling 확장 목록: 배너 목적지 27개 중 0개 포함.
- StevenBlack, YousList, List-KR에서 `newtoki`, `peertrk`, `whoas`, `thema-home-banner`를 검색한 결과 0건.

### 2.4 배너 목적지 도메인 (2026-12-01 관측)

`tokki.casino`, `ptt-111.com`, `ez10x.com`, `dino-888.com`, `ess-1313.com`, `lucifer.bet`, `bitflex.live`, `cd-a913.com`, `ggr-7384.com`, `euro88dr.com`, `tg-dd.com`, `bit365.lol`, `dgg-0092.com`, `zz-gu.com`, `cha-714.com`, `zxc.bet`, `cba-111.com`, `dm-oo.com`, `shobu.casino`, `gd330904.com`, `hb-mb.com`, `smtb-0042.com`, `ht7824.com`, `zr329.com`, `lg-oo.com`, `danf-0010.com`

숫자가 섞인 도메인이 많아 자주 바뀔 가능성이 높습니다. 사이트 자체 주소도 `newtoki1`, `newtoki5` 등으로 바뀝니다.

## 3. 왜 DNS 차단으로는 안 되는가

1. 배너와 콘텐츠 이미지가 같은 호스트를 씁니다. DNS는 호스트 단위로만 막을 수 있어 둘을 구분하지 못합니다.
2. 배너 목적지 도메인은 사용자가 배너를 누를 때만 조회됩니다. 페이지를 여는 시점에는 DNS 조회가 없으므로, 목적지 차단은 노출을 줄이지 못하고 **클릭 후 접속만** 막습니다.
3. 빈 배너 자리(레이아웃)는 DNS로 숨길 수 없습니다. 이 한계는 README의 aagag.com 항목에도 이미 적혀 있습니다.

## 4. 앱 개선 항목

### 4.1 우선순위

| 순위 | 조치 | 효과 | 위험 |
|---|---|---|---|
| 1 | `whoas.xyz`를 `korean-domains.txt`에 추가 | 방문·클릭 추적 차단. 배너는 그대로 | 낮음. 함께 막은 테스트에서 페이지 정상 로드 |
| 2 | 배너 목적지 27개를 차단 목록에 추가 | 배너를 잘못 눌렀을 때 도박 사이트 접속 차단 | 낮음. 도박 전용 도메인 |
| 3 | 도박 도메인 갱신 소스를 `FilterRepository`에 추가 | 도메인 교체에 대응 | 소스 선정이 필요. StevenBlack gambling 확장은 이 사이트에 효과 없음(0/27) |
| 4 | README 한계 항목에 명시 | 사용자 기대 조정 | 없음 |

차단 목록에 넣지 않을 호스트: `apitk.peertrk.com`, `toki.peertrk.com` (콘텐츠와 사이트 동작에 필요).

### 4.2 `korean-domains.txt` 추가 예시

```text
# Reviewed on https://newtoki1.org/ (2026-12-01): visit/click tracker and banner destinations.
# apitk.peertrk.com and toki.peertrk.com stay allowed (they also serve content thumbnails).
whoas.xyz
tokki.casino
ptt-111.com
ez10x.com
dino-888.com
ess-1313.com
lucifer.bet
bitflex.live
cd-a913.com
ggr-7384.com
euro88dr.com
tg-dd.com
bit365.lol
dgg-0092.com
zz-gu.com
cha-714.com
zxc.bet
cba-111.com
dm-oo.com
shobu.casino
gd330904.com
hb-mb.com
smtb-0042.com
ht7824.com
zr329.com
lg-oo.com
danf-0010.com
```

반영할 때 확인할 것:

- `DomainRules.normalize`가 숫자와 하이픈이 섞인 도메인을 통과시키는지 (`DomainRulesTest`에 한 건 추가).
- 파일 맨 위의 설명 주석을 aagag 항목과 구분되게 갱신.
- `versionCode`와 `versionName`을 올리고 `RELEASE_NOTES.md`에 변경 내용을 적습니다.

### 4.3 README 한계 항목 문구 예시

> 사이트가 자기 서버에서 직접 보여주는 배너(예: 뉴토끼의 상단 배너)는 콘텐츠 이미지와 같은 호스트를 쓰기 때문에 DNS 차단으로 막을 수 없습니다. 호스트를 막으면 웹툰 표지도 함께 사라집니다. 이 경우 배너를 숨기려면 화면 요소 필터를 지원하는 브라우저 확장이 필요합니다.

### 4.4 검증 방법

1. 단위 테스트와 Lint를 실행합니다: `.\gradlew.bat testDebugUnitTest lintDebug`
2. `scripts/audit_site.cjs`로 같은 페이지를 다시 측정해, 목적지 호스트의 성공 응답과 `whoas.xyz` 요청이 줄었는지 비교합니다. 이 스크립트는 `aagag.com` 전용 주소가 박혀 있어 이 페이지에 쓰려면 주소와 선택자를 바꿔야 합니다.
3. 배너 이미지는 여전히 보이는 것이 정상입니다. 썸네일이 깨지면 규칙이 과하게 들어간 것입니다.

## 5. 배너를 실제로 숨기는 방법 (앱 밖)

화면 요소 숨김 규칙이 필요합니다. Android의 Chrome은 확장 프로그램을 지원하지 않습니다.

### Firefox for Android + uBlock Origin

uBlock Origin의 사용자 규칙에 아래를 추가합니다.

```text
##section#main-banner-view
##button[data-banner-href]
```

- 도메인을 지정하지 않은 이유는 사이트 주소가 계속 바뀌기 때문입니다.
- 두 선택자는 페이지에서 28개 요소와 일치하는 것을 확인했습니다.
- **실제 기기에서 규칙을 적용해 확인하지는 않았습니다.**

### 권하지 않는 방법

AdGuard처럼 기기 안에서 HTTPS를 해독해 요소를 숨기는 방식은 AdShield의 설계 범위(로컬 VPN + DNS)를 벗어나고, 보안 부담이 큽니다. 이 앱에 넣지 않는 것을 권합니다.

## 6. 한계

- 측정 시점은 2026-12-01이며 배너 목적지와 이미지 경로는 계속 바뀝니다.
- 일부 이미지(`toonkor.net`, `quicksharefiles.top` 계열)는 이 측정 환경에서 연결이 초기화되어 로드되지 않았습니다. 그래서 "그 외 이미지" 비교에는 원래부터 실패한 요청이 섞여 있습니다.
- 작품 상세·뷰어 페이지, 로그인 상태, 팝업 광고는 측정하지 않았습니다.
