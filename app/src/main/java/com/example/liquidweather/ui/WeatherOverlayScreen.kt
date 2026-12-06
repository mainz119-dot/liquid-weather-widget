package com.example.liquidweather.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.example.liquidweather.AirGrade
import com.example.liquidweather.DailyForecast
import com.example.liquidweather.HourlyForecast
import com.example.liquidweather.WeatherRepository
import com.example.liquidweather.WeatherSnapshot
import android.view.View
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 위젯을 탭했을 때 열리는 확장 오버레이.
 *
 * - 출발: 위젯이 놓여 있던 화면 좌표([sourceBoundsPx])
 * - 도착: 화면 좌우 16dp 여백의 큰 유리 카드
 * - 그 사이를 spring(dampingRatio = 0.78f, stiffness = 320f) 로 이어 붙입니다.
 *
 * 닫을 때는 위젯 자리로 정확히 돌아가야 합니다. 런처가 [sourceBoundsPx] 를 주지 않으면
 * (또는 빈 값·화면 밖 값을 주면) 엉뚱한 곳으로 이동하지 않고, 카드가 있던 자리에서
 * 0.86배로 줄며 페이드 아웃합니다. 이동하는 경우에도 마지막 구간에서 사라져
 * 홈 화면 위젯과 겹쳐 '두 개'로 보이는 잔상이 남지 않습니다.
 *
 * 카드 안의 내용은 "최종 크기"로 한 번만 배치하고, 카드의 클립 영역만 커지면서
 * 아래쪽 상세 정보가 자연스럽게 드러납니다(글자가 다시 흐르지 않아 모핑이 매끄럽습니다).
 */
