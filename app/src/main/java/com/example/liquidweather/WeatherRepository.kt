package com.example.liquidweather

import android.content.Context
import java.time.LocalDate

/**
 * 날씨 데이터 저장소.
 *
 * 지금은 시안(mini-apps/liquid-weather-widget/index.html)과 똑같은 샘플 데이터를 즉시 돌려주기 때문에
 * 앱을 설치하자마자 위젯과 확장 화면을 그대로 확인할 수 있습니다.
 *
 * 실제 API 연동으로 바꾸는 방법
 * ---------------------------------------------------------------
 * 1) [USE_LIVE_DATA] 를 true 로 바꿉니다.
 * 2) [OpenMeteoWeatherSource] 가 Open-Meteo(무료, API 키 불필요)로 현재/시간대별/주간 예보를 받아옵니다.
 *    - 기상청 단기예보로 바꾸려면 같은 [WeatherDataSource] 인터페이스를 구현한 클래스를 만들어 끼우면 됩니다.
 *      (공공데이터포털 1360000/VilageFcstInfoService_2f0/getVilageFcst, nx/ny 격자 좌표 필요)
 * 3) 대기질은 [AirKoreaSource] 에 공공데이터포털 서비스키를 넣으면 AirKorea 실측값을 씁니다.
 *    키가 없으면 샘플 대기질 값을 그대로 사용합니다.
 * 4) 네트워크 권한(INTERNET)은 AndroidManifest.xml 에 이미 선언되어 있습니다.
 */
object WeatherRepository {

    /** true 로 바꾸면 실제 API(Open-Meteo)를 시도하고, 실패하면 샘플 데이터로 되돌아갑니다. */
    const val USE_LIVE_DATA = false

    val cities: List<WeatherCity> = listOf(
        WeatherCity(
            key = "daegu",
            displayName = "대구 달서구",
            latitude = 35.8269,
            longitude = 128.5146,
            airQualityStation = "진천동 측정소",
        ),
        WeatherCity(
            key = "dongtan",
            displayName = "화성 동탄",
            latitude = 37.2000,
            longitude = 127.0700,
            airQualityStation = "오산동 측정소",
        ),
    )

    fun city(key: String): WeatherCity = cities.firstOrNull { it.key == key } ?: cities.first()

    /**
     * 위젯(Glance)에서 호출하는 진입점. 코루틴 안에서 안전하게 부를 수 있습니다.
     */
    suspend fun snapshot(
        context: Context? = null,
        cityKey: String = WeatherPreferences.cityKey(context),
    ): WeatherSnapshot {
        val city = city(cityKey)
        if (USE_LIVE_DATA) {
            OpenMeteoWeatherSource.fetch(city)?.let { live -> return live }
        }
        return sampleSnapshot(city.key)
    }

    /**
     * 오버레이 화면이 즉시 그릴 때 쓰는 동기 샘플 데이터.
     * (실시간 데이터를 쓰려면 오버레이에서도 [snapshot] 을 produceState 로 감싸면 됩니다.)
     */
    fun sampleSnapshot(cityKey: String): WeatherSnapshot = when (cityKey) {
        "dongtan" -> dongtanSample()
        else -> daeguSample()
    }

    // ---------------------------------------------------------------
    // 샘플 데이터 (시안 index.html 의 WEATHER_DATA 와 동일)
    // ---------------------------------------------------------------

    private fun daeguSample(): WeatherSnapshot {
        val city = city("daegu")
        return WeatherSnapshot(
            city = city,
            current = CurrentWeather(
                temperature = 9,
                feelsLike = 9,
                high = 13,
                low = 5,
                condition = "흐림 · 11시 비",
                humidityPercent = 72,
                rainProbabilityPercent = 98,
                kind = WeatherKind.RAIN,
            ),
            airQuality = AirQuality(pm10 = 50, pm25 = 34, stationName = city.airQualityStation),
            hourly = listOf(
                HourlyForecast("지금", 9, 0, WeatherKind.CLOUDY, isNow = true),
                HourlyForecast("11시", 9, 98, WeatherKind.RAIN),
                HourlyForecast("12시", 9, 78, WeatherKind.RAIN),
                HourlyForecast("13시", 8, 88, WeatherKind.RAIN),
                HourlyForecast("15시", 9, 88, WeatherKind.RAIN),
                HourlyForecast("18시", 10, 86, WeatherKind.RAIN),
                HourlyForecast("21시", 13, 72, WeatherKind.DRIZZLE),
                HourlyForecast("00시", 13, 74, WeatherKind.RAIN),
            ),
            daily = listOf(
                DailyForecast("오늘", LocalDate.now(), 5, 13, 100, WeatherKind.RAIN),
                DailyForecast("일", LocalDate.now().plusDays(1), 12, 14, 99, WeatherKind.HEAVY_RAIN),
                DailyForecast("월", LocalDate.now().plusDays(2), 12, 15, 94, WeatherKind.RAIN),
                DailyForecast("화", LocalDate.now().plusDays(3), 10, 13, 91, WeatherKind.RAIN),
                DailyForecast("수", LocalDate.now().plusDays(4), 8, 10, 88, WeatherKind.RAIN),
                DailyForecast("목", LocalDate.now().plusDays(5), 7, 10, 84, WeatherKind.DRIZZLE),
                DailyForecast("금", LocalDate.now().plusDays(6), 7, 11, 68, WeatherKind.DRIZZLE),
            ),
            updatedLabel = "방금 전 업데이트",
        )
    }

    private fun dongtanSample(): WeatherSnapshot {
        val city = city("dongtan")
        return WeatherSnapshot(
            city = city,
            current = CurrentWeather(
                temperature = 7,
                feelsLike = 3,
                high = 11,
                low = 3,
                condition = "비 · 체감 3°",
                humidityPercent = 82,
                rainProbabilityPercent = 94,
                kind = WeatherKind.HEAVY_RAIN,
            ),
            airQuality = AirQuality(pm10 = 40, pm25 = 28, stationName = city.airQualityStation),
            hourly = listOf(
                HourlyForecast("지금", 7, 78, WeatherKind.RAIN, isNow = true),
                HourlyForecast("12시", 7, 91, WeatherKind.RAIN),
                HourlyForecast("13시", 7, 91, WeatherKind.HEAVY_RAIN),
                HourlyForecast("15시", 9, 93, WeatherKind.HEAVY_RAIN),
                HourlyForecast("17시", 10, 88, WeatherKind.RAIN),
                HourlyForecast("20시", 10, 84, WeatherKind.RAIN),
                HourlyForecast("23시", 11, 77, WeatherKind.RAIN),
                HourlyForecast("03시", 10, 36, WeatherKind.CLOUDY),
            ),
            daily = listOf(
                DailyForecast("오늘", LocalDate.now(), 3, 11, 100, WeatherKind.HEAVY_RAIN),
                DailyForecast("일", LocalDate.now().plusDays(1), 10, 13, 96, WeatherKind.RAIN),
                DailyForecast("월", LocalDate.now().plusDays(2), 10, 12, 95, WeatherKind.RAIN),
                DailyForecast("화", LocalDate.now().plusDays(3), 8, 11, 94, WeatherKind.RAIN),
                DailyForecast("수", LocalDate.now().plusDays(4), 5, 8, 92, WeatherKind.RAIN),
                DailyForecast("목", LocalDate.now().plusDays(5), 4, 8, 88, WeatherKind.DRIZZLE),
                DailyForecast("금", LocalDate.now().plusDays(6), 4, 10, 72, WeatherKind.DRIZZLE),
            ),
            updatedLabel = "방금 전 업데이트",
        )
    }
}
