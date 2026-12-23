package com.chadavs.chat

import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.util.UUID

class QuickReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val bundle = RemoteInput.getResultsFromIntent(intent) ?: return
        val replyText = bundle.getCharSequence(ChadNotifier.KEY_QUICK_REPLY)?.toString()?.trim()
        if (replyText.isNullOrEmpty()) return

        val roomId = intent.getStringExtra(ChadNotifier.EXTRA_ROOM_ID) ?: return
        val notifId = intent.getIntExtra(ChadNotifier.EXTRA_NOTIF_ID, 0)

        val prefs = context.getSharedPreferences("chadavs_prefs", Context.MODE_PRIVATE)
        val myId = prefs.getString("user_id", "user") ?: "user"
        val myName = prefs.getString("user_name", "مستخدم CHAD") ?: "مستخدم CHAD"

        val store = MessageStore(context)
        val room = store.getRoom(roomId)
        val encKey = room?.encryptionKey ?: ""

        val msg = ChatMessage(
            msgUid = UUID.randomUUID().toString(),
            roomId = roomId,
            senderId = myId,
            senderName = myName,
            text = replyText,
            msgType = "text",
            isMine = true,
            timestamp = System.currentTimeMillis(),
            status = 1
        )
        store.saveMessage(msg, incrementUnread = false)
        store.close()

        ChadNotifier.updateNotificationAfterReply(context, notifId, replyText)

        Thread {
            NetworkManager.sendQuickReply(context.applicationContext, msg, encKey)
        }.start()
    }
}
