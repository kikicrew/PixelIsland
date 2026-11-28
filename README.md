# Pixel Island

Pixel(Android 16 이상)에서 아이폰 다이나믹 아일랜드와 Live Activity를 흉내 내는 개인용 앱이에요.
**특수 권한이나 보안 설정은 건드리지 않고**, 일반 알림 권한만 씁니다.

## 두 가지 표시 방식
| | 앱 안 섬 (`InAppIsland.kt`) | 상태바 Live Update (`LiveUpdate.kt`) |
|---|---|---|
| 어디에 보이나 | 내 앱이 켜져 있을 때 카메라 주변 | 다른 앱을 쓰는 중에도 상태바 칩, 잠금화면, 알림창 맨 위 |
| 모양 | 아이폰처럼 검은 섬이 늘어나고 펼쳐짐 | Android 시스템 모양 (모양을 직접 바꿀 수 없음) |
| 권한 | 없음 | 알림 권한 |

## 설치
Releases에서 `PixelIsland.apk`를 받아 설치하세요. 앱을 열고 **알림 권한 허용**을 누른 뒤 버튼으로 테스트하면 됩니다.

## 내 다른 앱과 연결하기
`app/src/main/java/com/my/island/`에 있는 두 파일을 내 앱에 복사하세요. 패키지 이름은 그 앱에 맞게 바꿉니다.

**다른 앱을 쓰는 중에도 보이게 (Live Update)**
매니페스트에 다음 두 권한을 추가하세요.
```xml
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.POST_PROMOTED_NOTIFICATIONS" />
```
```kotlin
LiveUpdate.update(this, "order-1", "치킨 배달 중", "기사님 이동 중", shortText = "8분", progress = 60)
LiveUpdate.update(this, "timer", "타이머", countdownTo = System.currentTimeMillis() + 300_000)
LiveUpdate.end(this, "order-1")
```

**내 앱 화면 안에서 섬 (InAppIsland)**
```kotlin
val island = InAppIsland(this).also { it.attach() }   // onCreate에서 setContentView 다음
island.show(IslandInfo("order-1", icon, "치킨 배달 중", "기사님 이동 중", trailing = "8분", progress = 60))
island.hide()
```

**내 앱 알림을 섬으로 (IslandNotifier)**
`IslandNotifier.kt`도 함께 복사하세요.
```kotlin
// Activity
override fun onResume() { super.onResume(); IslandNotifier.island = island }
override fun onPause()  { IslandNotifier.island = null; super.onPause() }

// 어디서든
IslandNotifier.notify(context, "결제 완료", "23,000원이 결제됐어요")
```
- 앱이 화면에 있을 때: 섬이 4초 동안 펼쳐졌다가 접혀요. 여러 개가 오면 차례로 보여줘요.
- 앱이 백그라운드일 때: 일반 알림과 함께, Android 16 이상에서는 상태바 칩이 6초 동안 보여요.
