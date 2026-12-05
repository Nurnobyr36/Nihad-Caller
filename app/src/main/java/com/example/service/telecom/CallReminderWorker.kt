package com.example.service.telecom

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.NihadCallerApp
import com.example.R
import java.util.concurrent.TimeUnit

class CallReminderWorker(
    private val appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result {
        val number = inputData.getString(KEY_NUMBER).orEmpty()
        val name = inputData.getString(KEY_NAME).orEmpty().ifBlank { number }
        val note = inputData.getString(KEY_NOTE).orEmpty().ifBlank { "Scheduled callback reminder" }
        if (number.isBlank()) return Result.success()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return Result.success()
        }

        val dialIntent = Intent(appContext, MainActivity::class.java).apply {
            action = Intent.ACTION_DIAL
            data = Uri.parse("tel:${Uri.encode(number)}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            appContext,
            number.hashCode(),
            dialIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(appContext, NihadCallerApp.CHANNEL_MESSAGES)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Call Reminder: $name")
            .setContentText("$number · $note")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Time to call $name ($number)\nNote: $note"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        val mgr = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        mgr?.notify(6200 + (number.hashCode() and 0x3FF), notification)
        return Result.success()
    }

    companion object {
        private const val KEY_NUMBER = "reminder_number"
        private const val KEY_NAME = "reminder_name"
        private const val KEY_NOTE = "reminder_note"

        fun schedule(
            context: Context,
            number: String,
            name: String?,
            note: String,
            delayMinutes: Long
        ) {
            val data = Data.Builder()
                .putString(KEY_NUMBER, number.trim())
                .putString(KEY_NAME, name.orEmpty().trim())
                .putString(KEY_NOTE, note.trim())
                .build()

            val request = OneTimeWorkRequestBuilder<CallReminderWorker>()
                .setInitialDelay(delayMinutes.coerceAtLeast(1L), TimeUnit.MINUTES)
                .setInputData(data)
                .build()

            WorkManager.getInstance(context).enqueue(request)
        }
    }
}
