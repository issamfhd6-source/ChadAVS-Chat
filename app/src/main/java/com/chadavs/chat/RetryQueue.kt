package com.chadavs.chat

import android.content.Context
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

object RetryQueue {
    private var scheduler: ScheduledExecutorService? = null

    fun start(context: Context, store: MessageStore, network: NetworkManager, onSent: (String) -> Unit = {}) {
        stop()
        scheduler = Executors.newSingleThreadScheduledExecutor()
        scheduler?.scheduleAtFixedRate({
            try {
                store.getAllRooms().forEach { room ->
                    val pending = store.getMessages(room.roomId).filter { it.isMine && it.status == 0 }
                    pending.forEach { msg ->
                        network.sendChatMessage(msg, room.encryptionKey) { ok ->
                            if (ok) {
                                store.updateMessageStatus(msg.msgUid, 1)
                                onSent(msg.msgUid)
                            }
                        }
                    }
                }
            } catch (_: Exception) {}
        }, 8, 12, TimeUnit.SECONDS)
    }

    fun stop() {
        try { scheduler?.shutdownNow() } catch (_: Exception) {}
        scheduler = null
    }
}

