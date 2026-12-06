package com.example.liquidweather

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * 30분마다 위젯을 새로 그리는 작업.
 *
 * 앱을 한 번 열어 두면(또는 위젯을 한 번 놓으면) 홈 화면 위젯이 스스로 최신 날씨를 받아 둡니다.
 * 배터리를 아끼기 위해 WorkManager 가 기기 상태에 맞춰 실행 시점을 조정합니다.
 */
class WeatherRefreshWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val refreshed = runCatching {
            WeatherRepository.snapshot(context = applicationContext, force = true)
            WeatherGlanceWidget().updateAll(applicationContext)
        }
        return if (refreshed.isSuccess) Result.success() else Result.retry()
    }

    companion object {
        private const val UNIQUE_NAME = "liquid_weather_widget_refresh"
        private const val INTERVAL_MINUTES = 30L

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<WeatherRefreshWorker>(
                INTERVAL_MINUTES,
                TimeUnit.MINUTES,
            )
                .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.MINUTES)
                .build()

            runCatching {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request,
                )
            }
        }
    }
}

/** 앱이 시작될 때 30분 주기 갱신을 한 번 등록합니다. 등록은 중복되어도 하나만 유지됩니다. */
class LiquidWeatherApp : android.app.Application() {
    override fun onCreate() {
        super.onCreate()
        WeatherRefreshWorker.schedule(this)
    }
}