@Composable
fun WeatherOverlayScreen(
    weather: WeatherSnapshot,
    sourceBoundsPx: Rect?,
    widgetSize: DpSize? = null,
    refreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onOpenApp: () -> Unit = {},
    onFinish: () -> Unit,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val expand = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }

    // 런처가 넣어 주는 sourceBounds 는 '화면 절대 좌표'이고, 카드 위치는 Compose 로컬 좌표입니다.
    // Compose 루트가 화면에서 시작하는 지점을 실제로 재서 그 차이를 빼야 위젯 자리와 맞습니다.
    // (enableEdgeToEdge / 상태바 인셋 구성이 달라도 자동으로 보정됩니다.)
    var composeOriginPx by remember(view) { mutableStateOf(view.screenLocationPx()) }

    val close: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                // 접힐 때는 살짝 더 빠르게, 위젯 크기까지 정확히 줄어든 뒤 finish()
                expand.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.9f, stiffness = 380f),
                )
                onFinish()
            }
        }
    }

    BackHandler(enabled = true) { close() }

    LaunchedEffect(Unit) {
        expand.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 320f),
        )
    }

    val progress = expand.value.coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                // 첫 레이아웃 뒤 실제 화면 위치로 한 번 더 맞춥니다.
                val origin = view.screenLocationPx()
                if (origin != composeOriginPx) composeOriginPx = origin
            },
    ) {
        val screenWidthPx = constraints.maxWidth.toFloat()
        val screenHeightPx = constraints.maxHeight.toFloat()
        val topInset = WindowInsets.statusBars.getTop(density).toFloat()
        val bottomInset = WindowInsets.navigationBars.getBottom(density).toFloat()

        val marginPx = with(density) { 16.dp.toPx() }
        val targetWidthPx = (screenWidthPx - marginPx * 2f).coerceAtLeast(1f)
        val targetLeft = marginPx
        val targetTop = topInset + marginPx
        val maxHeightPx = (screenHeightPx - targetTop - bottomInset - marginPx).coerceAtLeast(220f)

        var contentHeight by remember { mutableStateOf(0) }
        val endHeightPx = if (contentHeight > 0) contentHeight.toFloat() else maxHeightPx * 0.85f

        // 위젯의 실제 위치(런처가 넣어 주는 sourceBounds)를 Compose 로컬 좌표로 변환합니다.
        // null / 폭·높이 0 / 화면 밖 값이면 믿지 않고 null 로 두어, 엉뚱한 곳으로
        // 줄어들며 원래 위젯과 겹쳐 '두 개'처럼 보이는 일을 막습니다.
        val anchorBounds: Rect? = remember(
            sourceBoundsPx, composeOriginPx, screenWidthPx, screenHeightPx,
        ) {
            sourceBoundsPx
                ?.translate(-composeOriginPx.x.toFloat(), -composeOriginPx.y.toFloat())
                ?.takeIf { rect ->
                    rect.width > 1f && rect.height > 1f &&
                        rect.width <= screenWidthPx * 1.1f &&
                        rect.height <= screenHeightPx * 1.1f &&
                        rect.center.x in 0f..screenWidthPx &&
                        rect.center.y in 0f..screenHeightPx
                }
        }
        val anchored = anchorBounds != null

        val currentLeft = anchorBounds?.let { lerp(it.left, targetLeft, progress) } ?: targetLeft
        val currentTop = anchorBounds?.let { lerp(it.top, targetTop, progress) } ?: targetTop
        val currentWidth = anchorBounds
            ?.let { lerp(it.width, targetWidthPx, progress) }
            ?.coerceAtLeast(1f)
            ?: targetWidthPx
        val currentHeight = anchorBounds
            ?.let { lerp(it.height, endHeightPx, progress) }
            ?.coerceAtLeast(1f)
            ?: endHeightPx
        val cornerRadiusDp = if (anchored) lerp(26f, 32f, progress) else 32f

        // 위젯 자리로 되돌아가는 경우: 도착 직전에 부드럽게 사라져 실제 위젯 위에 겹친
        // 가짜 카드가 남지 않습니다. sourceBounds 가 없으면 이동하지 않고, 카드 중앙을
        // 기준으로 0.86배까지 줄이면서 사라집니다(엉뚱한 곳으로 튀지 않음).
        val cardAlpha = if (anchored && !closing) 1f else smoothstep(0f, 0.45f, progress)
        val cardScale = if (anchored) 1f else lerp(0.86f, 1f, progress)

        // 1) 뒤쪽 스크림 — 뒤에 남아 있는 앱/홈 화면의 글자가 카드 위로 뚫고 나오지 않도록
        //    충분히 어둡게(약 62~80% 불투명) 깝니다. 카드 뒤 텍스트 가독성의 1차 방벽입니다.
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF0A101C).copy(alpha = 0.68f * progress),
                            Color(0xFF090E1A).copy(alpha = 0.74f * progress),
                            Color(0xFF04060D).copy(alpha = 0.82f * progress),
                        ),
                    ),
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { close() },
        )

        // 2) 위젯 자리에서 자라나는 리퀴드 글라스 카드
        Box(
            modifier = Modifier
                .offset { IntOffset(currentLeft.roundToInt(), currentTop.roundToInt()) }
                .size(
                    width = with(density) { currentWidth.toDp() },
                    height = with(density) { currentHeight.toDp() },
                )
                .graphicsLayer {
                    alpha = cardAlpha
                    scaleX = cardScale
                    scaleY = cardScale
                    transformOrigin = TransformOrigin.Center
                }
                .glassSurface(cornerRadiusDp = cornerRadiusDp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { close() },
        ) {
            // 내용은 최종 크기로 배치하고 클립 영역만 키웁니다.
            Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)) {
                Box(
                    modifier = Modifier
                        .requiredWidth(with(density) { targetWidthPx.toDp() })
                        .onSizeChanged { contentHeight = it.height },
                ) {
                    WeatherCardContent(
                        weather = weather,
                        expand = progress,
                        maxHeight = with(density) { maxHeightPx.toDp() },
                        refreshing = refreshing,
                        onRefresh = onRefresh,
                        onOpenApp = onOpenApp,
                    )
                }
            }

            // 축소 상태에서 위젯과 똑같이 보이는 "아이콘 + 기온" 만 먼저 보여 주고 서서히 사라집니다.
            // 아이콘·글자 크기는 위젯 크기에서 계산해, 이동 중에도 위젯과 같은 모습을 유지합니다.
            val heroHeight = widgetSize?.height
                ?: anchorBounds?.let { with(density) { it.height.toDp() } }
                ?: 58.dp
            CompactHero(weather = weather, expand = progress, baseHeight = heroHeight)
        }
    }
}

