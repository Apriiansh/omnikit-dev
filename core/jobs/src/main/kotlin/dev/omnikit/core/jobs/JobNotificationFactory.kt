package dev.omnikit.core.jobs

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class JobNotificationFactory
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        fun ensureChannel() {
            val channel =
                NotificationChannel(
                    CHANNEL_ID,
                    "Background jobs",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Shows progress for active Omnikit jobs"
                }
            notificationManager.createNotificationChannel(channel)
        }

        fun createForegroundInfo(
            jobId: String,
            title: String,
            progress: JobProgress,
        ): ForegroundInfo {
            ensureChannel()
            val notificationId = jobId.hashCode()
            val percent =
                progress.fraction
                    ?.coerceIn(0f, 1f)
                    ?.times(100)
                    ?.roundToInt()
            val contentText =
                when {
                    progress.label != null -> progress.label
                    percent != null -> "$percent%"
                    else -> "Processing"
                }

            val notification =
                NotificationCompat
                    .Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_download)
                    .setContentTitle(title)
                    .setContentText(contentText)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setProgress(100, percent ?: 0, percent == null)
                    .build()

            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ForegroundInfo(
                    notificationId,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                ForegroundInfo(notificationId, notification)
            }
        }

        private companion object {
            const val CHANNEL_ID = "omnikit_jobs"
        }
    }
