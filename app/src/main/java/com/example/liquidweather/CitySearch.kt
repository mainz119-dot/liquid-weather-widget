package com.example.liquidweather

import android.content.Context
import android.location.Geocoder
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10

/**
 * 도시 검색 결과 한 줄.
 *
 * - Open-Meteo Geocoding(전 세계, 한국어 이름 지원) 결과
 * - 기기 Geocoder(한국 지명에 강함) 결과
 * 를 같은 모양으로 담아, 중복을 걸러 순위를 매긴 뒤 화면에 보여 줍니다.
 */
data class CityResult(
    val name: String,
    val admin1: String?,
    val country: String?,
    val latitude: Double,
    val longitude: Double,
    val timezone: String?,
    val population: Long = 0L,
    val featureCode: String? = null,
    val source: String = "open-meteo",
) {
    val subtitle: String
        get() = listOfNotNull(admin1, country)
            .filter { it.isNotBlank() && it != name }
            .distinct()
            .joinToString(" · ")

    fun toCity(): WeatherCity = WeatherCity.place(
        name = name,
        latitude = latitude,
        longitude = longitude,
        country = country,
        admin1 = admin1,
        timezone = timezone.orEmpty(),
    )
}

/**
 * 전 세계 도시 검색.
 *
 * 1) Open-Meteo Geocoding (`geocoding-api.open-meteo.com`, 무료·키 없음)
 *    - "도쿄", "파리", "뉴욕" 처럼 한국어로 번역된 대도시 이름은 그대로 찾아집니다.
 * 2) 그래도 결과가 없고 한글이 섞여 있으면, 한글을 로마자로 옮겨 한 번 더 찾습니다.
 *    - "동탄" → "dongtan", "서울" → "seoul", "부산" → "busan"
 * 3) 기기 Geocoder 도 함께 물어 한국 지명("동탄", "장지동")을 정확히 잡습니다.
 *    - Geocoder 는 기기/구글 서비스에 따라 없을 수 있어 실패하면 조용히 건너뜁니다.
 */
object CitySearch {

    private const val TAG = "CitySearch"
    private const val ENDPOINT = "https://geocoding-api.open-meteo.com/v1/search"

    suspend fun search(context: Context, rawQuery: String, limit: Int = 8): List<CityResult> =
        withContext(Dispatchers.IO) {
            val query = rawQuery.trim()
            if (query.isEmpty()) return@withContext emptyList()

            val collected = mutableListOf<CityResult>()

            // 1) 입력 그대로 (한국어 우선)
            collected += openMeteo(query, "ko")
            // 2) 한국어 결과가 없으면 영어 이름으로 한 번 더
            if (collected.isEmpty()) collected += openMeteo(query, "en")

            // 3) 한글 입력인데 결과가 부족하면 로마자로 변환해 재시도
            val hangul = query.any { it in '가'..'힣' }
            if (hangul && collected.size < 3) {
                val romanized = HangulRomanizer.romanize(query)
                if (romanized.isNotBlank() && !romanized.equals(query, ignoreCase = true)) {
                    collected += openMeteo(romanized, "ko")
                }
            }

            // 4) 기기 Geocoder (한국 지명 보강)
            collected += deviceGeocoder(context, query)

            rank(collected, hangul = hangul)
                .fold(mutableListOf<CityResult>()) { acc, item ->
                    val duplicate = acc.any { existing -> existing.samePlaceAs(item) }
                    if (!duplicate) acc += item
                    acc
                }
                .take(limit)
        }

    // ─────────────────────────────────────────────────────────────────────────
    // Open-Meteo Geocoding
    // ─────────────────────────────────────────────────────────────────────────

