# 리퀴드 글라스 날씨 위젯 (Android · Kotlin · Jetpack Compose · Glance)

승인된 웹 시안(리퀴드 글라스 날씨 위젯 시안, `mini-apps/liquid-weather-widget/index.html`)의
디자인과 동작을 안드로이드 네이티브로 옮긴 프로젝트입니다.

| 홈 화면 위젯 (축소) | 탭 → 확장 (모핑) |
| --- | --- |
| 반투명 유리 배경 위에 **날씨 아이콘 + 현재 기온(9°)** 만 | 위젯이 있던 자리에서 유리 카드가 스프링으로 커지며 상세 화면 |

## 1. 빠르게 실행하기

```bash
# Android Studio 에서 열기
#   File > Open > android-liquid-weather-widget 폴더 선택
#   (Gradle 동기화 후 Run ▶)

# 또는 명령줄에서 APK 빌드 (JDK 17, Android SDK 35 필요)
./gradlew assembleDebug
# 결과물: app/build/outputs/apk/debug/app-debug.apk
```

설치 후:

1. 앱을 한 번 실행합니다(위젯 데이터 초기화).
2. 홈 화면 빈 곳을 길게 누르기 → **위젯** → **리퀴드 글라스 날씨** → 2×1 칸에 배치.
3. 위젯을 탭하면 오버레이가 위젯 위치에서 펼쳐집니다. 카드를 다시 탭하거나 뒤로 가면 접힙니다.
4. 앱 화면에서 지역(대구 달서구 / 화성 동탄)을 바꾸면 위젯이 다시 그려집니다.

> GitHub Actions 로 빌드하려면 `.github/workflows/build-apk.yml` 이 `main` 브랜치 push 시
> 자동 실행되고, `app-debug-apk` 아티팩트로 APK 를 내려받을 수 있습니다.
> (`ci/build-apk.yml` 은 같은 워크플로우의 사본입니다. Pickle GitHub App 토큰에는 `workflows`
> 권한이 없어서, 이 파일은 저장소 웹 화면에서 한 번 커밋해 두었습니다.)

## 2. 요구사항 → 구현 파일

| 요구사항 | 구현 |
| --- | --- |
| 축소 위젯: 아이콘 + 기온만, 크기에 딱 맞춰 | `WeatherGlanceWidget.kt` (`SizeMode.Exact` + `LocalSize` 로 아이콘/글자 크기 계산) |
| 리퀴드 글라스 배경 (26dp 라운드, 반투명 그라데이션 + 스펙큘러 테두리) | `res/drawable/widget_glass_bg.xml` (그라데이션 + 상단 하이라이트 + 1dp 테두리 3겹) |
| 위젯 탭 → 오버레이 + 시스템 전환 애니메이션 제거 | `WeatherGlanceWidget.kt` 의 `actionStartActivity(intent)`, `themes.xml` 의 `Animation.LiquidWeather.None`, `WeatherOverlayActivity.applyNoTransition()` |
| 위젯 `sourceBounds` 에서 스프링 모핑 시작 | `WeatherOverlayActivity` 가 `intent.sourceBounds` 를 읽어 `WeatherOverlayScreen(sourceBoundsPx = …)` 로 전달. 화면 쪽에서 Compose 루트의 실제 화면 좌표를 빼 로컬 좌표로 변환하고, 없거나 빈 값이면 이동 없이 제자리에서 0.86배 축소 + 페이드 아웃 |
| 투명 액티비티 + 실제 배경 블러 (API 31+) | `Theme.LiquidWeather.Overlay` (`windowIsTranslucent`, 투명 `windowBackground`) + `window.setBackgroundBlurRadius()` / `FLAG_BLUR_BEHIND` |
| `spring(dampingRatio = 0.78f, stiffness = 320f)` 모핑 | `WeatherOverlayScreen.kt` (`Animatable` + `spring(...)`) |
| 상세: 상단 아이콘/기온 + 지역·상태·최고최저 | `WeatherOverlayScreen.kt` → `WeatherCardContent` |
| 체감·습도·강수 3칸 글라스 카드 | `MetricCell` / `GlassSubCard` |
| 미세먼지 PM10/PM2.5 수치·등급·게이지 | `AirQualityCell` (`AirGrade` 로 등급/색 계산) |
| 시간대별 예보 (LazyRow) | `HourlyStrip` (탭을 소비해 카드가 접히지 않음) |
| 주간 날씨 (요일·아이콘·강수확률·온도 범위 바) | `DailyList` / `DayRow` (`BoxWithConstraints` 로 범위 바 계산) |
| 다시 탭/뒤로가기 → 축소 후 `finish()` | `close()` + `BackHandler` + `finishWithoutTransition()` |
| 샘플 데이터 즉시 동작 + 실시간 API 구조 분리 | `WeatherRepository.kt`, `WeatherModels.kt`, `OpenMeteoWeatherSource.kt` |