@Composable
private fun CompactHero(
    weather: WeatherSnapshot,
    expand: Float,
    baseHeight: Dp,
) {
    val heroAlpha = 1f - smoothstep(0.12f, 0.42f, expand)
    if (heroAlpha <= 0.01f) return

    val iconSize = (baseHeight * 0.58f).coerceIn(18.dp, 64.dp)
    val temperatureSp = (baseHeight.value * 0.52f).coerceIn(14f, 48f).sp
    val scale = 1f + 0.16f * expand

    Row(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = heroAlpha
                scaleX = scale
                scaleY = scale
            }
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(weather.current.kind.drawableRes),
            contentDescription = null,
            modifier = Modifier.size(iconSize),
            contentScale = ContentScale.Fit,
        )
        Spacer(Modifier.width(2.dp))
        Text(
            text = "${weather.current.temperature}°",
            fontSize = temperatureSp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
        )
    }
}

@Composable
private fun WeatherCardContent(
    weather: WeatherSnapshot,
    expand: Float,
    maxHeight: Dp,
    refreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onOpenApp: () -> Unit = {},
) {
    val contentAlpha = smoothstep(0.10f, 0.55f, expand)
    val detailAlpha = smoothstep(0.30f, 0.85f, expand)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 18.dp)
            .graphicsLayer { alpha = contentAlpha },
    ) {
        // ── 상단: 아이콘 · 현재 기온 / 지역 · 상태 · 최고최저 ─────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(weather.current.kind.drawableRes),
                contentDescription = weather.current.condition,
                modifier = Modifier.size(lerp(46f, 56f, expand).dp),
                contentScale = ContentScale.Fit,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "${weather.current.temperature}°",
                fontSize = lerp(40f, 52f, expand).sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                letterSpacing = (-1.5).sp,
                maxLines = 1,
            )
            Spacer(Modifier.width(12.dp))
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer { alpha = detailAlpha },
            ) {
                Text(
                    text = weather.city.displayName,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                weather.city.subtitle?.let { subtitle ->
                    Text(
                        text = subtitle,
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.padding(top = 1.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = weather.current.condition,
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.88f),
                    modifier = Modifier.padding(top = 3.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "최고 ${weather.current.high}° · 최저 ${weather.current.low}°",
                    fontSize = 12.sp,
                    color = TextSecondary,
                    modifier = Modifier.padding(top = 2.dp),
                    maxLines = 1,
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        GlassDivider()
        Spacer(Modifier.height(12.dp))

        // ── 새로고침 / 도시 변경 ─────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = detailAlpha },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OverlayAction(
                text = if (refreshing) "↻ 새로고침 중…" else "↻ 새로고침",
                emphasis = false,
                modifier = Modifier.weight(1f),
                onClick = onRefresh,
            )
            OverlayAction(
                text = "📍 도시 변경",
                emphasis = true,
                modifier = Modifier.weight(1f),
                onClick = onOpenApp,
            )
        }

        Spacer(Modifier.height(12.dp))
        GlassDivider()
        Spacer(Modifier.height(14.dp))

        // ── 체감 온도 · 습도 · 강수 확률 ──────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetricCell("체감 온도", "${weather.current.feelsLike}°", Modifier.weight(1f))
            MetricCell("습도", "${weather.current.humidityPercent}%", Modifier.weight(1f))
            MetricCell("강수 확률", "${weather.current.rainProbabilityPercent}%", Modifier.weight(1f))
        }

        // ── 미세먼지 ─────────────────────────────────────────────────────────
        SectionTitle("미세먼지 · 대기질", trailing = weather.airQuality.stationName)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AirQualityCell(
                title = "미세먼지 PM10",
                value = weather.airQuality.pm10,
                grade = weather.airQuality.pm10Grade,
                fraction = weather.airQuality.pm10Fraction,
                available = weather.airQuality.available,
                expand = expand,
                modifier = Modifier.weight(1f),
            )
            AirQualityCell(
                title = "초미세 PM2.5",
                value = weather.airQuality.pm25,
                grade = weather.airQuality.pm25Grade,
                fraction = weather.airQuality.pm25Fraction,
                available = weather.airQuality.available,
                expand = expand,
                modifier = Modifier.weight(1f),
            )
        }

        // ── 시간대별 ─────────────────────────────────────────────────────────
        SectionTitle("시간대별 예보")
        HourlyStrip(weather.hourly)

        // ── 주간 ────────────────────────────────────────────────────────────
        SectionTitle("주간 날씨")
        DailyList(weather.daily)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "현지 ${weather.localTimeLabel}",
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.62f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (weather.fromCache) "저장된 값 · 연결 대기" else "다시 누르면 접혀요 ▴",
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.68f),
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 구성 요소
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun MetricCell(label: String, value: String, modifier: Modifier = Modifier) {
    GlassSubCard(modifier) {
        Text(text = label, fontSize = 11.sp, color = TextSecondary)
        Text(
            text = value,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun AirQualityCell(
    title: String,
    value: Int,
    grade: AirGrade,
    fraction: Float,
    available: Boolean,
    expand: Float,
    modifier: Modifier = Modifier,
) {
    val tint = grade.tint()
    GlassSubCard(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = title, fontSize = 11.sp, color = TextSecondary)
            Text(
                text = if (available) grade.label else "정보 없음",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (available) tint else Color.White.copy(alpha = 0.55f),
                modifier = Modifier
                    .clip(CircleShape)
                    .background((if (available) tint else Color.White).copy(alpha = 0.22f))
                    .border(1.dp, (if (available) tint else Color.White).copy(alpha = 0.45f), CircleShape)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
        Row(
            modifier = Modifier.padding(top = 4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = if (available) "$value" else "—",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(
                text = if (available) "µg/m³" else "",
                fontSize = 11.sp,
                color = TextSecondary,
                modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .height(6.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.18f)),
        ) {
            if (available) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth((fraction * expand).coerceIn(0f, 1f))
                        .clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(tint.copy(alpha = 0.85f), tint))),
                )
            }
        }
    }
}