    private fun openMeteo(query: String, language: String): List<CityResult> {
        val url = URL(
            "$ENDPOINT?name=${URLEncoder.encode(query, "UTF-8")}" +
                "&count=10&language=$language&format=json",
        )
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 6_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (connection.responseCode !in 200..299) {
                Log.w(TAG, "geocoding ${connection.responseCode} ($query/$language)")
                emptyList()
            } else {
                val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val results = JSONObject(body).optJSONArray("results") ?: return emptyList()
                (0 until results.length()).mapNotNull { index ->
                    val item = results.optJSONObject(index) ?: return@mapNotNull null
                    val name = item.optString("name")
                    if (name.isBlank()) return@mapNotNull null
                    CityResult(
                        name = name,
                        admin1 = item.optString("admin1").takeIf { it.isNotBlank() },
                        country = item.optString("country").takeIf { it.isNotBlank() },
                        latitude = item.optDouble("latitude", Double.NaN),
                        longitude = item.optDouble("longitude", Double.NaN),
                        timezone = item.optString("timezone").takeIf { it.isNotBlank() },
                        population = item.optLong("population", 0L),
                        featureCode = item.optString("feature_code").takeIf { it.isNotBlank() },
                        source = "open-meteo",
                    )
                }.filter { !it.latitude.isNaN() && !it.longitude.isNaN() }
            }
        } catch (error: Exception) {
            Log.w(TAG, "geocoding 실패 ($query/$language)", error)
            emptyList()
        } finally {
            connection.disconnect()
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 기기 Geocoder
    // ─────────────────────────────────────────────────────────────────────────

    @Suppress("DEPRECATION")
    private fun deviceGeocoder(context: Context, query: String): List<CityResult> {
        if (!Geocoder.isPresent()) return emptyList()
        return try {
            val geocoder = Geocoder(context, Locale.KOREAN)
            val addresses = geocoder.getFromLocationName(query, 8).orEmpty()
            addresses.mapNotNull { address ->
                val latitude = address.latitude
                val longitude = address.longitude
                if (latitude == 0.0 && longitude == 0.0) return@mapNotNull null
                val candidates = listOfNotNull(
                    address.subLocality,
                    address.locality,
                    address.thoroughfare,
                    address.featureName,
                    address.subAdminArea,
                ).filter { it.isNotBlank() }
                // 입력한 이름이 들어 있는 지명을 우선합니다. ("동탄" → "동탄동")
                val name = candidates.firstOrNull { it.contains(query) }
                    ?: candidates.firstOrNull()
                    ?: query
                CityResult(
                    name = name,
                    admin1 = address.adminArea?.takeIf { it.isNotBlank() },
                    country = address.countryName?.takeIf { it.isNotBlank() },
                    latitude = latitude,
                    longitude = longitude,
                    timezone = null,
                    population = 0L,
                    featureCode = "PPL",
                    source = "device",
                )
            }
        } catch (error: Exception) {
            Log.w(TAG, "기기 Geocoder 실패 ($query)", error)
            emptyList()
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 순위 / 중복
    // ─────────────────────────────────────────────────────────────────────────

    private fun rank(items: List<CityResult>, hangul: Boolean): List<CityResult> {
        val hasPopulated = items.any { it.isPopulatedPlace }
        return items
            .filter { !hasPopulated || it.isPopulatedPlace || it.source == "device" }
            .sortedByDescending { it.score(hangul) }
    }

    private val CityResult.isPopulatedPlace: Boolean
        get() = featureCode == null || featureCode.startsWith("PPL") || featureCode.startsWith("ADM")

    private fun CityResult.score(hangul: Boolean): Double {
        var score = when {
            featureCode == null -> 2.0
            featureCode == "PPLC" -> 6.0
            featureCode == "PPLA" -> 5.0
            featureCode?.startsWith("PPLA") == true -> 3.5
            featureCode == "PPL" -> 3.0
            featureCode?.startsWith("PPL") == true -> 3.0
            featureCode?.startsWith("ADM") == true -> 1.5
            else -> 0.0
        }
        if (population > 0) score += (log10(population.toDouble()) - 3.0).coerceAtLeast(0.0)
        // 기기 Geocoder 는 "동탄", "장지동" 같은 한국 지명을 정확히 잡습니다.
        if (source == "device") score += 2.5
        // 한글로 물었는데 한글 이름이 돌아오면 그 도시를 우선합니다.
        if (hangul && name.any { it in '가'..'힣' }) score += 2.0
        return score
    }

    /** 같은 곳(약 25km 이내)이면 같은 결과로 봅니다. */
    private fun CityResult.samePlaceAs(other: CityResult): Boolean {
        val closeEnough = abs(latitude - other.latitude) < 0.25 && abs(longitude - other.longitude) < 0.25
        return closeEnough || (name == other.name && country == other.country && abs(latitude - other.latitude) < 1.0)
    }
}

/**
 * 한글 → 로마자(개정 로마자 표기법) 변환.
 * Open-Meteo Geocoding 이 "동탄", "서울" 같은 한글 지명을 못 찾을 때 대신 검색할 이름을 만듭니다.
 * 음절 단위 표기라 "동탄"→"dongtan", "부산"→"busan", "제주"→"jeju" 처럼 검색에 충분한 결과를 냅니다.
 */
object HangulRomanizer {

    private val INITIAL = arrayOf(
        "g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h",
    )
    private val VOWEL = arrayOf(
        "a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo",
        "u", "wo", "we", "wi", "yu", "eu", "ui", "i",
    )
    private val FINAL = arrayOf(
        "", "k", "k", "k", "n", "n", "n", "t", "l", "l", "l", "l", "l", "l", "l", "l",
        "m", "p", "p", "t", "t", "ng", "t", "t", "k", "t", "p", "t",
    )

    fun romanize(text: String): String = buildString {
        text.forEach { char ->
            val code = char.code
            if (code in 0xAC00..0xD7A3) {
                val syllable = code - 0xAC00
                val initial = syllable / 588
                val vowel = (syllable % 588) / 28
                val final = syllable % 28
                append(INITIAL[initial])
                append(VOWEL[vowel])
                append(FINAL[final])
            } else {
                append(char)
            }
        }
    }.trim()
}
