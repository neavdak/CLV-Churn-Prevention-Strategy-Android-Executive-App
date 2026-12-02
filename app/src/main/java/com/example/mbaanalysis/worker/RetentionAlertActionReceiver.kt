package com.example.mbaanalysis.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.room.Room
import com.example.mbaanalysis.data.local.AppDatabase
import com.example.mbaanalysis.data.local.CampaignActionEntity
import com.example.mbaanalysis.model.CampaignStatus
import com.example.mbaanalysis.model.DatasetType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

const val ACTION_MARK_CONTACTED = "com.example.mbaanalysis.action.MARK_CONTACTED"
const val EXTRA_ACTION_CUSTOMER_ID = "extra_action_customer_id"

/**
 * Handles the "Mark Contacted" quick-action button on Retention Alert notifications
 * without requiring the user to open the full app UI.
 */
class RetentionAlertActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_MARK_CONTACTED) return
        val customerId = intent.getStringExtra(EXTRA_ACTION_CUSTOMER_ID) ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "mba_clv_churn.db",
                ).fallbackToDestructiveMigration(dropAllTables = true).build()
                db.analyticsDao().upsertCampaignAction(
                    CampaignActionEntity(
                        datasetKey = DatasetType.TELCO.name,
                        customerId = customerId,
                        status = CampaignStatus.CONTACTED.name,
                        note = "Marked contacted from notification",
                    )
                )
                db.close()
                NotificationManagerCompat.from(context).cancel(RETENTION_NOTIFICATION_ID)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
