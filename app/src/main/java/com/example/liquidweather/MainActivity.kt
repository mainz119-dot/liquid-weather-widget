package com.example.liquidweather

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.updateAll
import com.example.liquidweather.ui.LiquidWeatherTheme
import kotlinx.coroutines.launch

/**
 * 앱을 열면 보이는 화면.
 *
 * - 위쪽 카드: 지금 고른 도시의 실시간 날씨와 '현지 시각'(도시 시간대 기준)
 * - 📍 현재 위치 / 🔄 새로고침
 * - 🔍 도시 검색: 전 세계 도시를 한국어·영어로 검색해 바로 고를 수 있습니다.
 * - 최근 본 도시 칩으로 빠르게 전환
 */
class MainActivity : ComponentActivity() {

    private var resumeTick by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LiquidWeatherTheme {
                HomeScreen(resumeTick = resumeTick)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }
}

@Composable
private fun HomeScreen(resumeTick: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var city by remember { mutableStateOf(WeatherPreferences.selectedCity(context)) }
    var snapshot by remember { mutableStateOf(WeatherRepository.quickSnapshot(context, city)) }
    var refreshing by remember { mutableStateOf(false) }
    var refreshTick by remember { mutableIntStateOf(0) }

    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<CityResult>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchDone by remember { mutableStateOf(false) }

    var recents by remember { mutableStateOf(WeatherPreferences.recentCities(context)) }
    var message by remember { mutableStateOf<String?>(null) }

    // 선택한 도시가 바뀌거나 새로고침을 누르면 실시간 값을 받아 옵니다.
    LaunchedEffect(city.key, refreshTick) {
        refreshing = true
        snapshot = WeatherRepository.snapshot(context, city, force = refreshTick > 0)
        refreshing = false
        // 새 값을 저장한 뒤에 위젯을 다시 그립니다(위젯은 저장된 값을 읽습니다).
        runCatching { WeatherGlanceWidget().updateAll(context) }
    }

    val selectCity: (WeatherCity) -> Unit = { picked ->
        city = picked
        snapshot = WeatherRepository.quickSnapshot(context, picked)
        WeatherPreferences.setSelectedCity(context, picked)
        recents = WeatherPreferences.recentCities(context)
        results = emptyList()
        searchDone = false
        query = ""
        message = null
        refreshTick++
    }

    val useCurrentLocation: () -> Unit = {
        if (!DeviceLocation.hasPermission(context)) {
            message = "위치 권한을 허용하면 지금 있는 곳의 날씨를 보여 드려요."
        } else {
            scope.launch {
                refreshing = true
                val located = DeviceLocation.currentCity(context)
                refreshing = false
                if (located == null) {
                    message = "위치를 확인하지 못했어요. 고른 도시를 그대로 보여 드립니다."
                } else {
                    selectCity(located)
                }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            useCurrentLocation()
        } else {
            message = "위치 권한이 없어 지금 고른 도시를 그대로 보여 드립니다. 필요할 때 다시 켜면 됩니다."
        }
    }

    val requestLocation: () -> Unit = {
        message = null
        if (DeviceLocation.hasPermission(context)) {
            useCurrentLocation()
        } else {
            permissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
    }

    val runSearch: () -> Unit = {
        val text = query.trim()
        if (text.isNotEmpty()) {
            focusManager.clearFocus()
            scope.launch {
                searching = true
                searchDone = false
                results = CitySearch.search(context, text)
                searching = false
                searchDone = true
            }
        }
    }

    // 확장 오버레이로 넘어가는 동안 화면을 덮는 커튼 (기존 동작 유지)
    val curtain = remember { Animatable(0f) }
    LaunchedEffect(resumeTick) {
        if (curtain.value > 0f) curtain.animateTo(0f, tween(200))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF1E1B4B), Color(0xFF0F172A), Color(0xFF04121F)),
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
        ) {
            Text(
                text = "리퀴드 글라스 날씨",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(
                text = "홈 화면 위젯은 아이콘과 지금 기온만 담았습니다.\n탭하면 위젯 자리에서 유리 카드가 펼쳐져요.",
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.68f),
                modifier = Modifier.padding(top = 6.dp),
                lineHeight = 19.sp,
            )

            Spacer(Modifier.height(18.dp))

            CurrentWeatherCard(
                city = city,
                snapshot = snapshot,
                refreshing = refreshing,
            )

            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionPill(
                    text = if (city.isCurrentLocation) "📍 현재 위치 사용 중" else "📍 현재 위치",
                    selected = city.isCurrentLocation,
                    modifier = Modifier.weight(1f),
                    onClick = requestLocation,
                )
                ActionPill(
                    text = if (refreshing) "↻ 새로고침 중" else "↻ 새로고침",
                    selected = false,
                    modifier = Modifier.weight(1f),
                    onClick = { refreshTick++ },
                )
            }

            message?.let { text ->
                Text(
                    text = text,
                    fontSize = 11.sp,
                    color = Color(0xFF7DD3FC),
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(top = 8.dp, start = 2.dp),
                )
            }

            Spacer(Modifier.height(20.dp))

            Text(
                text = "도시 검색",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.62f),
            )
            Row(
                modifier = Modifier.padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                        cursorBrush = SolidColor(Color(0xFF7DD3FC)),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            if (query.isEmpty()) {
                                Text(
                                    text = "도시 이름 (예: 도쿄, 뉴욕, 동탄)",
                                    fontSize = 14.sp,
                                    color = Color.White.copy(alpha = 0.45f),
                                )
                            }
                            inner()
                        },
                    )
                }
                Button(
                    onClick = runSearch,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF7DD3FC),
                        contentColor = Color(0xFF06121F),
                        disabledContainerColor = Color.White.copy(alpha = 0.15f),
                    ),
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    modifier = Modifier.height(46.dp),
                ) {
                    Text(if (searching) "검색 중" else "검색", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (searching) {
                Row(
                    modifier = Modifier.padding(top = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = Color(0xFF7DD3FC),
                        strokeWidth = 2.dp,
                    )
                    Text(
                        text = "전 세계 도시를 찾는 중…",
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.6f),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }

            if (results.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                GlassPanel {
                    results.forEachIndexed { index, result ->
                        SearchResultRow(
                            result = result,
                            onClick = {
                                focusManager.clearFocus()
                                selectCity(result.toCity())
                            },
                        )
                        if (index != results.lastIndex) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(Color.White.copy(alpha = 0.10f)),
                            )
                        }
                    }
                }
            } else if (searchDone && !searching) {
                Text(
                    text = "검색 결과가 없습니다. 영어 이름(예: Dongtan)으로도 찾아보세요.",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.padding(top = 10.dp, start = 2.dp),
                )
            }

            if (recents.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "최근 본 도시",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.62f),
                )
                Row(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    recents.forEach { recent ->
                        CityChip(
                            label = if (recent.isCurrentLocation) "📍 ${recent.displayName}" else recent.displayName,
                            selected = recent.key == city.key,
                            onClick = { selectCity(recent) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            Button(
                onClick = {
                    scope.launch {
                        curtain.animateTo(1f, tween(140))
                        context.startActivity(WeatherOverlayActivity.createIntent(context, city.key))
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White.copy(alpha = 0.18f),
                    contentColor = Color.White,
                ),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text("확장 화면 미리보기", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }

            Button(
                onClick = { scope.launch { runCatching { WeatherGlanceWidget().updateAll(context) } } },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White.copy(alpha = 0.08f),
                    contentColor = Color.White.copy(alpha = 0.85f),
                ),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .height(48.dp),
            ) {
                Text("홈 화면 위젯 다시 그리기", fontSize = 14.sp)
            }

            Spacer(Modifier.height(26.dp))

            GlassPanel {
                Text(
                    text = "홈 화면에 위젯 놓기",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                Instruction("01", "홈 화면 빈 곳을 길게 누릅니다.")
                Instruction("02", "위젯 → '리퀴드 글라스 날씨'를 고릅니다.")
                Instruction("03", "2×1 칸에 놓으면 아이콘과 기온만 딱 맞춰 보입니다.")
                Instruction("04", "탭하면 상세 카드가 펼쳐지고, 다시 탭하면 접힙니다.")
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = "• 날씨는 Open-Meteo 실시간 예보, 대기질은 Open-Meteo Air Quality(전 지구 PM10·PM2.5)입니다.\n" +
                    "• 요일과 시간은 선택한 도시의 시간대(timezone) 기준으로 표시됩니다.\n" +
                    "• 위젯은 30분마다 스스로 갱신되고, 도시를 바꾸면 즉시 다시 그려집니다.\n" +
                    "• 실시간 배경 블러는 Android 12(API 31)+ 와 블러를 지원하는 런처에서 동작합니다.",
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.48f),
                lineHeight = 17.sp,
            )

            Spacer(Modifier.height(20.dp))
        }

        Box(
            modifier = Modifier
                .matchParentSize()
                .background(Color(0xFF05070E).copy(alpha = 0.94f * curtain.value)),
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 구성 요소
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun CurrentWeatherCard(
    city: WeatherCity,
    snapshot: WeatherSnapshot,
    refreshing: Boolean,
) {
    GlassPanel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = city.displayName,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = city.subtitle ?: if (city.isCurrentLocation) "지금 있는 곳" else "",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = if (city.isCurrentLocation) "GPS" else "선택 도시",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF7DD3FC),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xFF7DD3FC).copy(alpha = 0.16f))
                    .border(1.dp, Color(0xFF7DD3FC).copy(alpha = 0.4f), CircleShape)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }

        Row(
            modifier = Modifier.padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(snapshot.current.kind.drawableRes),
                contentDescription = snapshot.current.condition,
                modifier = Modifier.size(40.dp),
                contentScale = ContentScale.Fit,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "${snapshot.current.temperature}°",
                fontSize = 38.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                letterSpacing = (-1).sp,
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = snapshot.current.condition,
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.86f),
                )
                Text(
                    text = "최고 ${snapshot.current.high}° · 최저 ${snapshot.current.low}°",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            if (refreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Color.White.copy(alpha = 0.7f),
                    strokeWidth = 2.dp,
                )
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.14f)),
        )

        Text(
            text = "현지 ${snapshot.localTimeLabel}",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.88f),
            modifier = Modifier.padding(top = 10.dp),
        )
        Text(
            text = "${snapshot.timezoneLabel} · ${snapshot.updatedLabel}",
            fontSize = 10.sp,
            color = Color.White.copy(alpha = 0.52f),
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun SearchResultRow(result: CityResult, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("🌐", fontSize = 15.sp)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp),
        ) {
            Text(
                text = result.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (result.subtitle.isNotBlank()) {
                Text(
                    text = result.subtitle,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = "선택",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF7DD3FC),
        )
    }
}

@Composable
private fun ActionPill(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = if (selected) 0.24f else 0.09f))
            .border(
                1.dp,
                Color.White.copy(alpha = if (selected) 0.5f else 0.18f),
                RoundedCornerShape(14.dp),
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = if (selected) 1f else 0.82f),
        )
    }
}

@Composable
private fun CityChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (selected) 0.26f else 0.10f))
            .border(1.dp, Color.White.copy(alpha = if (selected) 0.55f else 0.20f), CircleShape)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = if (selected) 1f else 0.75f),
        )
    }
}

@Composable
private fun GlassPanel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.09f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(20.dp))
            .padding(16.dp),
        content = content,
    )
}

@Composable
private fun Instruction(number: String, text: String) {
    Row(
        modifier = Modifier.padding(top = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = number,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF7DD3FC),
            modifier = Modifier.width(26.dp),
        )
        Text(
            text = text,
            fontSize = 13.sp,
            color = Color.White.copy(alpha = 0.8f),
            lineHeight = 19.sp,
        )
    }
}