/** 오버레이 카드 안의 "새로고침 / 도시 변경" 알약 버튼. */
@Composable
private fun OverlayAction(
    text: String,
    emphasis: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(Color.White.copy(alpha = if (emphasis) 0.22f else 0.12f))
            .border(
                1.dp,
                Color.White.copy(alpha = if (emphasis) 0.42f else 0.24f),
                RoundedCornerShape(13.dp),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.95f),
        )
    }
}

@Composable
private fun HourlyStrip(hourly: List<HourlyForecast>) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            // 가로 스크롤 영역을 누를 때 카드가 접히지 않도록 탭만 소비합니다.
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(count = hourly.size) { index ->
            HourCell(hourly[index])
        }
    }
}

@Composable
private fun HourCell(item: HourlyForecast) {
    Column(
        modifier = Modifier
            .width(64.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = if (item.isNow) 0.20f else 0.08f))
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = if (item.isNow) 0.38f else 0.14f),
                shape = RoundedCornerShape(14.dp),
            )
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = item.label,
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        Image(
            painter = painterResource(item.kind.drawableRes),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            contentScale = ContentScale.Fit,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (item.rainProbability > 0) "${item.rainProbability}%" else "—",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = RainBlue,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "${item.temperature}°",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}

@Composable
private fun DailyList(daily: List<DailyForecast>) {
    val lowest = daily.minOfOrNull { it.low } ?: 0
    val highest = daily.maxOfOrNull { it.high } ?: 1
    val span = (highest - lowest).coerceAtLeast(1).toFloat()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        daily.forEach { day ->
            DayRow(
                day = day,
                leftFraction = ((day.low - lowest) / span).coerceIn(0f, 1f),
                widthFraction = ((day.high - day.low) / span).coerceIn(0.12f, 1f),
            )
        }
    }
}

@Composable
private fun DayRow(day: DailyForecast, leftFraction: Float, widthFraction: Float) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = day.label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            modifier = Modifier.width(34.dp),
        )
        Image(
            painter = painterResource(day.kind.drawableRes),
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            contentScale = ContentScale.Fit,
        )
        Text(
            text = "${day.rainProbability}%",
            fontSize = 11.sp,
            color = RainBlue,
            textAlign = TextAlign.End,
            modifier = Modifier.width(40.dp),
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${day.low}°",
                fontSize = 12.sp,
                color = TextSecondary,
                textAlign = TextAlign.End,
                modifier = Modifier.width(26.dp),
            )
            Spacer(Modifier.width(6.dp))
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f)),
            ) {
                Box(
                    modifier = Modifier
                        .offset(x = maxWidth * leftFraction)
                        .width((maxWidth * widthFraction).coerceAtLeast(6.dp))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(CoolBlue, WarmAmber))),
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = "${day.high}°",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.End,
                modifier = Modifier.width(28.dp),
            )
        }
    }
}

@Composable
private fun SectionTitle(title: String, trailing: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = 0.70f),
            letterSpacing = 0.4.sp,
        )
        if (trailing != null) {
            Text(
                text = trailing,
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.58f),
            )
        }
    }
}

