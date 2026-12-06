# 리퀴드 글라스 날씨 위젯 (Android · Kotlin · Jetpack Compose · Glance)

승인된 웹 시안(리퀴드 글라스 날씨 위젯 시안, `mini-apps/liquid-weather-widget/index.html`)의
디자인과 동작을 안드로이드 네이티브로 옮긴 프로젝트입니다.

| 홈 화면 위젯 (축소) | 탭 → 확장 (모핑) |
| --- | --- |
| 반투명 유리 배경 위에 **날씨 아이콘 + 현재 기온** 만 | 위젯이 있던 자리에서 유리 카드가 스프링으로 커지며 상세 화면 |

> **1.2.0 부터**: 대구/동탄 고정 더미 데이터를 없애고 **Open-Meteo 실시간 날씨**를 씁니다.
> 요일·시각은 **선택한 도시의 시간대** 기준으로 계산되고, **📍 현재 위치(GPS)** 와
> **전 세계 도시 검색**(한국어·영어)이 추가되었습니다. 위젯은 30분마다 자동 갱신됩니다.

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

1. 앱을 한 번 실행합니다(위젯 데이터 초기화 + 30분 갱신 예약).
2. 홈 화면 빈 곳을 길게 누르기 → **위젯** → **리퀴드 글라스 날씨** → 2×1 칸에 배치.
3. 위젯을 탭하면 오버레이가 위젯 위치에서 펼쳐집니다. 카드를 다시 탭하거나 뒤로 가면 접힙니다.
4. 앱에서 도시를 바꾸면 위젯이 즉시 그 도시로 다시 그려집니다.

## 2. 화면 사용법

- **현지 시각** — 카드 위쪽에 `현지 12월 7일 (월) 01:00` 처럼 그 도시 시간대의 날짜·시각을 보여 줍니다.
  요일(오늘/내일/월·화·수…)과 시간대별 예보도 모두 이 현지 시각을 기준으로 계산합니다.
- **📍 현재 위치** — 위치 권한을 허용하면 GPS/네트워크 위치의 날씨를 보여 줍니다.
  권한이 없으면 마지막으로 고른 도시(처음에는 화성 동탄)를 그대로 보여 주고, 버튼으로 다시 요청할 수 있습니다.
- **🔍 도시 검색** — `도쿄`, `뉴욕`, `파리`, `런던` 처럼 한국어로 검색하거나 `Dongtan`, `Seoul` 처럼 영어로도 됩니다.
  결과의 도시명·행정구역·국가를 탭하면 바로 선택·저장되고 위젯/오버레이가 그 도시로 갱신됩니다.
  - 한글 지명(`동탄`, `서울`, `부산`)은 Open-Meteo 에서 찾지 못할 때 로마자로 바꿔 한 번 더 찾고,
    기기 Geocoder 결과도 함께 모아 정확한 동네를 잡습니다.
- **최근 본 도시** — 최근에 고른 도시가 칩으로 남아 한 번에 전환됩니다(최대 6개).
- **확장 카드 안 버튼** — `↻ 새로고침`, `📍 도시 변경`(앱 열기).

## 3. 요구사항 → 구현 파일

