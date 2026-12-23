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
    private val seenUids = ConcurrentHashMap.newKeySet<String>()

    fun startForRooms(rooms: List<ChatRoom>) {
        running.set(true)
        rooms.forEach { subscribeRoom(it.roomId, it.encryptionKey) }
    }

    fun subscribeRoom(roomId: String, encKey: String) {
        val cleanRoom = roomId.trim()
        roomKeys[cleanRoom] = encKey.trim()
        if (!subscribedRooms.add(cleanRoom)) return
        if (!running.get()) running.set(true)
        executor.execute { listenRoomSseLoop(cleanRoom) }
        executor.execute { pollRoomLoop(cleanRoom) }
    }

    fun updateRoomKey(roomId: String, encKey: String) {
        roomKeys[roomId.trim()] = encKey.trim()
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

    // 1) بث مباشر فوري مع مهلة 25 ثانية لتفادي تعليق 4G بصمت
    private fun listenRoomSseLoop(roomId: String) {
        val topic = buildTopicName(roomId)
        val serverBase = getServerBase(context)
        while (running.get()) {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("$serverBase/$topic/sse?since=10m")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 25000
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
                                handleEnvelope(roomId, line.removePrefix("data:").trim())
                            }
                        }
                    }
                } else {
                    onConnectionState(false)
                }
            } catch (_: Exception) {
                if (running.get()) onConnectionState(false)
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
                activeConnections.remove(roomId)
            }
            if (running.get()) {
                try { Thread.sleep(2000) } catch (_: Exception) { break }
            }
        }
    }

    // 2) فحص دوري احتياطي كل 4 ثواني لضمان وصول 100% من الرسائل
    private fun pollRoomLoop(roomId: String) {
        val topic = buildTopicName(roomId)
        val serverBase = getServerBase(context)
        while (running.get()) {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("$serverBase/$topic/json?poll=1&since=2m")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    requestMethod = "GET"
                }
                if (conn.responseCode in 200..299) {
                    onConnectionState(true)
                    BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                        var line: String?
                        while (running.get()) {
                            line = reader.readLine() ?: break
                            if (line.isNotBlank()) handleEnvelope(roomId, line.trim())
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
            if (running.get()) {
                try { Thread.sleep(4000) } catch (_: Exception) { break }
            }
        }
    }

    private fun handleEnvelope(roomId: String, envelopeJson: String) {
        try {
            val env = JSONObject(envelopeJson)
            if (env.optString("event") != "message") return
            val rawMessage = env.optString("message", "")
            if (rawMessage.isBlank()) return

            val encKey = roomKeys[roomId] ?: ""
            val decryptedJson = CryptoHelper.decrypt(rawMessage, encKey)
            if (decryptedJson.startsWith("🔒")) {
                ErrorLogger.logMessage("Decrypt[$roomId]", "مفتاح التشفير غير مطابق لرسالة واردة")
                return
            }

            val obj = JSONObject(decryptedJson)
            if (obj.optString("senderId") == myId) return

            val now = System.currentTimeMillis()
            when (obj.optString("packet", "chat")) {
                "chat" -> {
                    val msgUid = obj.optString("msgUid")
                    if (msgUid.isEmpty() || !seenUids.add(msgUid)) return
                    val msg = ChatMessage(
                        msgUid = msgUid,
                        roomId = roomId,
                        senderId = obj.optString("senderId"),
                        senderName = obj.optString("senderName", "مستخدم"),
                        text = obj.optString("text", ""),
                        msgType = obj.optString("msgType", "text"),
                        isMine = false,
                        timestamp = obj.optLong("timestamp", now),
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
                    if (targetUid.isNotEmpty()) onStatusUpdate(targetUid, obj.optInt("status", 2))
                }
                "typing" -> {
                    val ts = obj.optLong("timestamp", 0L)
                    if (ts == 0L || now - ts < 10_000L) {
                        onTyping(roomId, obj.optString("senderName", ""))
                    }
                }
                "call" -> {
                    val ts = obj.optLong("timestamp", 0L)
                    val callCode = obj.optString("callCode", topicHash(roomId).take(12))
                    if (ts > 0L && now - ts < 25_000L && seenUids.add("call_$ts")) {
                        onCallInvite(
                            roomId,
                            obj.optString("senderName", "مستخدم"),
                            obj.optBoolean("isVideo", false),
                            callCode
                        )
                    }
                }
            }
        } catch (_: Exception) {}
    }

    fun sendChatMessage(msg: ChatMessage, encKey: String, onDone: (Boolean) -> Unit = {}) {
        seenUids.add(msg.msgUid)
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
            onDone(postEncrypted(context, msg.roomId.trim(), obj.toString(), encKey.trim()))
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
            postEncrypted(context, roomId.trim(), obj.toString(), encKey.trim())
        }
    }

    fun sendTyping(roomId: String, encKey: String) {
        executor.execute {
            val obj = JSONObject().apply {
                put("packet", "typing")
                put("senderId", myId)
                put("senderName", myName)
                put("timestamp", System.currentTimeMillis())
            }
            postEncrypted(context, roomId.trim(), obj.toString(), encKey.trim())
        }
    }

    fun sendCallInvite(roomId: String, isVideo: Boolean, encKey: String): String {
        val callCode = "CHADAVS${topicHash(roomId.trim()).take(12)}"
        executor.execute {
            val obj = JSONObject().apply {
                put("packet", "call")
                put("senderId", myId)
                put("senderName", myName)
                put("isVideo", isVideo)
                put("callCode", callCode)
                put("timestamp", System.currentTimeMillis())
            }
            postEncrypted(context, roomId.trim(), obj.toString(), encKey.trim())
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
            return md.digest("CHADAVS_ROOM::${roomId.trim()}".toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }

        fun buildTopicName(roomId: String): String = "chadavs_${topicHash(roomId).take(20)}"

        private fun postEncrypted(context: Context, roomId: String, plainJson: String, encKey: String): Boolean {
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
            return postEncrypted(context, msg.roomId.trim(), obj.toString(), encKey.trim())
        }
    }
}

