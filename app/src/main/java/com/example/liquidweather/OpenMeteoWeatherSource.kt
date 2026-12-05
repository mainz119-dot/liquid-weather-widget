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
import kotlin.math.roundToInt

/**
 * 실제 날씨 API 를 끼워 넣기 위한 공통 인터페이스.
 * [WeatherRepository.USE_LIVE_DATA] 를 true 로 바꾸면 이 구현이 호출됩니다.
 */
interface WeatherDataSource {
    suspend fun fetch(city: WeatherCity): WeatherSnapshot?
}

/**
 * Open-Meteo (https://open-meteo.com) 연동 구현.
 * - 무료이고 API 키가 필요 없어서 그대로 실행해 볼 수 있습니다.
 * - 현재/시간대별/주간 예보를 모두 제공합니다.
 * - 기상청 단기예보로 바꾸려면 이 클래스와 같은 [WeatherDataSource] 구현을 하나 더 만들어 교체하면 됩니다.
 */
object OpenMeteoWeatherSource : WeatherDataSource {

    private const val TAG = "OpenMeteoWeatherSource"
    private const val ENDPOINT = "https://api.open-meteo.com/v1/forecast"

    override suspend fun fetch(city: WeatherCity): WeatherSnapshot? = withContext(Dispatchers.IO) {
        runCatching { request(city) }
            .onFailure { Log.w(TAG, "Open-Meteo 요청 실패, 샘플 데이터로 대체합니다.", it) }
            .getOrNull()
    }