| 요구사항 | 구현 |
| --- | --- |
| 실시간 현재/시간대별/주간 예보 | `OpenMeteoWeatherSource.kt` (`api.open-meteo.com/v1/forecast`, `timezone=auto`) |
| 실시간 대기질(PM10·PM2.5, 전 지구) | `OpenMeteoWeatherSource.kt` (`air-quality-api.open-meteo.com`) |
| 요일을 실제 요일로 (오늘/내일/월화수…) | `OpenMeteoWeatherSource.parseDaily()` — API `daily.time` 과 `current.time`(현지) 비교 |
| 마지막 업데이트 시각·현지 시각 표시 | `WeatherSnapshot.localTimeLabel` / `timezoneLabel` / `updatedLabel` |
| 네트워크 오류 시 직전 캐시 | `WeatherRepository` → `WeatherPreferences.cachedPayload` ("저장된 데이터 · 12:45 기준") |
| 현재 위치(GPS) | `DeviceLocation.kt` (`LocationManager` 마지막 위치 + 1회 요청, Geocoder 로 지명) |
| 전 세계 도시 검색 | `CitySearch.kt` (Open-Meteo Geocoding + 한글 로마자 폴백 + 기기 Geocoder) |
| 검색 결과 탭 → 즉시 선택·저장 | `MainActivity.selectCity()` → `WeatherPreferences.setSelectedCity()` → `updateAll()` |
| 오버레이 새로고침 / 도시 변경 버튼 | `WeatherOverlayScreen.kt` (`OverlayAction`), `WeatherOverlayActivity` |
| 위젯 30분 자동 갱신 | `WeatherRefreshWorker.kt` (WorkManager `PeriodicWorkRequest`, 30분) |
| 축소 위젯: 아이콘 + 기온만, 크기에 딱 맞춰 | `WeatherGlanceWidget.kt` (`SizeMode.Exact` + `LocalSize` 로 아이콘/글자 크기 계산) |
| 리퀴드 글라스 배경 (26dp 라운드, 반투명 그라데이션 + 스펙큘러 테두리) | `res/drawable/widget_glass_bg.xml` (그라데이션 + 상단 하이라이트 + 1dp 테두리 3겹) |
| 위젯 탭 → 오버레이 + 시스템 전환 애니메이션 제거 | `WeatherGlanceWidget.kt` 의 `actionStartActivity(intent)`, `themes.xml` 의 `Animation.LiquidWeather.None` |
| 위젯 `sourceBounds` 에서 스프링 모핑 시작 | `WeatherOverlayActivity` → `WeatherOverlayScreen(sourceBoundsPx = …)` (로컬 좌표 변환, 없으면 제자리 축소+페이드) |
| 투명 액티비티 + 실제 배경 블러 (API 31+) | `Theme.LiquidWeather.Overlay` + `window.setBackgroundBlurRadius()` / `FLAG_BLUR_BEHIND` |
| `spring(dampingRatio = 0.78f, stiffness = 320f)` 모핑 | `WeatherOverlayScreen.kt` (`Animatable` + `spring(...)`) |
| 상세: 상단 아이콘/기온 + 지역·상태·최고최저 | `WeatherOverlayScreen.kt` → `WeatherCardContent` |
| 체감·습도·강수 3칸 글라스 카드 | `MetricCell` / `GlassSubCard` |
| 미세먼지 PM10/PM2.5 수치·등급·게이지 | `AirQualityCell` (응답이 없으면 "정보 없음") |
| 시간대별 예보 (LazyRow) | `HourlyStrip` (탭을 소비해 카드가 접히지 않음) |
| 주간 날씨 (요일·아이콘·강수확률·온도 범위 바) | `DailyList` / `DayRow` |

## 4. 파일 구조

```
android-liquid-weather-widget/
├─ settings.gradle.kts · build.gradle.kts · gradle.properties
├─ gradlew · gradlew.bat · gradle/wrapper/
├─ .github/workflows/build-apk.yml   (GitHub Actions: assembleDebug → APK 아티팩트)
├─ ci/build-apk.yml                  (워크플로우 사본)
└─ app/
   ├─ build.gradle.kts            (minSdk 26, targetSdk 35, Compose + Glance 1.1.1 + WorkManager 2.9.1)
   ├─ proguard-rules.pro
   └─ src/main/
      ├─ AndroidManifest.xml       (INTERNET, ACCESS_COARSE/FINE_LOCATION, Application 등록)
      ├─ java/com/example/liquidweather/
      │  ├─ MainActivity.kt               앱 화면: 현재 날씨 카드 · 📍 현재 위치 · 🔍 도시 검색 · 최근 도시
      │  ├─ CitySearch.kt                 Open-Meteo Geocoding + 기기 Geocoder + 한글 로마자 변환
      │  ├─ DeviceLocation.kt             LocationManager 위치 + 역지오코딩(지명)
      │  ├─ WeatherGlanceWidget.kt        GlanceAppWidget + GlanceAppWidgetReceiver
      │  ├─ WeatherRefreshWorker.kt       WorkManager 30분 주기 갱신 + Application
      │  ├─ WeatherOverlayActivity.kt     투명 오버레이 · 블러 · 전환 애니메이션 제거
      │  ├─ WeatherModels.kt              WeatherKind / AirGrade / WeatherCity / WeatherSnapshot
      │  ├─ WeatherRepository.kt          실시간 → 캐시 → 예시 순서의 데이터 공급
      │  ├─ WeatherPreferences.kt         선택 도시·최근 도시·마지막 응답 저장
      │  ├─ OpenMeteoWeatherSource.kt     Open-Meteo 예보 + 대기질 연동·파싱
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

## 5. 날씨 API

무료·키 없이 동작합니다.

- 예보: `GET https://api.open-meteo.com/v1/forecast?latitude=..&longitude=..&current=..&hourly=..&daily=..&timezone=auto&forecast_days=7`
- 대기질: `GET https://air-quality-api.open-meteo.com/v1/air-quality?latitude=..&longitude=..&current=pm10,pm2_5&timezone=auto`
- 도시 검색: `GET https://geocoding-api.open-meteo.com/v1/search?name=..&count=10&language=ko`

