# Pixel Island

Pixel 카메라 구멍 주변에 아이폰 다이나믹 아일랜드 같은 섬을 띄우는 개인용 앱입니다.
최소 Android 11, Pixel(Android 14~16)을 기준으로 만들었습니다.

## 어떤 APK를 받나요?
- **PixelIsland-lite.apk**: 폰 브라우저로 받아서 바로 설치할 수 있어요. 음악·알림 자동 감지가 빠지고, 내 앱 연결(Island.kt)과 테스트 기능은 그대로 있어요.
- **PixelIsland-full.apk**: 음악·알림 자동 감지가 들어 있어요. 알림 접근 권한 때문에 브라우저로 받으면 Play 프로텍트가 설치를 막으니, PC에서 `adb install PixelIsland-full.apk`로 설치하세요.

## 폰만으로 APK 받기 (GitHub Actions)
1. github.com 로그인 → 오른쪽 위 + → New repository → 이름 `PixelIsland`, **Private** 선택 → Create
2. 저장소에서 **Add file → Upload files** → `PixelIsland.zip`을 올리고 Commit
3. **Add file → Create new file** → 파일 이름에 `.github/workflows/build.yml` 입력
   → 이 zip 안의 `.github/workflows/build.yml` 내용을 그대로 붙여넣고 Commit
4. **Actions** 탭에서 빌드가 끝날 때까지 기다리기 (3~5분, 초록 체크 표시)
5. 저장소 첫 화면 → **Releases** → `PixelIsland.apk` 다운로드 → 설치
   (출처를 알 수 없는 앱 설치 허용 필요)

## PC가 있다면
Android Studio에서 이 폴더를 열고 ▶ Run을 누르면 됩니다.

## 설치 후 설정
앱을 열고 버튼 ①, ②, ③을 차례로 눌러 권한을 허용한 다음 **▶ 섬 켜기**를 누르세요.
- ② 알림 접근이 회색으로 막혀 있으면 ②-1 버튼을 누르세요. 앱 정보 화면 오른쪽 위 ⋮ → **제한된 설정 허용**을 누른 뒤 다시 ②를 누르면 됩니다.

## 동작
- 음악이나 영상이 재생 중이면 작은 섬에 앨범아트가 표시됩니다. 길게 누르면 펼쳐지고 이전/재생/다음 버튼이 나옵니다.
- 새 알림이 오면 4초 동안 펼쳐졌다가 다시 들어갑니다.
- 아이폰과 같게: 탭하면 해당 앱이 열리고, 길게 누르면 펼쳐집니다. 펼친 상태에서 탭하거나 위로 밀면 접힙니다.

## 내 앱과 연결하기
방법은 두 가지입니다.

**A. 코드 없이: 진행 중 알림**
진행률이 있는 ongoing 알림(`setProgress`)이나 Android 16의 `setRequestPromotedOngoing(true)` 알림을 올리면 섬에 자동으로 표시되고, 알림이 사라지면 섬에서도 사라집니다.
`setShortCriticalText("8분")`로 넣은 글자는 작은 섬 오른쪽에 나옵니다.

**B. 직접 호출: `client/Island.kt`**
이 파일을 내 앱에 복사하고, 매니페스트에 권한과 queries를 추가하세요(파일 맨 위 주석 참고).
```kotlin
Island.update(this, "order-1", "치킨 배달 중", "기사님 이동 중", trailing = "8분", progress = 60)
Island.end(this, "order-1")
Island.alert(this, "결제 완료", "23,000원")
```
표시 우선순위: 알림(4초) > 가장 최근 Live Activity > 재생 중인 음악
