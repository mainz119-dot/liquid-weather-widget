package com.example.liquidweather

import android.content.Context
import android.util.Log
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * 날씨 데이터 저장소.
 *
 * 순서대로 시도합니다.
 * 1) 방금(5분 이내) 받아 둔 메모리 값
 * 2) 기기에 저장된 마지막 API 응답(5분 이내면 네트워크 없이 그대로)
 * 3) Open-Meteo 실시간 요청 → 성공하면 원본 JSON 을 저장
 * 4) 네트워크 실패 → 저장된 마지막 응답("저장된 데이터 · 12:45 기준")
 * 5) 그것도 없으면 → 현재 날짜·시간으로 만든 예시 데이터
 *
 * 덕분에 비행기 모드나 지하철에서도 마지막 날씨가 그대로 보이고,
 * 위젯/오버레이/앱 화면이 모두 같은 값을 씁니다.
 */
object WeatherRepository {

    private const val TAG = "WeatherRepository"
    private const val FRESH_MS = 5 * 60 * 1000L

    private val memory = mutableMapOf<String, Pair<WeatherSnapshot, Long>>()
    private val lock = Any()

    /** 위젯이 도시를 지정하지 않고 부를 때 쓰는 기본 진입점. */
    suspend fun snapshot(
        context: Context? = null,
        city: WeatherCity? = null,
        force: Boolean = false,
    ): WeatherSnapshot {
        val target = city ?: WeatherPreferences.selectedCity(context)
        val key = target.key
        val now = System.currentTimeMillis()

        if (!force) {
            synchronized(lock) { memory[key] }?.let { (cached, at) ->
                if (now - at < FRESH_MS) return cached
            }
        }

        // 최근에 받아 둔 원본이 있으면 네트워크를 쓰지 않고 바로 그립니다.
        if (!force && context != null) {
            WeatherPreferences.cachedPayload(context, key)?.let { payload ->
                if (now - payload.savedAtMillis < FRESH_MS) {
                    OpenMeteoWeatherSource.parse(
                        city = target,
                        forecastBody = payload.forecast,
                        airBody = payload.air,
                        savedAtMillis = payload.savedAtMillis,
                        fromCache = true,
                    )?.let { snapshot ->
                        remember(key, snapshot, now)
                        return snapshot
                    }
                }
            }
        }

        // 실시간 요청
        val raw = OpenMeteoWeatherSource.fetchRaw(target)
        if (raw != null) {
            val parsed = OpenMeteoWeatherSource.parse(
                city = target,
                forecastBody = raw.forecast,
                airBody = raw.air,
                savedAtMillis = now,
                fromCache = false,
            )
            if (parsed != null) {
                if (context != null) {
                    WeatherPreferences.savePayload(
                        context,
                        key,
                        WeatherPreferences.CachedPayload(raw.forecast, raw.air, now),
                    )
                }
                remember(key, parsed, now)
                return parsed
            }
        }

        // 실패 → 저장된 마지막 응답
        if (context != null) {
            WeatherPreferences.cachedPayload(context, key)?.let { payload ->
                OpenMeteoWeatherSource.parse(
                    city = target,
                    forecastBody = payload.forecast,
                    airBody = payload.air,
                    savedAtMillis = payload.savedAtMillis,
                    fromCache = true,
                )?.let { snapshot ->
                    remember(key, snapshot, now)
                    Log.w(TAG, "네트워크 실패로 저장된 데이터를 표시합니다.")
                    return snapshot
                }
            }
        }

        // 실패 → 날짜가 맞는 예시 데이터 (절대 '토요일' 에 멈춰 있지 않습니다)
        return sampleSnapshot(target)
    }

