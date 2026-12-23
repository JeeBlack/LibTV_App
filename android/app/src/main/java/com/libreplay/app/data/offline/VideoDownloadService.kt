package com.libreplay.app.data.offline

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Scheduler
import com.libreplay.app.MainActivity
import com.libreplay.app.R

/**
 * Media3 原生离线下载前台服务：
 * - 复用 OfflineCacheManager 单例中的 DownloadManager 与 SimpleCache；
 * - 使用 IMPORTANCE_LOW 静默进度通知栏，不响铃、不震动、不弹窗打扰用户。
 */
@OptIn(UnstableApi::class)
class VideoDownloadService : DownloadService(
    FOREGROUND_NOTIFICATION_ID,
    DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL,
    CHANNEL_ID,
    R.string.download_channel_name,
    R.string.download_channel_description
) {

    private var notificationHelper: DownloadNotificationHelper? = null

    override fun getDownloadManager(): DownloadManager {
        return OfflineCacheManager.getDownloadManager(applicationContext)
    }

    override fun getScheduler(): Scheduler? = null

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int
    ): Notification {
        val helper = notificationHelper ?: DownloadNotificationHelper(this, CHANNEL_ID).also {
            notificationHelper = it
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return helper.buildProgressNotification(
            /* context = */ this,
            /* smallIcon = */ R.drawable.ic_stat_download,
            /* contentIntent = */ contentIntent,
            /* message = */ null,
            /* downloads = */ downloads,
            /* notMetRequirements = */ notMetRequirements
        )
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        runCatching { OfflineCacheManager.getDownloadManager(applicationContext).pauseDownloads() }
        stopSelf(startId)
    }

    companion object {
        private const val FOREGROUND_NOTIFICATION_ID = 1001
        const val CHANNEL_ID = "libreplay_offline_downloads"
    }
}
