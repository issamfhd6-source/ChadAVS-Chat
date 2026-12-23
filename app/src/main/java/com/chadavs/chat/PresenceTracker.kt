package com.chadavs.chat

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

object PresenceTracker {
    private const val TIMEOUT_MS = 35_000L
    private val activePeers = ConcurrentHashMap<String, ConcurrentHashMap<String, Long>>()
    private var heartbeatTimer: ScheduledExecutorService? = null

    fun markOnline(roomId: String, userId: String) {
        if (roomId.isBlank() || userId.isBlank()) return
        val map = activePeers.getOrPut(roomId) { ConcurrentHashMap() }
        map[userId] = System.currentTimeMillis()
    }

    fun getOnlineCount(roomId: String): Int {
        val map = activePeers[roomId] ?: return 1
        val now = System.currentTimeMillis()
        map.entries.removeIf { now - it.value > TIMEOUT_MS }
        return map.size + 1 // +1 لحسابك الشخصي داخل الغرفة
    }

    fun startHeartbeat(sendPing: () -> Unit) {
        stopHeartbeat()
        heartbeatTimer = Executors.newSingleThreadScheduledExecutor()
        heartbeatTimer?.scheduleAtFixedRate({
            try { sendPing() } catch (_: Exception) {}
        }, 1, 12, TimeUnit.SECONDS)
    }

    fun stopHeartbeat() {
        try { heartbeatTimer?.shutdownNow() } catch (_: Exception) {}
        heartbeatTimer = null
    }
}