    /**
     * 홈 화면 위젯(Glance)이 쓰는 값.
     *
     * Glance 는 방송 제한 시간이 짧아 네트워크를 기다릴 여유가 없습니다. 그래서 위젯은
     * 메모리(30분) → 저장된 응답(나이 무관) → 예시 순으로 즉시 그리고,
     * 실제 갱신은 30분 주기 WorkManager([WeatherRefreshWorker])가 맡습니다.
     */
    suspend fun snapshotForWidget(context: Context): WeatherSnapshot {
        val city = WeatherPreferences.selectedCity(context)
        val key = city.key
        synchronized(lock) { memory[key] }?.let { (cached, at) ->
            if (System.currentTimeMillis() - at < 30 * 60 * 1000L) return cached
        }
        WeatherPreferences.cachedPayload(context, key)?.let { payload ->
            OpenMeteoWeatherSource.parse(
                city = city,
                forecastBody = payload.forecast,
                airBody = payload.air,
                savedAtMillis = payload.savedAtMillis,
                fromCache = true,
            )?.let { return it }
        }
        return sampleSnapshot(city)
    }

    /** 오버레이가 열리는 순간 바로 그릴 값. 네트워크를 기다리지 않습니다. */
    fun quickSnapshot(context: Context?, city: WeatherCity): WeatherSnapshot {
        val key = city.key
        synchronized(lock) { memory[key] }?.let { return it.first }
        if (context != null) {
            WeatherPreferences.cachedPayload(context, key)?.let { payload ->
                OpenMeteoWeatherSource.parse(
                    city = city,
                    forecastBody = payload.forecast,
                    airBody = payload.air,
                    savedAtMillis = payload.savedAtMillis,
                    fromCache = true,
                )?.let { return it }
            }
        }
        return sampleSnapshot(city)
    }

    private fun remember(key: String, snapshot: WeatherSnapshot, at: Long) {
        synchronized(lock) { memory[key] = snapshot to at }
    }

    // ---------------------------------------------------------------
    // 예시 데이터 (네트워크·캐시가 모두 없을 때만)
    // ---------------------------------------------------------------

    fun sampleSnapshot(city: WeatherCity): WeatherSnapshot {
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val startHour = now.truncatedTo(ChronoUnit.HOURS)

        val hourly = (0 until 10).map { offset ->
            val time = startHour.plusHours(offset.toLong())
            val label = when {
                offset == 0 -> "지금"
                time.toLocalDate() == today -> "${time.hour}시"
                else -> "내일 ${time.hour}시"
            }
            HourlyForecast(
                label = label,
                temperature = 9 - offset / 3,
                rainProbability = 20,
                kind = WeatherKind.CLOUDY,
                isNow = offset == 0,
            )
        }

        val daily = (0 until 7).map { offset ->
            val date = today.plusDays(offset.toLong())
            val label = when (offset) {
                0 -> "오늘"
                1 -> "내일"
                else -> weekdayChar(date.dayOfWeek)
            }
            DailyForecast(
                label = label,
                date = date,
                low = 3 + offset / 2,
                high = 11 + offset / 2,
                rainProbability = 30,
                kind = WeatherKind.PARTLY_CLOUDY,
            )
        }

        val zoneName = city.timezone.ifBlank { java.util.TimeZone.getDefault().id }

        return WeatherSnapshot(
            city = city.copy(timezone = zoneName),
            current = CurrentWeather(
                temperature = 9,
                feelsLike = 7,
                high = daily.first().high,
                low = daily.first().low,
                condition = "구름 조금 · 연결 대기",
                humidityPercent = 60,
                rainProbabilityPercent = 20,
                kind = WeatherKind.PARTLY_CLOUDY,
            ),
            airQuality = AirQuality(pm10 = 0, pm25 = 0, stationName = "Open-Meteo", available = false),
            hourly = hourly,
            daily = daily,
            localTimeLabel = now.format(TIME_FORMAT),
            timezoneLabel = zoneName,
            updatedLabel = "오프라인 예시 데이터",
            fromCache = true,
        )
    }

    private fun weekdayChar(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.MONDAY -> "월"
        DayOfWeek.TUESDAY -> "화"
        DayOfWeek.WEDNESDAY -> "수"
        DayOfWeek.THURSDAY -> "목"
        DayOfWeek.FRIDAY -> "금"
        DayOfWeek.SATURDAY -> "토"
        DayOfWeek.SUNDAY -> "일"
    }

    private val TIME_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("M월 d일 (E) HH:mm", Locale.KOREAN)
}
