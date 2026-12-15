package com.vovatrix.ai.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class AgentTask(
    val id: String,
    val prompt: String,
    val status: String,
    val result: String,
    val createdAt: Long,
    val updatedAt: Long
)

/**
 * Bounded, user-triggered background AI jobs. Each job is one provider request;
 * it does not execute shell commands, modify files or control other apps.
 */
class AgentTaskStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("vovatrix_agent_tasks", Context.MODE_PRIVATE)

    @Synchronized
    fun all(): List<AgentTask> {
        return try {
            val array = JSONArray(prefs.getString("tasks_v1", "[]") ?: "[]")
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val prompt = item.optString("prompt").trim()
                    if (prompt.isNotBlank()) {
                        add(
                            AgentTask(
                                id = item.optString("id"),
                                prompt = prompt,
                                status = item.optString("status", "queued"),
                                result = item.optString("result").take(MAX_RESULT_CHARS),
                                createdAt = item.optLong("createdAt"),
                                updatedAt = item.optLong("updatedAt")
                            )
                        )
                    }
                }
            }.sortedByDescending { it.createdAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun enqueue(prompt: String): AgentTask {
        val clean = prompt.trim().take(MAX_PROMPT_CHARS)
        require(clean.isNotBlank()) { "Enter a background task first." }
        val task = AgentTask(
            id = UUID.randomUUID().toString(),
            prompt = clean,
            status = "queued",
            result = "",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        synchronized(this) {
            save((all() + task).take(MAX_TASKS))
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<AgentWorker>()
            .setInputData(Data.Builder().putString(AgentWorker.KEY_TASK_ID, task.id).build())
            .setConstraints(constraints)
            .addTag("vovatrix-background-agent")
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "vovatrix-agent-" + task.id,
            ExistingWorkPolicy.KEEP,
            request
        )
        return task
    }

    @Synchronized
    fun update(id: String, status: String, result: String? = null) {
        val updated = all().map {
            if (it.id == id) {
                it.copy(
                    status = status,
                    result = (result ?: it.result).take(MAX_RESULT_CHARS),
                    updatedAt = System.currentTimeMillis()
                )
            } else it
        }
        save(updated)
    }

    fun cancel(id: String) {
        WorkManager.getInstance(context).cancelUniqueWork("vovatrix-agent-" + id)
        update(id, "cancelled")
    }

    private fun save(tasks: List<AgentTask>) {
        val array = JSONArray()
        tasks.sortedByDescending { it.createdAt }.take(MAX_TASKS).forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("prompt", it.prompt)
                    .put("status", it.status)
                    .put("result", it.result)
                    .put("createdAt", it.createdAt)
                    .put("updatedAt", it.updatedAt)
            )
        }
        prefs.edit().putString("tasks_v1", array.toString()).apply()
    }

    private companion object {
        const val MAX_TASKS = 30
        const val MAX_PROMPT_CHARS = 5000
        const val MAX_RESULT_CHARS = 8000
    }
}

class AgentWorker(
    private val appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_TASK_ID) ?: return Result.failure()
        val store = AgentTaskStore(appContext)
        val task = store.all().firstOrNull { it.id == id } ?: return Result.failure()
        store.update(id, "running")

        return try {
            val settings = SettingsStore(appContext).load()
            require(settings.apiKey.isNotBlank()) {
                "Connect an AI provider in Vovatrix before running background tasks."
            }
            val output = StringBuilder()
            AssistantClient.stream(
                settings,
                listOf(ChatMessage(role = "user", text = task.prompt)),
                MemoryStore(appContext).promptContext()
            ).collect { piece ->
                if (output.length < MAX_OUTPUT_CHARS) {
                    output.append(piece.take(MAX_OUTPUT_CHARS - output.length))
                }
            }
            val result = output.toString().trim()
            require(result.isNotBlank()) { "The provider returned an empty result." }
            store.update(id, "completed", result)
            notifyFinished(id, task.prompt, "Your background task is ready.")
            Result.success()
        } catch (cancelled: CancellationException) {
            store.update(id, "cancelled")
            throw cancelled
        } catch (error: Exception) {
            val message = error.message ?: "Background task failed."
            store.update(id, "failed", message.take(MAX_OUTPUT_CHARS))
            notifyFinished(id, task.prompt, "A background task needs your attention.")
            Result.failure()
        }
    }

    private fun notifyFinished(id: String, prompt: String, summary: String) {
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Vovatrix background tasks",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "Completion notices for tasks you submit to Vovatrix" }
            )
        }
        val openApp = Intent(appContext, com.vovatrix.ai.MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            appContext,
            id.hashCode(),
            openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Vovatrix task finished")
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(prompt.take(180)))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            NotificationManagerCompat.from(appContext).notify(id.hashCode(), notification)
        } catch (_: SecurityException) {
            // Android 13+ may deny notification permission; the result remains available in the app.
        }
    }

    companion object {
        const val KEY_TASK_ID = "agent_task_id"
        private const val CHANNEL_ID = "vovatrix_agent_tasks"
        private const val MAX_OUTPUT_CHARS = 8000
    }
}
