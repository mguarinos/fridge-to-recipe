package com.mguarinos.fridgetorecipe.model

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.SystemClock
import android.text.format.Formatter
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mguarinos.fridgetorecipe.R

private const val CHANNEL_ID = "model-transfer"
private const val UPDATE_INTERVAL_MS = 500L

/** A long-running foreground worker that publishes progress to WorkManager and a notification. */
abstract class TransferWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private var lastUpdate = 0L
    private var lastPhase: TransferPhase? = null
    private var lastModelId: String? = null

    protected abstract val notificationTitle: Int

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(null, TransferPhase.TRANSFERRING, 0, 0)

    /** Throttled, except when the phase or the model changes. */
    protected suspend fun report(spec: ModelSpec?, phase: TransferPhase, bytes: Long, total: Long) {
        val now = SystemClock.elapsedRealtime()
        val changed = phase != lastPhase || spec?.id != lastModelId
        if (!changed && now - lastUpdate < UPDATE_INTERVAL_MS) return
        lastUpdate = now
        lastPhase = phase
        lastModelId = spec?.id
        setProgress(
            workDataOf(
                ModelWork.KEY_MODEL_ID to spec?.id,
                ModelWork.KEY_PHASE to phase.name,
                ModelWork.KEY_BYTES to bytes,
                ModelWork.KEY_TOTAL to total
            )
        )
        // Android refuses to start a foreground service from the background; the work still runs without it.
        runCatching { setForeground(foregroundInfo(spec, phase, bytes, total)) }
    }

    private fun foregroundInfo(spec: ModelSpec?, phase: TransferPhase, bytes: Long, total: Long) = ForegroundInfo(
        id.hashCode(),
        notification(spec, phase, bytes, total),
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
    )

    private fun notification(spec: ModelSpec?, phase: TransferPhase, bytes: Long, total: Long): Notification {
        val context = applicationContext
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.model_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = context.getString(R.string.model_channel_description) }
        )
        val percent = if (total > 0) (bytes * 100 / total).toInt() else 0
        val text = if (total > 0) {
            val template = if (phase == TransferPhase.VERIFYING) {
                R.string.model_notification_verifying
            } else {
                R.string.model_notification_progress
            }
            context.getString(
                template,
                Formatter.formatShortFileSize(context, bytes),
                Formatter.formatShortFileSize(context, total),
                percent
            )
        } else {
            context.getString(R.string.model_notification_preparing)
        }
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            val intent = it.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        }
        val title = context.getString(notificationTitle)
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(spec?.let { "$title · ${context.getString(it.displayNameRes)}" } ?: title)
            .setContentText(text)
            .setProgress(100, percent, total <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                context.getString(R.string.model_notification_cancel),
                WorkManager.getInstance(context).createCancelPendingIntent(id)
            )
            .build()
    }
}
