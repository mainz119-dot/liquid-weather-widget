package com.example.liquidweather

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** 실제 날씨 API 를 끼워 넣기 위한 공통 인터페이스. */
interface WeatherDataSource {
    suspend fun fetch(city: WeatherCity): WeatherSnapshot?
}

/** 네트워크에서 받은 원본 응답. 저장해 두었다가 오프라인일 때 다시 파싱합니다. */
data class RawWeatherResponse(
    val forecast: String,
    val air: String?,
)

/**
 * Open-Meteo (https://open-meteo.com) 연동 구현.
 *
 * - `timezone=auto` 로 요청해, 응답에 실려 온 그 도시의 시간대·현지 시각을 그대로 씁니다.
 *   그래서 뉴욕을 고르면 뉴욕 시각 기준으로 "오늘/내일/요일"과 시간대별 예보가 맞춰집니다.
 * - 요일은 API 의 `daily.time` 날짜와 `current.time`(현지 시각)을 비교해 정합니다.
 *   기기 시계를 쓰지 않으므로 해외 도시에서도 하루가 어긋나지 않습니다.
 * - 대기질은 Open-Meteo Air Quality API(PM10 / PM2.5, 전 지구)에서 받습니다.
 */
object OpenMeteoWeatherSource : WeatherDataSource {

    private const val TAG = "OpenMeteoWeatherSource"
    private const val FORECAST_ENDPOINT = "https://api.open-meteo.com/v1/forecast"
    private const val AIR_ENDPOINT = "https://air-quality-api.open-meteo.com/v1/air-quality"

