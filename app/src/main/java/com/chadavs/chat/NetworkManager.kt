package com.chadavs.chat

import android.content.Context
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class NetworkManager(
    private val context: Context,
    private val myId: String,
    @Volatile var myName: String,
    private val onMessageReceived: (ChatMessage) -> Unit,
    private val onStatusUpdate: (msgUid: String, status: Int) -> Unit,
    private val onTyping: (roomId: String, senderName: String) -> Unit,
    private val onCallInvite: (roomId: String, callerName: String, isVideo: Boolean, callCode: String) -> Unit,
    private val onConnectionState: (connected: Boolean) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val executor = Executors.newCachedThreadPool()
    private val activeConnections = ConcurrentHashMap<String, HttpURLConnection>()
    private val roomKeys = ConcurrentHashMap<String, String>()
    private val subscribedRooms = ConcurrentHashMap.newKeySet<String>()

    fun startForRooms(rooms: List<ChatRoom>) {
        running.set(true)
        rooms.forEach { subscribeRoom(it.roomId, it.encryptionKey) }
    }

    fun subscribeRoom(roomId: String, encKey: String) {
        roomKeys[roomId] = encKey
        if (!subscribedRooms.add(roomId)) return
        if (!running.get()) running.set(true)
        executor.execute { listenRoomLoop(roomId) }
    }

    fun updateRoomKey(roomId: String, encKey: String) {
        roomKeys[roomId] = encKey
    }

    fun stopAll() {
        running.set(false)
        activeConnections.values.forEach {
            try { it.disconnect() } catch (_: Exception) {}
        }
        activeConnections.clear()
        subscribedRooms.clear()
        executor.shutdownNow()
    }

    private fun listenRoomLoop(roomId: String) {
        val topic = buildTopicName(roomId)
        val serverBase = getServerBase(context)
        while (running.get()) {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("$serverBase/$topic/sse?since=10m")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 0 // اتصال بث مستمر SSE
                    requestMethod = "GET"
                    setRequestProperty("Accept", "text/event-stream")
                }
                activeConnections[roomId] = conn
                conn.connect()

                if (conn.responseCode in 200..299) {
                    onConnectionState(true)
                    BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                        var line: String?
                        while (running.get()) {
                            line = reader.readLine() ?: break
                            if (line.startsWith("data:")) {
                                val data = line.removePrefix("data:").trim()
                                handleSseEnvelope(roomId, data)
                            }
                        }
                    }
                } else {
                    onConnectionState(false)
                }
            } catch (e: Exception) {
                if (running.get()) {
                    onConnectionState(false)
                    ErrorLogger.logMessage("NetSSE[$roomId]", e.message ?: "reconnect")
                }
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
                activeConnections.remove(roomId)
            }
            if (running.get()) {
                try { Thread.sleep(3000) } catch (_: Exception) { break }
            }
        }
    }

    private fun handleSseEnvelope(roomId: String, envelopeJson: String) {
        try {
            val env = JSONObject(envelopeJson)
            if (env.optString("event") != "message") return
            val rawMessage = env.optString("message", "")
            if (rawMessage.isBlank()) return

            val encKey = roomKeys[roomId] ?: ""
            val decryptedJson = CryptoHelper.decrypt(rawMessage, encKey)
            if (decryptedJson.startsWith("🔒")) return

            val obj = JSONObject(decryptedJson)
            val senderId = obj.optString("senderId")
            if (senderId == myId) return

            val packetType = obj.optString("packet", "chat")
            when (packetType) {
                "chat" -> {
                    val msgUid = obj.optString("msgUid")
                    val senderName = obj.optString("senderName", "مستخدم")
                    val msg = ChatMessage(
                        msgUid = msgUid,
                        roomId = roomId,
                        senderId = senderId,
                        senderName = senderName,
                        text = obj.optString("text", ""),
                        msgType = obj.optString("msgType", "text"),
                        isMine = false,
                        timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                        status = 2,
                        replyToUid = obj.optString("replyToUid", ""),
                        replyPreview = obj.optString("replyPreview", ""),
                        mediaBase64 = obj.optString("mediaBase64", "")
                    )
                    onMessageReceived(msg)
                    sendAckPacket(roomId, msgUid, 2, encKey)
                }
                "ack" -> {
                    val targetUid = obj.optString("msgUid")
                    val status = obj.optInt("status", 2)
                    if (targetUid.isNotEmpty()) onStatusUpdate(targetUid, status)
                }
                "typing" -> {
                    onTyping(roomId, obj.optString("senderName", ""))
                }
                "call" -> {
                    val isVideo = obj.optBoolean("isVideo", false)
                    val callCode = obj.optString("callCode", topicHash(roomId))
                    onCallInvite(roomId, obj.optString("senderName", "مستخدم"), isVideo, callCode)
                }
            }
        } catch (_: Exception) {
        }
    }

    fun sendChatMessage(msg: ChatMessage, encKey: String, onDone: (Boolean) -> Unit = {}) {
        executor.execute {
            val obj = JSONObject().apply {
                put("packet", "chat")
                put("msgUid", msg.msgUid)
                put("senderId", myId)
                put("senderName", myName)
                put("text", msg.text)
                put("msgType", msg.msgType)
                put("timestamp", msg.timestamp)
                put("replyToUid", msg.replyToUid)
                put("replyPreview", msg.replyPreview)
                if (msg.mediaBase64.isNotEmpty()) put("mediaBase64", msg.mediaBase64)
            }
            val ok = postEncrypted(context, msg.roomId, obj.toString(), encKey)
            onDone(ok)
        }
    }

    fun sendAckPacket(roomId: String, msgUid: String, status: Int, encKey: String) {
        executor.execute {
            val obj = JSONObject().apply {
                put("packet", "ack")
                put("senderId", myId)
                put("msgUid", msgUid)
                put("status", status)
            }
            postEncrypted(context, roomId, obj.toString(), encKey)
        }
    }

    fun sendTyping(roomId: String, encKey: String) {
        executor.execute {
            val obj = JSONObject().apply {
                put("packet", "typing")
                put("senderId", myId)
                put("senderName", myName)
            }
            postEncrypted(context, roomId, obj.toString(), encKey)
        }
    }

    fun sendCallInvite(roomId: String, isVideo: Boolean, encKey: String): String {
        val callCode = "CHADAVS-${topicHash(roomId).take(12)}"
        executor.execute {
            val obj = JSONObject().apply {
                put("packet", "call")
                put("senderId", myId)
                put("senderName", myName)
                put("isVideo", isVideo)
                put("callCode", callCode)
            }
            postEncrypted(context, roomId, obj.toString(), encKey)
        }
        return callCode
    }

    companion object {
        private const val DEFAULT_SERVER = "https://ntfy.sh"

        fun getServerBase(context: Context): String {
            val prefs = context.getSharedPreferences("chadavs_prefs", Context.MODE_PRIVATE)
            return prefs.getString("server_url", DEFAULT_SERVER)?.trimEnd('/')?.ifBlank { DEFAULT_SERVER }
                ?: DEFAULT_SERVER
        }

        fun topicHash(roomId: String): String {
            val md = MessageDigest.getInstance("SHA-256")
            val digest = md.digest("CHADAVS_ROOM::$roomId".toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun buildTopicName(roomId: String): String = "chadavs_${topicHash(roomId).take(20)}"

        private fun postEncrypted(
            context: Context,
            roomId: String,
            plainJson: String,
            encKey: String
        ): Boolean {
            return try {
                val payload = CryptoHelper.encrypt(plainJson, encKey)
                val url = URL("${getServerBase(context)}/${buildTopicName(roomId)}")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8000
                    readTimeout = 8000
                    doOutput = true
                    setRequestProperty("Content-Type", "text/plain; charset=utf-8")
                    setRequestProperty("Cache", "yes")
                }
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                conn.disconnect()
                code in 200..299
            } catch (e: Exception) {
                ErrorLogger.logMessage("NetPOST", e.message ?: "send failed")
                false
            }
        }

        fun sendQuickReply(context: Context, msg: ChatMessage, encKey: String): Boolean {
            val obj = JSONObject().apply {
                put("packet", "chat")
                put("msgUid", msg.msgUid)
                put("senderId", msg.senderId)
                put("senderName", msg.senderName)
                put("text", msg.text)
                put("msgType", "text")
                put("timestamp", msg.timestamp)
            }
            return postEncrypted(context, msg.roomId, obj.toString(), encKey)
        }
    }
}
