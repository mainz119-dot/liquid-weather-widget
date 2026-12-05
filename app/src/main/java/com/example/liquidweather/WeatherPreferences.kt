package com.example.liquidweather

import android.content.Context

/**
 * 위젯이 보여 줄 지역만 저장합니다.
 * (지역 선택 UI 는 MainActivity 에 있고, 위젯은 이 값을 읽어 다시 그립니다.)
 */
object WeatherPreferences {

    private const val PREFS_NAME = "liquid_weather_widget"
    private const val KEY_CITY = "city_key"

    const val DEFAULT_CITY = "daegu"

    fun cityKey(context: Context?): String =
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.getString(KEY_CITY, DEFAULT_CITY)
            ?: DEFAULT_CITY

    fun setCityKey(context: Context, key: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CITY, key)
            .apply()
    }
}
