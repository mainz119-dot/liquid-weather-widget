package com.example.liquidweather.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LiquidDarkColors = darkColorScheme(
    primary = Color(0xFF7DD3FC),
    onPrimary = Color(0xFF06121F),
    secondary = Color(0xFFA5B4FC),
    background = Color(0xFF0F172A),
    onBackground = Color.White,
    surface = Color(0xFF1E1B4B),
    onSurface = Color.White,
)

/**
 * 시안의 다크/글라스 톤. 폰트는 시스템 기본(산세리프)을 쓰고,
 * Pretendard 를 쓰려면 res/font 에 넣고 여기 typography 에 지정하면 됩니다.
 */
@Composable
fun LiquidWeatherTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LiquidDarkColors,
        content = content,
    )
}