@Composable
private fun GlassDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Color.White.copy(alpha = 0.18f)),
    )
}

@Composable
private fun GlassSubCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.11f))
            .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        content = content,
    )
}

/**
 * 리퀴드 글라스 표면(다크 틴트): 불투명도 85~90% 의 짙은 네이비 유리 바탕 위에
 * 상단 화이트 광택과 1dp 스펙큘러 테두리를 얹어, 유리 질감은 살리면서
 * 카드 뒤에 비치는 글자가 내용과 겹쳐 보이지 않게 합니다.
 * (홈 화면의 실제 블러는 Activity 창에서 처리하고, 여기서는 유리 질감만 그립니다.)
 */
@Composable
private fun Modifier.glassSurface(cornerRadiusDp: Float): Modifier {
    val density = LocalDensity.current
    val shape = RoundedCornerShape(with(density) { cornerRadiusDp.toDp() })
    val radiusPx = with(density) { cornerRadiusDp.dp.toPx() }
    val strokeWidth = with(density) { 1.dp.toPx() }

    return this
        .clip(shape)
        .drawWithContent {
            // 1) 다크 리퀴드 글라스 바탕 (약 85~90% 불투명)
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xE6121B2E),
                        Color(0xD91B263B),
                        Color(0xE6111726),
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
                cornerRadius = CornerRadius(radiusPx, radiusPx),
            )
            // 2) 상단 화이트 광택(유리 반사)
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.18f),
                        Color.White.copy(alpha = 0.04f),
                        Color.Transparent,
                    ),
                    startY = 0f,
                    endY = size.height.coerceAtLeast(1f) * 0.55f,
                ),
                cornerRadius = CornerRadius(radiusPx, radiusPx),
            )
            drawRoundRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.20f), Color.Transparent),
                    center = Offset(size.width * 0.22f, 0f),
                    radius = size.width.coerceAtLeast(1f) * 0.95f,
                ),
                cornerRadius = CornerRadius(radiusPx, radiusPx),
            )
            drawContent()
            // 3) 얇은 유리 테두리
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.35f),
                        Color.White.copy(alpha = 0.12f),
                        Color.White.copy(alpha = 0.35f),
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
                cornerRadius = CornerRadius(radiusPx, radiusPx),
                style = Stroke(width = strokeWidth),
            )
        }
}

// ─────────────────────────────────────────────────────────────────────────────
// 도우미
// ─────────────────────────────────────────────────────────────────────────────

private val TextSecondary = Color.White.copy(alpha = 0.74f)
private val RainBlue = Color(0xFF7DD3FC)
private val CoolBlue = Color(0xFF60A5FA)
private val WarmAmber = Color(0xFFFBBF24)

private fun AirGrade.tint(): Color = when (this) {
    AirGrade.GOOD -> Color(0xFF60A5FA)
    AirGrade.MODERATE -> Color(0xFF34D399)
    AirGrade.BAD -> Color(0xFFFBBF24)
    AirGrade.VERY_BAD -> Color(0xFFFB7185)
}

/** Compose 루트 View 가 화면에서 시작하는 지점(절대 px). sourceBounds 변환에 사용. */
private fun View.screenLocationPx(): IntOffset {
    val location = IntArray(2)
    getLocationOnScreen(location)
    return IntOffset(location[0], location[1])
}

/** 0..1 사이를 부드럽게 보간(양 끝에서 미분이 0). 등장/퇴장 페이드에 사용. */
private fun smoothstep(edge0: Float, edge1: Float, value: Float): Float {
    if (edge1 <= edge0) return if (value < edge0) 0f else 1f
    val t = ((value - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

@Preview(widthDp = 400, heightDp = 880, showBackground = true, backgroundColor = 0xFF120E2A)
@Composable
private fun WeatherCardPreview() {
    LiquidWeatherTheme {
        Box(Modifier.fillMaxSize().background(Color(0xFF1E1B4B))) {
            WeatherCardContent(
                weather = WeatherRepository.sampleSnapshot(
                    com.example.liquidweather.WeatherCity.place(
                        name = "화성 동탄",
                        latitude = 37.1634,
                        longitude = 127.1132,
                        country = "대한민국",
                        admin1 = "경기도",
                        timezone = "Asia/Seoul",
                    ),
                ),
                expand = 1f,
                maxHeight = 1000.dp,
            )
        }
    }
}
