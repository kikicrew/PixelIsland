# Camera Island 릴리스 빌드 규칙
# 시스템이 이름으로 찾는 클래스(Activity, NotificationListenerService)는 매니페스트 덕분에 자동으로 보존됨.
# 리플렉션은 안드로이드 프레임워크 클래스에만 쓰므로 추가 규칙이 필요 없음.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
