# Glance 위젯은 리플렉션으로 Receiver/Composable 을 찾지 않으므로 별도 규칙이 필요하지 않습니다.
# 릴리스 빌드에서 난독화를 켤 경우 아래를 참고하세요.
-keep class com.example.liquidweather.** { *; }
