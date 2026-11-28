# Play 스토어 출시 준비 메모

## 이미 해 둔 것
- Android 16(API 36) 대상 빌드. 새 앱은 API 36 이상이어야 제출할 수 있음
- 릴리스용 AAB 빌드 (코드·리소스 축소 R8 적용). Actions 결과물 `CameraIsland-aab`
- 알림 접근을 켜기 전에 무엇을 읽고 어떻게 쓰는지 알리는 안내창 (사용자 데이터 정책의 '눈에 띄는 공개')
- 인터넷 권한 없음, 광고·분석 SDK 없음
- 앱 이름에 다른 회사 상표(Pixel, Dynamic Island) 쓰지 않음 → "Camera Island"
- 개인정보처리방침 초안: `PRIVACY.md`

## 출시 전에 해야 할 것 (사용자가 정해야 하는 것)
1. **패키지 이름 정하기**: 지금은 `com.my.island`. Play에 한 번 올리면 바꿀 수 없음.
   추천 `io.github.kikicrew.island`. 바꾸면 폰에 깔린 앱은 지우고 새로 설치해야 함.
2. **업로드 서명 키 만들기**: 아래 명령으로 만들고, 파일과 비밀번호를 안전한 곳에 꼭 보관.
   ```
   keytool -genkeypair -v -keystore upload.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
   ```
   GitHub 저장소 → Settings → Secrets and variables → Actions 에 다음 4개를 등록하면 Actions가 서명된 AAB를 만듦
   - `RELEASE_KEYSTORE_BASE64` : `base64 -w0 upload.jks` 결과
   - `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`(= upload), `RELEASE_KEY_PASSWORD`
   Play 앱 서명(Play App Signing)을 켜면 실제 배포 서명은 Google이 관리함.
3. **개인정보처리방침 공개 URL**: 저장소가 비공개라 그대로는 링크를 쓸 수 없음.
   `PRIVACY.md` 내용을 공개 페이지(공개 저장소의 GitHub Pages, 노션 공개 페이지 등)에 올리고 연락처 이메일을 채워야 함.
4. **개발자 계정**: Play Console 가입(등록비 25달러, 신원 확인).
   2023년 11월 13일 이후 만든 개인 계정은 **테스터 12명 이상이 14일 연속 참여하는 비공개 테스트**를 거쳐야 프로덕션 신청 가능.

## Play Console 입력 참고
- **앱 카테고리**: 맞춤 설정(Personalization)
- **데이터 보안(Data safety)**: 데이터 수집 없음, 공유 없음
  (알림 내용은 기기 안에서만 처리하고 밖으로 보내지 않음 → 수집에 해당하지 않음)
- **광고 포함**: 아니요
- **타깃 연령**: 만 13세 이상 권장
- **권한 설명** (심사 질문이 오면)
  - 알림 접근(BIND_NOTIFICATION_LISTENER_SERVICE): 사용자가 고른 앱 알림과 재생 정보를 섬에 보여주는 핵심 기능
  - 다른 앱 위에 표시(SYSTEM_ALERT_WINDOW): 카메라 주변에 섬을 그리는 핵심 기능
  - 설치된 앱 목록: `QUERY_ALL_PACKAGES`를 쓰지 않고, 실행 가능한 앱만 `<queries>`로 조회

## 스토어 등록 문구 초안
- **짧은 설명(80자 이내)**: 카메라 주변에 알림·음악·타이머를 보여주는 섬
- **자세한 설명**:
  Camera Island는 화면 위쪽 카메라 주변에 작은 섬을 띄워, 고른 앱의 알림, 재생 중인 음악, 타이머와 다운로드 진행 상황을 보여줘요.
  - 고른 앱의 새 알림이 섬에서 펼쳐졌다 접혀요. 길게 누르면 전체 내용과 버튼이 나와요.
  - 음악을 들으면 앨범아트와 제목, 움직이는 파형이 보이고, 펼치면 재생 위치와 버튼이 나와요.
  - 타이머·다운로드·내비·통화를 작은 섬에 계속 보여줘요. 두 가지가 함께면 옆에 작은 원이 생겨요.
  - 충전, 무음·진동 전환, 이어폰 연결을 잠깐 알려줘요.
  - 섬 크기와 위치, 알림 카드 크기, 색 효과를 내 휴대폰에 맞게 바꿀 수 있어요.
  - 알림 내용은 휴대폰 안에서만 쓰고 어디에도 보내지 않아요. 인터넷 권한이 없어요.
- **스크린샷**: 실제 화면(음악 섬, 알림 카드, 설정 화면) 최소 2장. 다른 회사 로고·상표가 보이지 않게.
