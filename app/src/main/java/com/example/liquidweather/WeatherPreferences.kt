package com.example.liquidweather

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 선택한 도시, 최근 본 도시, 마지막 API 응답을 저장합니다.
 *
 * 마지막 응답(원본 JSON)을 그대로 저장해 두었다가 네트워크가 끊기면 같은 파서로 다시 읽습니다.
 * 그래서 비행기 모드에서도 "저장된 데이터 · 12:45 기준" 으로 마지막 날씨가 보입니다.
 */
object WeatherPreferences {

    private const val PREFS_NAME = "liquid_weather_widget"
    private const val KEY_CITY = "selected_city_json"
    private const val KEY_RECENT = "recent_cities_json"
    private const val KEY_CACHE_PREFIX = "cache_payload_"

    /** 권한이 없거나 아무것도 고르지 않았을 때의 기본 지역: 화성 동탄(장지동). */
    val DEFAULT_CITY: WeatherCity = WeatherCity.place(
        name = "화성 동탄",
        latitude = 37.1634,
        longitude = 127.1132,
        country = "대한민국",
        admin1 = "경기도",
        timezone = "Asia/Seoul",
    )

    data class CachedPayload(
        val forecast: String,
        val air: String?,
        val savedAtMillis: Long,
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ── 선택한 도시 ──────────────────────────────────────────────────────────

    fun selectedCity(context: Context?): WeatherCity {
        if (context == null) return DEFAULT_CITY
        val raw = prefs(context).getString(KEY_CITY, null) ?: return DEFAULT_CITY
        return runCatching { cityFromJson(JSONObject(raw)) }.getOrNull() ?: DEFAULT_CITY
    }

    fun setSelectedCity(context: Context, city: WeatherCity) {
        prefs(context).edit().putString(KEY_CITY, cityToJson(city).toString()).apply()
        addRecent(context, city)
    }

    // ── 최근 본 도시 ────────────────────────────────────────────────────────

    fun recentCities(context: Context?): List<WeatherCity> {
        if (context == null) return emptyList()
        val raw = prefs(context).getString(KEY_RECENT, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { cityFromJson(it) }
            }
        }.getOrDefault(emptyList())
    }

    fun addRecent(context: Context, city: WeatherCity) {
        val updated = (listOf(city) + recentCities(context).filter { it.key != city.key })
            .take(MAX_RECENT)
        val array = JSONArray()
        updated.forEach { array.put(cityToJson(it)) }
        prefs(context).edit().putString(KEY_RECENT, array.toString()).apply()
    }

    fun removeRecent(context: Context, key: String) {
        val array = JSONArray()
        recentCities(context).filter { it.key != key }.forEach { array.put(cityToJson(it)) }
        prefs(context).edit().putString(KEY_RECENT, array.toString()).apply()
    }

    // ── 마지막 API 응답 캐시 ────────────────────────────────────────────────

    fun cachedPayload(context: Context?, cityKey: String): CachedPayload? {
        if (context == null) return null
        val raw = prefs(context).getString(KEY_CACHE_PREFIX + cityKey, null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            CachedPayload(
                forecast = json.optString("forecast"),
                air = json.optString("air").takeIf { it.isNotBlank() },
                savedAtMillis = json.optLong("savedAt", 0L),
            )
        }.getOrNull()?.takeIf { it.forecast.isNotBlank() }
    }

    fun savePayload(context: Context, cityKey: String, payload: CachedPayload) {
        val json = JSONObject()
            .put("forecast", payload.forecast)
            .put("air", payload.air ?: "")
            .put("savedAt", payload.savedAtMillis)
        prefs(context).edit().putString(KEY_CACHE_PREFIX + cityKey, json.toString()).apply()
    }

    // ── JSON <-> WeatherCity ────────────────────────────────────────────────

    private fun cityToJson(city: WeatherCity): JSONObject = JSONObject()
        .put("key", city.key)
        .put("name", city.displayName)
        .put("lat", city.latitude)
        .put("lon", city.longitude)
        .put("country", city.country ?: "")
        .put("admin1", city.admin1 ?: "")
        .put("timezone", city.timezone)
        .put("currentLocation", city.isCurrentLocation)

    private fun cityFromJson(json: JSONObject): WeatherCity = WeatherCity(
        key = json.optString("key").ifBlank { WeatherCity.keyOf(json.optDouble("lat"), json.optDouble("lon")) },
        displayName = json.optString("name").ifBlank { "현재 위치" },
        latitude = json.optDouble("lat"),
        longitude = json.optDouble("lon"),
        country = json.optString("country").takeIf { it.isNotBlank() },
        admin1 = json.optString("admin1").takeIf { it.isNotBlank() },
        timezone = json.optString("timezone"),
        isCurrentLocation = json.optBoolean("currentLocation", false),
    )

    private const val MAX_RECENT = 6
}
