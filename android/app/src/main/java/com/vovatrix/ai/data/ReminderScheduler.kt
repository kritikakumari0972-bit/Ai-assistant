package com.vovatrix.ai.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

data class ReminderRecord(
    val id: String,
    val title: String,
    val dueAt: Long
)

class ReminderStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("vovatrix_reminders", Context.MODE_PRIVATE)

    @Synchronized
    fun all(): List<ReminderRecord> {
        return try {
            val array = JSONArray(prefs.getString("reminders_v1", "[]") ?: "[]")
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val title = item.optString("title").trim()
                    if (title.isNotBlank()) {
                        add(
                            ReminderRecord(
                                item.optString("id"),
                                title,
                                item.optLong("dueAt")
                            )
                        )
                    }
                }
            }.sortedBy { it.dueAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun schedule(title: String, delayMinutes: Long): ReminderRecord {
        require(delayMinutes in 1L..10080L) { "Choose a reminder from 1 minute to 7 days." }
        val clean = title.trim().take(180)
        require(clean.isNotBlank()) { "Reminder title cannot be empty." }

        val record = ReminderRecord(
            id = UUID.randomUUID().toString(),
            title = clean,
            dueAt = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(delayMinutes)
        )
        save(all() + record)

        val data = Data.Builder()
            .putString(ReminderWorker.KEY_ID, record.id)
            .putString(ReminderWorker.KEY_TITLE, record.title)
            .build()
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInputData(data)
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .addTag("vovatrix-reminders")
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "vovatrix-reminder-" + record.id,
            ExistingWorkPolicy.REPLACE,
            request
        )
        return record
    }

    @Synchronized
    fun cancel(id: String) {
        WorkManager.getInstance(context).cancelUniqueWork("vovatrix-reminder-" + id)
        save(all().filterNot { it.id == id })
    }

    @Synchronized
    internal fun removeFinished(id: String) {
        save(all().filterNot { it.id == id })
    }

    private fun save(records: List<ReminderRecord>) {
        val array = JSONArray()
        records.takeLast(100).forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("title", it.title)
                    .put("dueAt", it.dueAt)
            )
        }
        prefs.edit().putString("reminders_v1", array.toString()).apply()
    }
}

class ReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result {
        val id = inputData.getString(KEY_ID) ?: return Result.failure()
        val title = inputData.getString(KEY_TITLE) ?: "Vovatrix reminder"
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Vovatrix reminders",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "Reminders created in Vovatrix AI" }
            )
        }

        val openApp = Intent(applicationContext, com.vovatrix.ai.MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            applicationContext,
            id.hashCode(),
            openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Vovatrix reminder")
            .setContentText(title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(title))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        try {
            NotificationManagerCompat.from(applicationContext).notify(id.hashCode(), notification)
        } catch (_: SecurityException) {
            // Android 13+ may deny notification permission. The scheduled work still completes.
        } finally {
            ReminderStore(applicationContext).removeFinished(id)
        }
        return Result.success()
    }

    companion object {
        const val KEY_ID = "reminder_id"
        const val KEY_TITLE = "reminder_title"
        const val CHANNEL_ID = "vovatrix_reminders"
    }
}
