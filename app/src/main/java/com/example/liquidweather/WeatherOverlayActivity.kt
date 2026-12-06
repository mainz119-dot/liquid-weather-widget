package com.example.liquidweather

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.example.liquidweather.ui.LiquidWeatherTheme
import com.example.liquidweather.ui.WeatherOverlayScreen

/**
 * 위젯을 탭하면 열리는 투명 액티비티.
 *
 * 1) 시스템 전환 애니메이션을 끄고(테마 + overrideActivityTransition)
 * 2) 위젯의 sourceBounds 위치에서 시작해
 * 3) Jetpack Compose 로 그린 유리 카드가 스프링으로 커지며 상세 화면이 됩니다.
 * 4) 카드를 다시 탭하거나 뒤로 가면 원래 위젯 크기로 줄어든 뒤 finish() 합니다.
 *
 * 카드 안에서 바로 새로고침할 수 있고, "도시 변경" 을 누르면 앱 화면이 열립니다.
 */
class WeatherOverlayActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val widgetWidthDp = intent.getFloatExtra(EXTRA_WIDGET_WIDTH_DP, 0f)
        val widgetHeightDp = intent.getFloatExtra(EXTRA_WIDGET_HEIGHT_DP, 0f)
        val widgetSize = if (widgetWidthDp > 0f && widgetHeightDp > 0f) {
            DpSize(widgetWidthDp.dp, widgetHeightDp.dp)
        } else {
            null
        }

        // Launcher 가 위젯 클릭 PendingIntent 에 넣어 주는 화면 좌표.
        // 런처(특히 삼성 One UI)가 넣어 주지 않으면 null 이고, 빈 Rect(0,0,0,0) 로 올 수도
        // 있습니다. 그런 값은 화면 쪽에서 걸러 내고 '제자리 페이드' 로 닫도록 넘깁니다.
        val sourceBounds = intent.sourceBounds?.let { bounds ->
            Rect(
                bounds.left.toFloat(),
                bounds.top.toFloat(),
                bounds.right.toFloat(),
                bounds.bottom.toFloat(),
            )
        }
        Log.d(
            TAG,
            "overlay start: sourceBounds=${intent.sourceBounds} sizeDp=${widgetSize?.width?.value}x${widgetSize?.height?.value}",
        )

        enableEdgeToEdge()
        applyNoTransition(open = true)
        window.setDimAmount(0f)
        applyWindowBlur()

        setContent {
            LiquidWeatherTheme {
                val context = LocalContext.current
                var city by remember { mutableStateOf(WeatherPreferences.selectedCity(context)) }
                // 열리는 순간에는 캐시(또는 예시) 값으로 바로 그리고, 실시간 값으로 곧바로 바꿉니다.
                var weather by remember { mutableStateOf(WeatherRepository.quickSnapshot(context, city)) }
                var refreshing by remember { mutableStateOf(false) }
                var refreshTick by remember { mutableIntStateOf(0) }

                LaunchedEffect(city.key, refreshTick) {
                    refreshing = true
                    weather = WeatherRepository.snapshot(context, city, force = refreshTick > 0)
                    refreshing = false
                }

                WeatherOverlayScreen(
                    weather = weather,
                    sourceBoundsPx = sourceBounds,
                    widgetSize = widgetSize,
                    refreshing = refreshing,
                    onRefresh = { refreshTick++ },
                    onOpenApp = {
                        startActivity(
                            Intent(this@WeatherOverlayActivity, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            },
                        )
                        finishWithoutTransition()
                    },
                    onFinish = { finishWithoutTransition() },
                )
            }
        }
    }

    /**
     * Android 12(API 31)+ 에서 홈 화면이 실제로 흐려 보이는 백그라운드 블러.
     * 기기/런처가 크로스 윈도우 블러를 지원하지 않으면 조용히 넘어갑니다(스크림만 남음).
     */
    private fun applyWindowBlur() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        val blurEnabled = runCatching { windowManager.isCrossWindowBlurEnabled }.getOrDefault(false)
        if (blurEnabled) {
            window.setBackgroundBlurRadius(BLUR_RADIUS_PX)
        }
    }

    private fun applyNoTransition(open: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(
                if (open) Activity.OVERRIDE_TRANSITION_OPEN else Activity.OVERRIDE_TRANSITION_CLOSE,
                0,
                0,
            )
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun finishWithoutTransition() {
        applyNoTransition(open = false)
        finish()
    }

    companion object {
        private const val TAG = "WeatherOverlay"
        private const val EXTRA_CITY_KEY = "com.example.liquidweather.extra.CITY_KEY"
        private const val EXTRA_WIDGET_WIDTH_DP = "com.example.liquidweather.extra.WIDGET_WIDTH_DP"
        private const val EXTRA_WIDGET_HEIGHT_DP = "com.example.liquidweather.extra.WIDGET_HEIGHT_DP"

        /** 블러 반경(px). 클수록 더 뿌옇게 보입니다. 카드 뒤 글자가 뚜렷이 읽히지 않도록 충분히 높게 잡습니다. */
        private const val BLUR_RADIUS_PX = 110

        /** 위젯(Glance)과 앱 화면이 함께 쓰는 인텐트 생성기. */
        fun createIntent(
            context: Context,
            cityKey: String,
            widgetSize: DpSize? = null,
        ): Intent = Intent(context, WeatherOverlayActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(EXTRA_CITY_KEY, cityKey)
            if (widgetSize != null) {
                putExtra(EXTRA_WIDGET_WIDTH_DP, widgetSize.width.value)
                putExtra(EXTRA_WIDGET_HEIGHT_DP, widgetSize.height.value)
            }
        }
    }
}
