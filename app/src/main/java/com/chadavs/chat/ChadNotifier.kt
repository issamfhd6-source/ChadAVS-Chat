package com.chadavs.chat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

object ChadNotifier {
    const val CHANNEL_ID = "chadavs_priority_v2"
    const val KEY_QUICK_REPLY = "key_chadavs_reply"
    const val EXTRA_ROOM_ID = "extra_room_id"
    const val EXTRA_ROOM_TITLE = "extra_room_title"
    const val EXTRA_NOTIF_ID = "extra_notif_id"

    private val PULSE_PATTERN = longArrayOf(0, 80, 60, 140)

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val attrs = AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .build()

                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "إشعارات CHAD A.V.S الصوتية",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "تنبيهات فورية بنغمة واهتزاز ورد مباشر"
                    enableLights(true)
                    lightColor = Color.parseColor("#00E5B4")
                    enableVibration(true)
                    vibrationPattern = PULSE_PATTERN
                    setSound(soundUri, attrs)
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    fun showIncomingNotification(
        context: Context,
        roomId: String,
        roomTitle: String,
        senderName: String,
        messagePreview: String
    ) {
        try {
            ensureChannel(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !nm.areNotificationsEnabled()) return

            val notifId = roomId.hashCode() and 0x7FFFFFFF
            val openIntent = Intent(context, ChatActivity::class.java).apply {
                putExtra("room_id", roomId)
                putExtra("room_title", roomTitle)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val openPending = PendingIntent.getActivity(context, notifId, openIntent, pFlags)

            val remoteInput = RemoteInput.Builder(KEY_QUICK_REPLY).setLabel("رد سريع مباشر...").build()
            val replyIntent = Intent(context, QuickReplyReceiver::class.java).apply {
                putExtra(EXTRA_ROOM_ID, roomId)
                putExtra(EXTRA_ROOM_TITLE, roomTitle)
                putExtra(EXTRA_NOTIF_ID, notifId)
            }
            val rFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else PendingIntent.FLAG_UPDATE_CURRENT
            val replyPending = PendingIntent.getBroadcast(context, notifId + 1, replyIntent, rFlags)

            val replyAction = Notification.Action.Builder(null, "رد سريع", replyPending)
                .addRemoteInput(remoteInput).build()

            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val notification = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_logo)
                .setColor(Color.parseColor("#00E5B4"))
                .setContentTitle("$senderName • $roomTitle")
                .setContentText(messagePreview)
                .setStyle(Notification.BigTextStyle().bigText(messagePreview))
                .setSound(soundUri)
                .setContentIntent(openPending)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .addAction(replyAction)
                .build()

            nm.notify(notifId, notification)
        } catch (e: Exception) {
            ErrorLogger.logError("ChadNotifier", e)
        }
    }

    fun playQuickFeedback(context: Context) {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 160)
            Thread { Thread.sleep(200); tone.release() }.start()
        } catch (_: Exception) {}
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator.vibrate(VibrationEffect.createWaveform(PULSE_PATTERN, -1))
        } catch (_: Exception) {}
    }

    fun updateNotificationAfterReply(context: Context, notifId: Int, replyText: String) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val confirmed = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_logo)
                .setColor(Color.parseColor("#00E5B4"))
                .setContentTitle("تم إرسال ردك الفوري ✓")
                .setContentText(replyText)
                .setAutoCancel(true)
                .setTimeoutAfter(2500)
                .build()
            nm.notify(notifId, confirmed)
        } catch (_: Exception) {}
    }
}

