package com.example.mbaanalysis.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.mbaanalysis.MainActivity
import com.example.mbaanalysis.R
import com.example.mbaanalysis.data.preferences.UserPreferencesRepository
import com.example.mbaanalysis.widget.ExecutiveKpiWidget
import java.util.concurrent.TimeUnit

const val RETENTION_CHANNEL_ID = "clv_retention_alerts"
const val RETENTION_NOTIFICATION_ID = 3001
const val EXTRA_OPEN_VIP_TARGETS = "open_vip_targets"
const val EXTRA_INSPECT_CUSTOMER_ID = "inspect_customer_id"

/**
 * Periodic / on-demand WorkManager CoroutineWorker that refreshes the Glance KPI widget
 * and posts a high-priority Retention Alert notification with quick actions
 * ("Mark Contacted" and "Open VIP Queue").
 */
class RetentionAlertWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefsRepo = UserPreferencesRepository(applicationContext)
        val kpis = prefsRepo.readCachedKpis()

        // Keep Glance home widget synchronized during background work
        runCatching { ExecutiveKpiWidget.pushUpdate(applicationContext, kpis) }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return Result.success()
        }

        ensureChannel(applicationContext)

        val openVipIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_VIP_TARGETS, true)
            if (kpis.topVipCustomerId.isNotBlank()) {
                putExtra(EXTRA_INSPECT_CUSTOMER_ID, kpis.topVipCustomerId)
            }
        }
        val openPending = PendingIntent.getActivity(
            applicationContext,
            101,
            openVipIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (kpis.vipAtRiskCount > 0) {
            "${kpis.vipAtRiskCount} VIP At-Risk Accounts Need Retention Action"
        } else {
            "CLV & Churn Executive Digest"
        }
        val body = if (kpis.topVipCustomerId.isNotBlank()) {
            "Top priority: ${kpis.topVipCustomerId} (${kpis.topVipRiskFormatted} churn risk, ${kpis.topVipAtRiskFormatted} at risk). Portfolio risk: ${kpis.revenueAtRiskFormatted}."
        } else {
            "Portfolio Revenue at Risk: ${kpis.revenueAtRiskFormatted} • Projected Net Saved: ${kpis.netSavedFormatted}."
        }

        val builder = NotificationCompat.Builder(applicationContext, RETENTION_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .addAction(0, "Open VIP Queue", openPending)

        if (kpis.topVipCustomerId.isNotBlank()) {
            val markIntent = Intent(applicationContext, RetentionAlertActionReceiver::class.java).apply {
                action = ACTION_MARK_CONTACTED
                putExtra(EXTRA_ACTION_CUSTOMER_ID, kpis.topVipCustomerId)
            }
            val markPending = PendingIntent.getBroadcast(
                applicationContext,
                102,
                markIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Mark Contacted", markPending)
        }

        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(RETENTION_NOTIFICATION_ID, builder.build())
        }
        return Result.success()
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            RETENTION_CHANNEL_ID,
            "VIP Retention Alerts",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Scheduled reminders for uncontacted high-CLV churn risks"
        }
        manager.createNotificationChannel(channel)
    }
}

object RetentionAlertScheduler {
    private const val PERIODIC_WORK_NAME = "clv_retention_daily_digest"

    fun scheduleDailyDigest(context: Context) {
        val req = PeriodicWorkRequestBuilder<RetentionAlertWorker>(24, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            req,
        )
    }

    fun cancelDailyDigest(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK_NAME)
    }

    fun triggerImmediateDigest(context: Context) {
        val req = OneTimeWorkRequestBuilder<RetentionAlertWorker>().build()
        WorkManager.getInstance(context).enqueue(req)
    }
}