## 3. 파일 구조

```
android-liquid-weather-widget/
├─ settings.gradle.kts · build.gradle.kts · gradle.properties
├─ gradlew · gradlew.bat · gradle/wrapper/
├─ .github/workflows/build-apk.yml   (GitHub Actions: assembleDebug → APK 아티팩트)
├─ ci/build-apk.yml                  (워크플로우 사본)
└─ app/
   ├─ build.gradle.kts            (minSdk 26, targetSdk 35, Compose + Glance 1.1.1)
   ├─ proguard-rules.pro
   └─ src/main/
      ├─ AndroidManifest.xml
      ├─ java/com/example/liquidweather/
      │  ├─ MainActivity.kt               앱 안내 화면 · 지역 선택 · 위젯 새로고침
      │  ├─ WeatherGlanceWidget.kt        GlanceAppWidget + GlanceAppWidgetReceiver
      │  ├─ WeatherOverlayActivity.kt     투명 오버레이 · 블러 · 전환 애니메이션 제거
      │  ├─ WeatherModels.kt              WeatherKind / AirGrade / 데이터 모델
      │  ├─ WeatherRepository.kt          샘플 데이터 + USE_LIVE_DATA 스위치
      │  ├─ WeatherPreferences.kt         선택 지역 저장
      │  ├─ OpenMeteoWeatherSource.kt     Open-Meteo / AirKorea 연동 지점
      │  └─ ui/
      │     ├─ WeatherOverlayScreen.kt    모핑 + 상세 카드 UI (Compose)
      │     └─ Theme.kt
      └─ res/
         ├─ drawable/widget_glass_bg.xml, ic_weather_*.xml, ic_launcher_foreground.xml
         ├─ layout/widget_preview.xml
         ├─ mipmap-anydpi-v26/ic_launcher*.xml
         ├─ values/{strings,colors,themes}.xml
         └─ xml/weather_widget_info.xml
```

패키지명은 모두 `com.example.liquidweather` 로 통일되어 있습니다.

## 4. 실제 날씨 API 연동

`WeatherRepository.USE_LIVE_DATA = true` 로 바꾸면 `OpenMeteoWeatherSource` 가
**Open-Meteo**(무료, 키 불필요)에서 현재/시간대별/주간 예보를 받아옵니다. 실패하면 샘플로 자동 대체됩니다.

- 기상청 단기예보: `WeatherDataSource` 인터페이스를 구현해 교체
  (`https://apis.data.go.kr/1360000/VilageFcstInfoService_2f0/getVilageFcst`, nx/ny 격자)
- 대기질: `AirKoreaSource.SERVICE_KEY` 에 공공데이터포털 키를 넣으면 AirKorea 실측 PM10/PM2.5 사용
  (키가 없으면 '보통' 플레이스홀더)

## 5. 업데이트 이력

- **1.1** — 위젯을 접을 때 원래 있던 자리로 정확히 돌아갑니다. 런처가 `sourceBounds` 를 주지
  않는 경우(삼성 One UI 등)에는 엉뚱한 곳으로 줄지 않고 그 자리에서 0.86배로 줄며 사라집니다.
  `versionCode 2` 로 올렸으니, 폰에서 앱 정보를 보면 새 빌드인지 확인할 수 있습니다.

## 6. 알려진 제약 (정직한 메모)

- **위젯 배경의 실시간 블러**: `RemoteViews` 는 backdrop blur 를 지원하지 않습니다.
  위젯은 반투명 그라데이션 + 하이라이트로 유리 질감을 내고, 실제 홈 화면 블러는
  오버레이 액티비티(API 31+)에서 `setBackgroundBlurRadius` 로 처리합니다.
- **`sourceBounds`**: 위젯 클릭 시 런처가 넣어 주는 화면 절대 좌표입니다. 삼성 One UI 처럼
  넣어 주지 않는 런처도 있어서, 그때는(null / 빈 Rect / 화면 밖 값) 카드를 엉뚱한 곳으로
  옮기지 않고 있던 자리에서 줄이며 닫습니다. 값이 있어도 도착 직전에 페이드 아웃해
  홈 화면 위젯과 겹쳐 '두 개'로 보이지 않습니다.
- 블러는 기기/런처가 크로스 윈도우 블러를 켠 경우에만 보입니다(아니면 스크림만).
- 폰트는 시스템 기본입니다. Pretendard 를 쓰려면 `res/font/` 에 추가하세요.