    override suspend fun fetch(city: WeatherCity): WeatherSnapshot? = withContext(Dispatchers.IO) {
        val raw = fetchRaw(city) ?: return@withContext null
        parse(
            city = city,
            forecastBody = raw.forecast,
            airBody = raw.air,
            savedAtMillis = System.currentTimeMillis(),
            fromCache = false,
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 네트워크
    // ─────────────────────────────────────────────────────────────────────────

    suspend fun fetchRaw(city: WeatherCity): RawWeatherResponse? = withContext(Dispatchers.IO) {
        val forecast = request(forecastUrl(city)) ?: return@withContext null
        val air = request(airUrl(city))
        RawWeatherResponse(forecast = forecast, air = air)
    }

    private fun forecastUrl(city: WeatherCity): String =
        "$FORECAST_ENDPOINT?latitude=${city.latitude}&longitude=${city.longitude}" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code" +
            "&hourly=temperature_2m,precipitation_probability,weather_code" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
            "&timezone=auto&forecast_days=7"

    private fun airUrl(city: WeatherCity): String =
        "$AIR_ENDPOINT?latitude=${city.latitude}&longitude=${city.longitude}" +
            "&current=pm10,pm2_5&timezone=auto"

    private fun request(urlText: String): String? {
        val connection = runCatching { (URL(urlText).openConnection() as HttpURLConnection) }
            .getOrNull() ?: return null
        return try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode !in 200..299) {
                Log.w(TAG, "응답 코드 ${connection.responseCode}")
                null
            } else {
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
        } catch (error: Exception) {
            Log.w(TAG, "요청 실패: $urlText", error)
            null
        } finally {
            connection.disconnect()
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 파싱
    // ─────────────────────────────────────────────────────────────────────────

    fun parse(
        city: WeatherCity,
        forecastBody: String,
        airBody: String?,
        savedAtMillis: Long,
        fromCache: Boolean,
    ): WeatherSnapshot? = runCatching {
        val root = JSONObject(forecastBody)
        val currentJson = root.optJSONObject("current") ?: return null
        val temperature = currentJson.optDouble("temperature_2m", Double.NaN)
        if (temperature.isNaN()) return null

        // 응답에 실린 그 도시의 현지 시각과 시간대.
        val localNow = parseDateTime(currentJson.optString("time"))
            ?: LocalDateTime.now()
        val today = localNow.toLocalDate()
        val zoneName = root.optString("timezone").ifBlank { city.timezone }
        val zoneAbbreviation = root.optString("timezone_abbreviation")
        val utcOffsetSeconds = root.optInt("utc_offset_seconds", Int.MIN_VALUE)

        val hourlyItems = parseHourly(root.optJSONObject("hourly"), localNow, today, temperature)
        val dailyItems = parseDaily(root.optJSONObject("daily"), today, temperature)
        val todayForecast = dailyItems.firstOrNull { it.date == today } ?: dailyItems.firstOrNull()

        val currentKind = wmoKind(currentJson.optInt("weather_code", 0))
        val currentPop = hourlyItems.firstOrNull()?.rainProbability ?: 0
        val condition = if (currentPop > 0) {
            "${currentKind.label} · 강수 ${currentPop}%"
        } else {
            currentKind.label
        }

        val zoneLabel = when {
            zoneName.isNotBlank() && zoneAbbreviation.isNotBlank() -> "$zoneName · $zoneAbbreviation"
            zoneName.isNotBlank() -> zoneName
            utcOffsetSeconds != Int.MIN_VALUE -> utcOffsetLabel(utcOffsetSeconds)
            else -> "현지 시간"
        }

        val timeLabel = localNow.format(TIME_FORMAT)
        val updated = if (fromCache) {
            "저장된 데이터 · ${localNow.format(HOUR_FORMAT)} 기준"
        } else {
            "${localNow.format(HOUR_FORMAT)} 업데이트"
        }

        WeatherSnapshot(
            city = city.copy(timezone = zoneName),
            current = CurrentWeather(
                temperature = temperature.roundToInt(),
                feelsLike = currentJson.optDouble("apparent_temperature", temperature).roundToInt(),
                high = todayForecast?.high ?: temperature.roundToInt(),
                low = todayForecast?.low ?: temperature.roundToInt(),
                condition = condition,
                humidityPercent = currentJson.optInt("relative_humidity_2m", 0).coerceIn(0, 100),
                rainProbabilityPercent = currentPop,
                kind = currentKind,
            ),
            airQuality = parseAirQuality(airBody),
            hourly = hourlyItems,
            daily = dailyItems,
            localTimeLabel = timeLabel,
            timezoneLabel = zoneLabel,
            updatedLabel = updated,
            fromCache = fromCache,
        )
    }.onFailure { Log.w(TAG, "응답 파싱 실패", it) }.getOrNull()

    private fun parseHourly(
        hourly: JSONObject?,
        localNow: LocalDateTime,
        today: LocalDate,
        fallbackTemperature: Double,
    ): List<HourlyForecast> {
        if (hourly == null) return emptyList()
        val times = hourly.optJSONArray("time") ?: return emptyList()
        val temperatures = hourly.optJSONArray("temperature_2m")
        val populations = hourly.optJSONArray("precipitation_probability")
        val codes = hourly.optJSONArray("weather_code")

        val currentHour = localNow.truncatedTo(ChronoUnit.HOURS)
        var start = -1
        for (index in 0 until times.length()) {
            val time = parseDateTime(times.optString(index)) ?: continue
            if (!time.isBefore(currentHour)) {
                start = index
                break
            }
        }
        if (start < 0) return emptyList()

        val items = mutableListOf<HourlyForecast>()
        for (offset in 0 until 12) {
            val index = start + offset
            if (index >= times.length()) break
            val time = parseDateTime(times.optString(index)) ?: continue
            val hour = "%d시".format(time.hour)
            val label = when {
                offset == 0 -> "지금"
                time.toLocalDate() == today -> hour
                time.toLocalDate() == today.plusDays(1) -> "내일 $hour"
                else -> "${time.monthValue}/${time.dayOfMonth} $hour"
            }
            items += HourlyForecast(
                label = label,
                temperature = temperatures.optDouble(index, fallbackTemperature).roundToInt(),
                rainProbability = populations.optInt(index, 0),
                kind = wmoKind(codes.optInt(index, 0)),
                isNow = offset == 0,
            )
        }
        return items
    }

    private fun parseDaily(
        daily: JSONObject?,
        today: LocalDate,
        fallbackTemperature: Double,
    ): List<DailyForecast> {
        if (daily == null) return emptyList()
        val times = daily.optJSONArray("time") ?: return emptyList()
        val codes = daily.optJSONArray("weather_code")
        val maximums = daily.optJSONArray("temperature_2m_max")
        val minimums = daily.optJSONArray("temperature_2m_min")
        val populations = daily.optJSONArray("precipitation_probability_max")

        val items = mutableListOf<DailyForecast>()
        for (index in 0 until minOf(times.length(), 7)) {
            val date = runCatching { LocalDate.parse(times.optString(index)) }.getOrNull() ?: continue
            val label = when (date) {
                today -> "오늘"
                today.plusDays(1) -> "내일"
                else -> weekdayLabel(date.dayOfWeek)
            }
            items += DailyForecast(
                label = label,
                date = date,
                low = minimums.optDouble(index, fallbackTemperature).roundToInt(),
                high = maximums.optDouble(index, fallbackTemperature).roundToInt(),
                rainProbability = populations.optInt(index, 0),
                kind = wmoKind(codes.optInt(index, 0)),
            )
        }
        return items
    }

    private fun parseAirQuality(airBody: String?): AirQuality {
        val unavailable = AirQuality(pm10 = 0, pm25 = 0, stationName = "Open-Meteo", available = false)
        if (airBody.isNullOrBlank()) return unavailable
        return runCatching {
            val current = JSONObject(airBody).optJSONObject("current") ?: return unavailable
            val pm10 = current.optDouble("pm10", Double.NaN)
            val pm25 = current.optDouble("pm2_5", Double.NaN)
            if (pm10.isNaN() && pm25.isNaN()) return unavailable
            AirQuality(
                pm10 = if (pm10.isNaN()) 0 else pm10.roundToInt(),
                pm25 = if (pm25.isNaN()) 0 else pm25.roundToInt(),
                stationName = "Open-Meteo",
                available = true,
            )
        }.getOrDefault(unavailable)
    }

    private fun parseDateTime(raw: String): LocalDateTime? =
        runCatching { LocalDateTime.parse(raw) }.getOrNull()

    private fun utcOffsetLabel(seconds: Int): String {
        val hours = seconds / 3600
        val minutes = kotlin.math.abs(seconds % 3600) / 60
        val sign = if (hours >= 0) "+" else "-"
        return if (minutes == 0) {
            "UTC$sign${kotlin.math.abs(hours)}"
        } else {
            "UTC$sign${kotlin.math.abs(hours)}:${"%02d".format(minutes)}"
        }
    }

    private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일 (E) HH:mm", java.util.Locale.KOREAN)
    private val HOUR_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    private fun weekdayLabel(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.MONDAY -> "월"
        DayOfWeek.TUESDAY -> "화"
        DayOfWeek.WEDNESDAY -> "수"
        DayOfWeek.THURSDAY -> "목"
        DayOfWeek.FRIDAY -> "금"
        DayOfWeek.SATURDAY -> "토"
        DayOfWeek.SUNDAY -> "일"
    }

    /** WMO weather code → 아이콘 (Open-Meteo 문서 기준) */
    private fun wmoKind(code: Int): WeatherKind = when (code) {
        0 -> WeatherKind.SUN
        1, 2 -> WeatherKind.PARTLY_CLOUDY
        3, 45, 48 -> WeatherKind.CLOUDY
        51, 53, 55, 56, 57 -> WeatherKind.DRIZZLE
        61, 63, 66, 67, 80, 81 -> WeatherKind.RAIN
        65, 82 -> WeatherKind.HEAVY_RAIN
        71, 73, 75, 77, 85, 86 -> WeatherKind.SNOW
        95, 96, 99 -> WeatherKind.THUNDER
        else -> WeatherKind.CLOUDY
    }

    // JSONObject/JSONArray 의 값이 없을 때 null 이 아니라 기본값을 돌려주도록 감싼 확장들.
    private fun JSONArray?.optInt(index: Int, fallback: Int): Int =
        this?.optInt(index, fallback) ?: fallback

    private fun JSONArray?.optDouble(index: Int, fallback: Double): Double =
        this?.optDouble(index, fallback) ?: fallback
}