    private fun request(city: WeatherCity): WeatherSnapshot? {
        val url = URL(
            "$ENDPOINT?latitude=${city.latitude}&longitude=${city.longitude}" +
                "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code" +
                "&hourly=temperature_2m,precipitation_probability,weather_code" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=Asia%2FSeoul&forecast_days=7",
        )
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (connection.responseCode !in 200..299) {
                Log.w(TAG, "응답 코드 ${connection.responseCode}")
                null
            } else {
                val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                parse(city, JSONObject(body))
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun parse(city: WeatherCity, root: JSONObject): WeatherSnapshot? {
        val current = root.optJSONObject("current") ?: return null
        val temperature = current.optDouble("temperature_2m", Double.NaN)
        if (temperature.isNaN()) return null

        val now = LocalDateTime.now().withMinute(0).withSecond(0).withNano(0)
        val hourlyItems = parseHourly(root.optJSONObject("hourly"), now, temperature)
        val dailyItems = parseDaily(root.optJSONObject("daily"), temperature)

        val currentKind = wmoKind(current.optInt("weather_code", 0))
        val currentPop = hourlyItems.firstOrNull()?.rainProbability ?: 0
        val condition = if (currentPop > 0) {
            "${currentKind.label} · 강수 ${currentPop}%"
        } else {
            currentKind.label
        }

        return WeatherSnapshot(
            city = city,
            current = CurrentWeather(
                temperature = temperature.roundToInt(),
                feelsLike = current.optDouble("apparent_temperature", temperature).roundToInt(),
                high = dailyItems.firstOrNull()?.high ?: temperature.roundToInt(),
                low = dailyItems.firstOrNull()?.low ?: temperature.roundToInt(),
                condition = condition,
                humidityPercent = current.optInt("relative_humidity_2m", 0).coerceIn(0, 100),
                rainProbabilityPercent = currentPop,
                kind = currentKind,
            ),
            airQuality = AirKoreaSource.fetch(city) ?: AirKoreaSource.placeholder(city),
            hourly = hourlyItems,
            daily = dailyItems,
            updatedLabel = String.format("%02d:00 업데이트", now.hour),
        )
    }

    private fun parseHourly(
        hourly: JSONObject?,
        now: LocalDateTime,
        fallbackTemperature: Double,
    ): List<HourlyForecast> {
        if (hourly == null) return emptyList()
        val times = hourly.optJSONArray("time") ?: return emptyList()
        val temperatures = hourly.optJSONArray("temperature_2m")
        val populations = hourly.optJSONArray("precipitation_probability")
        val codes = hourly.optJSONArray("weather_code")

        var start = -1
        for (index in 0 until times.length()) {
            val time = parseDateTime(times.optString(index)) ?: continue
            if (!time.isBefore(now)) {
                start = index
                break
            }
        }
        if (start < 0) return emptyList()

        val items = mutableListOf<HourlyForecast>()
        for (offset in 0 until 8) {
            val index = start + offset
            if (index >= times.length()) break
            val time = parseDateTime(times.optString(index)) ?: continue
            items += HourlyForecast(
                label = if (offset == 0) "지금" else "${time.hour}시",
                temperature = temperatures.optDouble(index, fallbackTemperature).roundToInt(),
                rainProbability = populations.optInt(index, 0),
                kind = wmoKind(codes.optInt(index, 0)),
                isNow = offset == 0,
            )
        }
        return items
    }

    private fun parseDaily(daily: JSONObject?, fallbackTemperature: Double): List<DailyForecast> {
        if (daily == null) return emptyList()
        val times = daily.optJSONArray("time") ?: return emptyList()
        val codes = daily.optJSONArray("weather_code")
        val maximums = daily.optJSONArray("temperature_2m_max")
        val minimums = daily.optJSONArray("temperature_2m_min")
        val populations = daily.optJSONArray("precipitation_probability_max")

        val items = mutableListOf<DailyForecast>()
        for (index in 0 until minOf(times.length(), 7)) {
            val date = runCatching { LocalDate.parse(times.optString(index)) }.getOrNull() ?: continue
            items += DailyForecast(
                label = if (index == 0) "오늘" else weekdayLabel(date.dayOfWeek),
                date = date,
                low = minimums.optDouble(index, fallbackTemperature).roundToInt(),
                high = maximums.optDouble(index, fallbackTemperature).roundToInt(),
                rainProbability = populations.optInt(index, 0),
                kind = wmoKind(codes.optInt(index, 0)),
            )
        }
        return items
    }

    private fun parseDateTime(raw: String): LocalDateTime? =
        runCatching { LocalDateTime.parse(raw) }.getOrNull()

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

/**
 * AirKorea 대기질 연동 지점.
 *
 * 공공데이터포털(data.go.kr) > 한국환경공단_에어코리아_대기오염정보 에서 인증키를 발급받아
 * 아래 [SERVICE_KEY] 에 넣으면 실측 PM10/PM2.5 를 사용합니다.
 * 키가 없으면 [placeholder] 값(시안과 같은 '보통')으로 표시됩니다.
 */
object AirKoreaSource {

    private const val SERVICE_KEY = ""

    fun fetch(city: WeatherCity): AirQuality? {
        if (SERVICE_KEY.isBlank()) return null

        // 실제 요청 예시 (키를 넣은 뒤 주석을 풀고 JSON 파싱을 채우면 됩니다)
        // val url = "https://apis.data.go.kr/B552584/ArpltnInforInqireSvc/getMsrstnAcctoRltmMesureDnsty" +
        //     "?serviceKey=$SERVICE_KEY&returnType=json&numOfRows=1&pageNo=1" +
        //     "&stationName=${URLEncoder.encode(city.airQualityStation, "UTF-8")}" +
        //     "&dataTerm=DAILY&ver=1.3"
        // val item = JSONObject(body)["response"]["body"]["items"][0]
        // return AirQuality(
        //     pm10 = item["pm10Value"].toString().toIntOrNull() ?: 0,
        //     pm25 = item["pm25Value"].toString().toIntOrNull() ?: 0,
        //     stationName = city.airQualityStation,
        // )
        return null
    }

    fun placeholder(city: WeatherCity): AirQuality =
        AirQuality(pm10 = 42, pm25 = 27, stationName = city.airQualityStation)
}
