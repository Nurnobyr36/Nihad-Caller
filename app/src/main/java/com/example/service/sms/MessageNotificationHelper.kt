package com.example.service.sms

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.NihadCallerApp
import com.example.R
import com.example.domain.model.MessageChannel

object MessageNotificationHelper {

    fun showIncomingMessageNotification(
        context: Context,
        sender: String,
        body: String,
        channel: MessageChannel,
        otp: String?,
        preResolvedContactName: String? = null
    ) {
        val cleanSender = sender.ifBlank { "Unknown" }
        val contactName = preResolvedContactName ?: resolveContactName(context, cleanSender)
        val displayTitle = contactName ?: cleanSender
        val bigTitle = if (contactName != null && contactName != cleanSender) {
            "$contactName ($cleanSender)"
        } else {
            cleanSender
        }
        val channelLabel = when (channel) {
            MessageChannel.SMS_SIM_1 -> "SIM 1 SMS"
            MessageChannel.SMS_SIM_2 -> "SIM 2 SMS"
            MessageChannel.SIP_MESSAGE -> "SIP IM"
        }
        val notifId = ("msg_$cleanSender").hashCode()

        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_SENDTO
            data = Uri.parse("smsto:${Uri.encode(cleanSender)}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val openPending = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val markReadIntent = Intent(context, SmsStatusReceiver::class.java).apply {
            action = SmsStatusReceiver.ACTION_MARK_READ
            putExtra(SmsStatusReceiver.EXTRA_THREAD_ADDRESS, cleanSender)
            putExtra(SmsStatusReceiver.EXTRA_NOTIF_ID, notifId)
        }
        val markReadPending = PendingIntent.getBroadcast(
            context,
            notifId + 1,
            markReadIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(context, NihadCallerApp.CHANNEL_MESSAGES)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(displayTitle)
            .setContentText(body)
            .setSubText(channelLabel)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle(bigTitle)
                    .setSummaryText(channelLabel)
                    .bigText(body)
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .addAction(0, "Mark Read", markReadPending)

        if (!otp.isNullOrBlank()) {
            val copyOtpIntent = Intent(context, SmsStatusReceiver::class.java).apply {
                action = SmsStatusReceiver.ACTION_COPY_OTP
                putExtra(SmsStatusReceiver.EXTRA_OTP, otp)
                putExtra(SmsStatusReceiver.EXTRA_THREAD_ADDRESS, cleanSender)
                putExtra(SmsStatusReceiver.EXTRA_NOTIF_ID, notifId)
            }
            val copyOtpPending = PendingIntent.getBroadcast(
                context,
                notifId + 2,
                copyOtpIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(0, "Copy OTP: $otp", copyOtpPending)
        }

        context.getSystemService(NotificationManager::class.java)?.notify(notifId, builder.build())
    }

    internal fun resolveContactName(context: Context, rawAddress: String): String? {
        if (rawAddress.isBlank() || rawAddress.equals("Unknown", ignoreCase = true)) return null
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        return runCatching {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(rawAddress)
            )
            context.contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)?.trim()?.takeIf { it.isNotBlank() }
                } else null
            }
        }.getOrNull()
    }
}
