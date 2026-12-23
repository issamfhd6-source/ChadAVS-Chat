package com.chadavs.chat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

class BackgroundSyncService : Service() {

    private lateinit var store: MessageStore
    private var networkManager: NetworkManager? = null
    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private var refreshTask: ScheduledFuture<*>? = null

    override fun onCreate() {
        super.onCreate()
        store = MessageStore(this)
        createSyncChannel()
        startForegroundSafe()
        startBackgroundNetwork()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun startForegroundSafe() {
        val notification = buildStatusNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun buildStatusNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingOpen = PendingIntent.getActivity(this, 0, openIntent, piFlags)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_SYNC)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setSmallIcon(R.drawable.ic_launcher_logo)
            .setContentTitle("CHAD A.V.S Chat")
            .setContentText("متصل بالخلفية لاستقبال الرسائل")
            .setOngoing(true)
            .setContentIntent(pendingOpen)
            .build()
    }

    private fun createSyncChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_SYNC,
                "مزامنة الخلفية",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "يبقي التطبيق متصلاً لاستقبال إشعارات الرسائل"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun startBackgroundNetwork() {
        val prefs = getSharedPreferences("chadavs_prefs", Context.MODE_PRIVATE)
        val myId = prefs.getString("my_id", null)
            ?: prefs.getString("user_id", "")
            ?: ""
        val myName = prefs.getString("my_name", null)
            ?: prefs.getString("display_name", "مستخدم")
            ?: "مستخدم"

        val net = NetworkManager(
            context = this,
            myId = myId,
            myName = myName,
            onMessageReceived = { msg ->
                try {
                    val isActiveRoom = ChatActivity.activeRoomId == msg.roomId
                    val rowId = store.saveMessage(msg, incrementUnread = !isActiveRoom)
                    if (rowId != -1L && !isActiveRoom) {
                        val roomTitle = store.getRoom(msg.roomId)?.title ?: msg.roomId
                        val preview = if (msg.msgType == "voice") "🎤 رسالة صوتية" else msg.text
                        ChadNotifier.showIncomingNotification(
                            context = this,
                            roomId = msg.roomId,
                            roomTitle = roomTitle,
                            senderName = msg.senderName,
                            messagePreview = preview
                        )
                    }
                } catch (_: Throwable) {
                }
            },
            onStatusUpdate = { msgUid, status ->
                try {
                    store.updateMessageStatus(msgUid, status)
                } catch (_: Throwable) {
                }
            },
            onTyping = { _, _ -> },
            onCallInvite = { roomId, callerName, isVideo, _ ->
                try {
                    if (ChatActivity.activeRoomId != roomId) {
                        val roomTitle = store.getRoom(roomId)?.title ?: roomId
                        val label = if (isVideo) "📹 مكالمة فيديو واردة" else "📞 مكالمة صوتية واردة"
                        ChadNotifier.showIncomingNotification(
                            context = this,
                            roomId = roomId,
                            roomTitle = roomTitle,
                            senderName = callerName,
                            messagePreview = label
                        )
                    }
                } catch (_: Throwable) {
                }
            },
            onConnectionState = { }
        )

        networkManager = net
        net.startForRooms(store.getAllRooms())

        // تحديث الاشتراك تلقائياً كل 20 ثانية عند إضافة غرف جديدة
        refreshTask = scheduler.scheduleAtFixedRate({
            try {
                store.getAllRooms().forEach { room ->
                    net.subscribeRoom(room.roomId, room.encryptionKey)
                }
            } catch (_: Throwable) {
            }
        }, 20, 20, TimeUnit.SECONDS)
    }

    override fun onDestroy() {
        refreshTask?.cancel(true)
        scheduler.shutdownNow()
        networkManager?.stopAll()
        try {
            store.close()
        } catch (_: Throwable) {
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_SYNC = "chadavs_sync_bg"
        const val NOTIF_ID = 9042
        const val ACTION_STOP = "com.chadavs.chat.STOP_BG_SYNC"

        fun start(context: Context) {
            val intent = Intent(context, BackgroundSyncService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, BackgroundSyncService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
