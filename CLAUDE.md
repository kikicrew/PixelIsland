# Camera Island (저장소 이름: PixelIsland)

Pixel 8 Pro(Android 17)에서 카메라 펀치홀 주변에 아이폰 다이나믹 아일랜드 같은 섬을 띄우는 개인용 앱.
나중에 Play 스토어에 올릴 계획. 사용자와는 한국어로 대화한다.

## 구조 (app/src/main/java/com/my/island)
- `NotiListener.kt` — NotificationListenerService. 앱의 중심.
  섬(OverlayIsland)을 만들고, 고른 앱 알림 → 알림 카드, MediaSession → 음악 섬,
  진행 중 알림(타이머·다운로드·내비·통화) → 작은 섬, 무음·이어폰·잠금해제·화면 켜짐/꺼짐 이벤트를 처리.
  별도 상주 서비스 없이 리스너가 살아 있는 동안 섬도 유지됨.
- `OverlayIsland.kt` — TYPE_APPLICATION_OVERLAY 창. 상태: IDLE(카메라 링) / COMPACT(음악·작업) / EXPANDED(펼친 음악·작업) / ALERT(알림 카드) / EVENT(무음·이어폰 등).
  창 크기는 전환 전에 한 번 키우고 애니메이션은 창 안 card 뷰에서 처리(끊김 방지).
  가로·세로 다른 스프링(젤리), 흐림 전환, 누름 효과, 제스처(탭·길게·아래로 당기기·위로 밀기·좌우 밀기),
  두 번째 항목은 떨어진 작은 원(Bubble, 별도 창). 음악 섬은 좌우 비대칭(왼쪽 제목, 오른쪽 파형)으로 상태바 아이콘을 피함.
- `Models.kt` — IslandInfo(알림), EventInfo, MediaState, ActivityState
- `Prefs.kt` — SharedPreferences 설정 전부
- `MainActivity.kt` — 픽셀 설정 앱 스타일의 설정 화면(코드로 뷰 생성, Material You 시스템 색, 다크 모드)
- `PixelStyle.kt` — Google Sans 글꼴, 시스템 강조색
- `WaveView.kt`, `RingView.kt`, `GlyphViews.kt`(배터리·자물쇠) — 직접 그리는 작은 뷰
- androidx 의존성 없음 (프레임워크 API만 사용)
- 화면 글자는 전부 `res/values*/strings.xml` (기본 영어, ko·ja·zh). 글자를 추가하면 4개 파일 모두에 넣을 것
- 상태바 창이 화면 위쪽(Pixel 8 Pro에서 151px)의 터치를 먼저 가져가서 작은 섬은 직접 눌리지 않음
  → COMPACT·EVENT일 때 섬 창을 상태바 아래로 24dp 투명하게 늘려 그 부분으로 조작 (`touchReach`)
- Android 17 시계 타이머는 MetricStyle이라 남은 시간이 `android.metrics`에만 있음 (`readMetric`)

## 빌드·설치
- AGP 8.10.1, Kotlin 2.0.21, compileSdk/targetSdk 36, minSdk 30. Gradle wrapper가 없음.
- 빌드는 로컬에서 하지 않음 (사용자 선호, 그리고 경로에 한글이 있어 AGP가 거부함).
  커밋 → push → Actions 빌드 → `gh release download build-N -p PixelIsland.apk` → adb 설치.
- 서명 키는 저장소에 없음. GitHub Secrets(`RELEASE_*`)에 있고 Actions가 release APK를 서명 (덮어 설치 가능). 키 파일을 커밋하지 말 것.
- 설치: `adb install -r PixelIsland.apk`
- GitHub Actions(`.github/workflows/build.yml`)가 push마다 APK를 빌드해 Releases(build-N)에 올리고, 릴리스 AAB도 만든다.
- 알림 접근 권한 때문에 브라우저로 받은 APK는 Play 프로텍트가 막는다 → adb로 설치해야 함.

## 확인 방법 (폰이 USB로 연결돼 있을 때)
- 화면 캡처: `adb exec-out screencap -p > screen.png`
- 로그: `adb logcat --pid=$(adb shell pidof com.my.island)`
- 테스트: 설정 화면의 "섬 바로 띄워보기", "테스트 알림 보내기"
- 고칠 때마다 실제 화면을 캡처해서 섬이 카메라 중심에 맞는지, 상태바 시계·아이콘을 가리지 않는지 확인할 것.

## 사용자가 중요하게 여기는 것
- 섬은 카메라 크기에 맞게. 임의로 크게 만들지 말 것 (크기는 설정에서 조절).
- 구글 픽셀(Material You) 느낌, 원래 있던 기능처럼 자연스럽게.
- 보안 설정은 최소한으로 건드림.

## 다음 할 일
1. 처음 설치 안내 화면 (권한 → 앱 고르기 → 테스트를 단계별로)
2. 빠른 설정 타일 (알림창 빠른 설정에서 섬 켜기/끄기)
3. 실제 폰에서 전체 기능 점검 (지금까지 실기기 검증이 거의 없음)

## Play 출시 관련
`PLAY_STORE.md`, `PRIVACY.md` 참고. 패키지 이름(`com.my.island`)은 출시 직전에 사용자가 정하기로 함.
