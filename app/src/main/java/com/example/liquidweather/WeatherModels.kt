package com.example.liquidweather

import androidx.annotation.DrawableRes
import java.time.LocalDate
import java.util.Locale

/**
 * 날씨 상태(아이콘). 시안의 SVG 아이콘을 VectorDrawable 로 옮겨 두었습니다.
 * res/drawable/ic_weather_*.xml
 */
enum class WeatherKind(
    @DrawableRes val drawableRes: Int,
    val label: String,
) {
    SUN(R.drawable.ic_weather_sun, "맑음"),
    PARTLY_CLOUDY(R.drawable.ic_weather_partly_cloudy, "구름 조금"),
    CLOUDY(R.drawable.ic_weather_cloudy, "흐림"),
    DRIZZLE(R.drawable.ic_weather_drizzle, "약한 비"),
    RAIN(R.drawable.ic_weather_rain, "비"),
    HEAVY_RAIN(R.drawable.ic_weather_heavy_rain, "강한 비"),
    SNOW(R.drawable.ic_weather_snow, "눈"),
    THUNDER(R.drawable.ic_weather_thunder, "뇌우"),
}

/** 대기질 등급. 환경부 기준(PM10 / PM2.5)을 따릅니다. */
enum class AirGrade(val label: String) {
    GOOD("좋음"),
    MODERATE("보통"),
    BAD("나쁨"),
    VERY_BAD("매우 나쁨"),
    ;

    companion object {
        fun ofPm10(value: Int): AirGrade = when {
            value <= 30 -> GOOD
            value <= 80 -> MODERATE
            value <= 150 -> BAD
            else -> VERY_BAD
        }

        fun ofPm25(value: Int): AirGrade = when {
            value <= 15 -> GOOD
            value <= 35 -> MODERATE
            value <= 75 -> BAD
            else -> VERY_BAD
        }
    }
}

/**
 * 위젯이 보여 주는 지역.
 *
 * - [key] 는 저장/캐시 구분자입니다. 검색 도시는 위경도로, 현재 위치는 "current" 로 만듭니다.
 * - [timezone] 은 검색 결과가 알려 준 IANA 이름입니다. 실제 요청은 언제나 `timezone=auto` 로 보내고,
 *   응답에 실려 온 시간대를 다시 [WeatherCity.timezone] 에 채워 넣습니다.
 */
data class WeatherCity(
    val key: String,
    val displayName: String,
    val latitude: Double,
    val longitude: Double,
    val country: String? = null,
    val admin1: String? = null,
    val timezone: String = "",
    val isCurrentLocation: Boolean = false,
) {
    /** 카드에 함께 보여 줄 보조 설명: "도쿄 도 · 일본" */
    val subtitle: String?
        get() {
            val parts = listOfNotNull(admin1, country)
                .filter { it.isNotBlank() && it != displayName }
                .distinct()
            return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
        }

    companion object {
        fun keyOf(latitude: Double, longitude: Double): String =
            String.format(Locale.US, "%.3f,%.3f", latitude, longitude)

        fun place(
            name: String,
            latitude: Double,
            longitude: Double,
            country: String? = null,
            admin1: String? = null,
            timezone: String = "",
        ): WeatherCity = WeatherCity(
            key = keyOf(latitude, longitude),
            displayName = name,
            latitude = latitude,
            longitude = longitude,
            country = country,
            admin1 = admin1,
            timezone = timezone,
        )

        fun currentLocation(name: String, latitude: Double, longitude: Double): WeatherCity =
            WeatherCity(
                key = "current",
                displayName = name,
                latitude = latitude,
                longitude = longitude,
                isCurrentLocation = true,
            )
    }
}

data class CurrentWeather(
    val temperature: Int,
    val feelsLike: Int,
    val high: Int,
    val low: Int,
    /** 예: "흐림 · 강수 20%" */
    val condition: String,
    val humidityPercent: Int,
    val rainProbabilityPercent: Int,
    val kind: WeatherKind,
)

data class AirQuality(
    val pm10: Int,
    val pm25: Int,
    val stationName: String,
    /** API 응답이 없으면 false. 화면은 "—" 로 표시합니다. */
    val available: Boolean = true,
) {
    val pm10Grade: AirGrade get() = AirGrade.ofPm10(pm10)
    val pm25Grade: AirGrade get() = AirGrade.ofPm25(pm25)

    /** 게이지 바 채움 비율(0f~1f). 좋음/보통/나쁨/매우나쁨 구간이 골고루 보이도록 환산. */
    val pm10Fraction: Float get() = (pm10 / 150f).coerceIn(0f, 1f)
    val pm25Fraction: Float get() = (pm25 / 75f).coerceIn(0f, 1f)
}

data class HourlyForecast(
    val label: String,
    val temperature: Int,
    val rainProbability: Int,
    val kind: WeatherKind,
    val isNow: Boolean = false,
)

data class DailyForecast(
    val label: String,
    val date: LocalDate?,
    val low: Int,
    val high: Int,
    val rainProbability: Int,
    val kind: WeatherKind,
)

/** 위젯과 오버레이 화면이 함께 쓰는 한 벌의 날씨 데이터. */
data class WeatherSnapshot(
    val city: WeatherCity,
    val current: CurrentWeather,
    val airQuality: AirQuality,
    val hourly: List<HourlyForecast>,
    val daily: List<DailyForecast>,
    /** 선택한 도시의 현지 날짜·시각: "12월 7일 (월) 00:45" */
    val localTimeLabel: String,
    /** 선택한 도시의 시간대: "Asia/Seoul · GMT+9" */
    val timezoneLabel: String,
    /** 마지막 갱신 표시: "12:45 업데이트" 또는 "저장된 데이터 · 12:45 기준" */
    val updatedLabel: String,
    /** 네트워크 실패로 저장된 값을 보여 주는 중이면 true. */
    val fromCache: Boolean = false,
)
