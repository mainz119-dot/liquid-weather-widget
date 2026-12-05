package com.example.liquidweather

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.updateAll
import com.example.liquidweather.ui.LiquidWeatherTheme
import kotlinx.coroutines.launch

/**
 * 앱을 열면 보이는 안내 화면.
 * 위젯 추가 방법을 알려 주고, 확장 오버레이를 바로 미리 볼 수 있게 합니다.
 */
class MainActivity : ComponentActivity() {

    /**
     * 화면이 다시 앞으로 나올 때마다(= 오버레이에서 돌아올 때) 증가하는 신호.
     * 확장 오버레이가 떠 있는 동안 이 화면의 안내 문구가 비쳐 보이지 않도록 깔아 둔
     * 커튼을 걷는 데 씁니다.
     */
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
    var cityKey by remember { mutableStateOf(WeatherPreferences.cityKey(context)) }

    // 확장 오버레이로 넘어가는 동안에는 이 화면 위에 어두운 커튼을 덮어,
    // 뒤에 있는 제목·버튼·안내 문구가 유리 카드 위로 비쳐 보이지 않게 합니다.
    val curtain = remember { Animatable(0f) }

    LaunchedEffect(resumeTick) {
        // 오버레이에서 돌아왔으면(또는 화면이 다시 보이면) 커튼을 걷습니다.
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
                .padding(horizontal = 22.dp, vertical = 28.dp),
        ) {
            Text(
                text = "리퀴드 글라스 날씨",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(
                text = "홈 화면 위젯은 아이콘과 지금 기온만 담았습니다.\n위젯을 탭하면 위젯 자리에서 유리 카드가 스프링으로 펼쳐져요.",
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.72f),
                modifier = Modifier.padding(top = 8.dp),
                lineHeight = 21.sp,
            )

            Spacer(Modifier.height(28.dp))

            Text(
                text = "지역",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.6f),
            )
            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WeatherRepository.cities.forEach { city ->
                    CityChip(
                        label = city.displayName,
                        selected = city.key == cityKey,
                        onClick = {
                            cityKey = city.key
                            WeatherPreferences.setCityKey(context, city.key)
                            scope.launch { WeatherGlanceWidget().updateAll(context) }
                        },
                    )
                }
            }

            Spacer(Modifier.height(28.dp))

            Button(
                onClick = {
                    // 잠깐 어둡게 덮어 뒤쪽 문구를 감춘 뒤, 카드가 자라나는 오버레이를 띄웁니다.
                    scope.launch {
                        curtain.animateTo(1f, tween(140))
                        context.startActivity(
                            WeatherOverlayActivity.createIntent(context, cityKey),
                        )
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
                onClick = { scope.launch { WeatherGlanceWidget().updateAll(context) } },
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

            Spacer(Modifier.height(30.dp))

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

            Spacer(Modifier.height(16.dp))

            Text(
                text = "• 실시간 배경 블러는 Android 12(API 31)+ 와 블러를 지원하는 런처에서 동작합니다.\n" +
                    "• 데이터는 WeatherRepository 의 샘플(대구 달서구/화성 동탄)이며, USE_LIVE_DATA 를 켜면 Open-Meteo 실시간 값으로 바뀝니다.",
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.5f),
                lineHeight = 17.sp,
            )
        }

        // 확장 오버레이가 떠 있는 동안( curtain 0→1 ) 이 화면을 덮는 커튼.
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(Color(0xFF05070E).copy(alpha = 0.94f * curtain.value)),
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
            .padding(18.dp),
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
