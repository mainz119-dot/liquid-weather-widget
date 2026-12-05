package com.example.liquidweather

import androidx.annotation.DrawableRes
import java.time.LocalDate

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

/** 위젯이 보여 주는 지역. 위경도는 실제 API 연동 시 그대로 쓰입니다. */
data class WeatherCity(
    val key: String,
    val displayName: String,
    val latitude: Double,
    val longitude: Double,
    val airQualityStation: String,
)

data class CurrentWeather(
    val temperature: Int,
    val feelsLike: Int,
    val high: Int,
    val low: Int,
    /** 예: "흐림 · 11시 비" */
    val condition: String,
    val humidityPercent: Int,
    val rainProbabilityPercent: Int,
    val kind: WeatherKind,
)

data class AirQuality(
    val pm10: Int,
    val pm25: Int,
    val stationName: String,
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
    val updatedLabel: String,
)