`timezone=auto` 는 좌표에 맞는 시간대를 돌려주고, 앱은 응답의 `current.time`(현지 시각)과
`timezone`/`timezone_abbreviation` 을 그대로 씁니다. 그래서 뉴욕을 고르면 기기 시계와 상관없이
뉴욕 날짜·요일로 표시됩니다.

네트워크가 끊기면 마지막 응답 JSON 을 다시 파싱해 `저장된 데이터 · HH:mm 기준` 으로 보여 주고,
저장된 값도 없으면 현재 날짜로 만든 예시 값을 씁니다(더 이상 '토요일' 에 멈추지 않습니다).

기상청 단기예보로 바꾸려면 `WeatherDataSource` 인터페이스를 구현해 갈아 끼우면 됩니다
(`https://apis.data.go.kr/1360000/VilageFcstInfoService_2f0/getVilageFcst`, nx/ny 격자).

## 6. 업데이트 이력

- **1.2.0** — 실시간 날씨·대기질 연동, 도시 시간대 기준 요일/시각 표시, 📍 현재 위치(GPS),
  🔍 전 세계 도시 검색(한국어·영어·한글 로마자 폴백), 최근 도시 칩, 오버레이 새로고침/도시 변경 버튼,
  WorkManager 30분 자동 갱신, 네트워크 실패 시 직전 캐시 표시. `versionCode 3`.
- **1.1** — 위젯을 접을 때 원래 있던 자리로 정확히 돌아갑니다. 런처가 `sourceBounds` 를 주지
  않는 경우(삼성 One UI 등)에는 엉뚱한 곳으로 줄지 않고 그 자리에서 0.86배로 줄며 사라집니다.
  `versionCode 2`.
- **1.0** — 시안 이식: 컴팩트 위젯, 스프링 모핑 오버레이, 리퀴드 글라스 카드.

## 7. 알려진 제약 (정직한 메모)

- **위젯 배경의 실시간 블러**: `RemoteViews` 는 backdrop blur 를 지원하지 않습니다.
  위젯은 반투명 그라데이션 + 하이라이트로 유리 질감을 내고, 실제 홈 화면 블러는
  오버레이 액티비티(API 31+)에서 `setBackgroundBlurRadius` 로 처리합니다.
- **위젯 갱신 주기**: WorkManager 가 30분마다 갱신합니다. 배터리 절약을 위해 시스템이 실행 시각을
  몇 분 늦출 수 있어, 홈 화면 기온이 최대 30~40분 늦을 수 있습니다. 카드를 열면 즉시 새로 받습니다.
- **대기질**: Open-Meteo 의 전 지구 모델 값(CAMS)이라, 한국 환경부 '에어코리아' 측정소 값과
  숫자가 조금 다를 수 있습니다.
- **`sourceBounds`**: 위젯 클릭 시 런처가 넣어 주는 화면 절대 좌표입니다. 삼성 One UI 처럼
  넣어 주지 않는 런처도 있어서, 그때는(null / 빈 Rect / 화면 밖 값) 카드를 엉뚱한 곳으로
  옮기지 않고 있던 자리에서 줄이며 닫습니다. 값이 있어도 도착 직전에 페이드 아웃해
  홈 화면 위젯과 겹쳐 '두 개'로 보이지 않습니다.
- **위치 권한**: 거친 위치(COARSE)만 요청합니다. 도시 단위 날씨에는 충분하고, 거부해도 앱은 정상 동작합니다.
- 폰트는 시스템 기본입니다. Pretendard 를 쓰려면 `res/font/` 에 추가하세요.
