package com.example.liquidweather

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.background
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlin.math.min

/**
 * 홈 화면에 놓이는 컴팩트 위젯.
 *
 * 시안 그대로 "날씨 아이콘 + 현재 기온(9°)" 만, 위젯 크기에 맞춰 가운데에 배치합니다.
 * 배경은 res/drawable/widget_glass_bg.xml (반투명 그라데이션 + 스펙큘러 테두리, 26dp 라운드).
 * 탭하면 [WeatherOverlayActivity] 가 열리고, 위젯의 sourceBounds 위치에서 스프링 모핑이 시작됩니다.
 * (런처가 sourceBounds 를 주지 않으면 카드가 있던 자리에서 줄며 사라집니다.)
 */
class WeatherGlanceWidget : GlanceAppWidget() {

    // Exact 로 두어야 LocalSize 가 실제 위젯 크기(dp)를 돌려주고, 그 값으로 글자/아이콘을 맞춥니다.
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val weather = runCatching { WeatherRepository.snapshotForWidget(context) }
            .onFailure { Log.w(TAG, "날씨 데이터를 읽지 못해 예시 값으로 대체합니다.", it) }
            .getOrElse { WeatherRepository.sampleSnapshot(WeatherPreferences.selectedCity(context)) }

        provideContent {
            WeatherWidgetContent(context = context, weather = weather)
        }
    }

    private companion object {
        const val TAG = "WeatherGlanceWidget"
    }
}

@Composable
private fun WeatherWidgetContent(context: Context, weather: WeatherSnapshot) {
    val size: DpSize = LocalSize.current

    // 위젯의 실제 크기에 맞춰 아이콘과 기온을 키웁니다(작게/크게 리사이즈해도 꽉 차 보이도록).
    val height = size.height.value
    val width = size.width.value
    val iconDp = min(height * 0.62f, width * 0.32f).coerceIn(18f, 56f).dp
    val temperatureSp = min(height * 0.55f, width * 0.34f).coerceIn(14f, 44f).sp
    val gapDp = (height * 0.08f).coerceIn(2f, 10f).dp

    // 탭 → 오버레이 액티비티. 런처가 sourceBounds 를 주지 않아도 위젯과 같은 모습으로
    // 닫힐 수 있도록, 이 위젯의 실제 크기(LocalSize)를 함께 넘깁니다.
    val overlayIntent = remember(size, weather.city.key) {
        WeatherOverlayActivity.createIntent(
            context = context,
            cityKey = weather.city.key,
            widgetSize = size,
        )
    }

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(imageProvider = ImageProvider(R.drawable.widget_glass_bg))
            .clickable(actionStartActivity(overlayIntent))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = GlanceModifier.fillMaxSize(),
        ) {
            Image(
                provider = ImageProvider(weather.current.kind.drawableRes),
                contentDescription = weather.current.condition,
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier.size(iconDp),
            )
            Spacer(modifier = GlanceModifier.width(gapDp))
            Text(
                text = "${weather.current.temperature}°",
                style = TextStyle(
                    color = ColorProvider(Color.White),
                    fontSize = temperatureSp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                ),
                maxLines = 1,
            )
        }
    }
}

/** 위젯을 홈 화면에 추가/삭제할 때 Glance 가 알아서 갱신하도록 연결하는 Receiver. */
class WeatherGlanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeatherGlanceWidget()
}
