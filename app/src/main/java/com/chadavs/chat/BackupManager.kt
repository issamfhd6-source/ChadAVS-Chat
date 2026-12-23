package com.chadavs.chat

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object BackupManager {
    private const val PREFS = "chadavs_prefs"
    private const val BACKUP_FILE = "chadavs_backup.enc"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // --- الرسائل المميزة بنجمة (⭐) ---
    fun getStarred(context: Context): MutableSet<String> =
        prefs(context).getStringSet("starred_msgs", emptySet())?.toMutableSet() ?: mutableSetOf()

    fun toggleStar(context: Context, msgUid: String): Boolean {
        val set = getStarred(context)
        val starred = if (set.contains(msgUid)) {
            set.remove(msgUid); false
        } else {
            set.add(msgUid); true
        }
        prefs(context).edit().putStringSet("starred_msgs", set).apply()
        return starred
    }

    fun isStarred(context: Context, msgUid: String): Boolean =
        getStarred(context).contains(msgUid)

    // --- الرسالة المثبتة داخل المحادثة ---
    fun getPinnedText(context: Context, roomId: String): String =
        prefs(context).getString("pinned_msg_$roomId", "") ?: ""

    fun setPinnedText(context: Context, roomId: String, text: String) {
        prefs(context).edit().putString("pinned_msg_$roomId", text.take(120)).apply()
    }

    // --- مؤقّت الرسائل المؤقتة (التدمير الذاتي) ---
    // 0 = معطّل، غير ذلك = بالثواني (3600 = ساعة، 86400 = يوم، 604800 = أسبوع)
    fun getDisappearSeconds(context: Context, roomId: String): Long =
        prefs(context).getLong("ttl_$roomId", 0L)

    fun setDisappearSeconds(context: Context, roomId: String, seconds: Long) {
        prefs(context).edit().putLong("ttl_$roomId", seconds).apply()
    }

    fun purgeExpiredMessages(context: Context, store: MessageStore, roomId: String) {
        val ttlSec = getDisappearSeconds(context, roomId)
        if (ttlSec <= 0L) return
        val cutoff = System.currentTimeMillis() - (ttlSec * 1000L)
        store.getMessages(roomId).filter { it.timestamp < cutoff }.forEach {
            store.deleteMessage(it.msgUid)
        }
    }

    // --- قوالب الردود السريعة الجاهزة ---
    fun getQuickReplies(): Array<String> = arrayOf(
        "تم، شكراً لك 👍",
        "ثواني وبرجعلك ⚡",
        "وصلت، رح أحكي معك قريباً",
        "أنا مشغول حالياً، بحكيك بعدين",
        "موافق ✅",
        "لا بأس، بالتوفيق 🔥"
    )

    // --- تصدير نسخة احتياطية مشفّرة ---
    fun exportEncrypted(context: Context, store: MessageStore, password: String): File? {
        return try {
            val root = JSONObject()
            val roomsArr = JSONArray()
            val msgsArr = JSONArray()

            store.getAllRooms().forEach { r ->
                roomsArr.put(JSONObject().apply {
                    put("roomId", r.roomId)
                    put("title", r.title)
                    put("encKey", r.encryptionKey)
                })
                store.getMessages(r.roomId).forEach { m ->
                    msgsArr.put(JSONObject().apply {
                        put("msgUid", m.msgUid)
                        put("roomId", m.roomId)
                        put("senderId", m.senderId)
                        put("senderName", m.senderName)
                        put("text", m.text)
                        put("msgType", m.msgType)
                        put("isMine", m.isMine)
                        put("timestamp", m.timestamp)
                        put("status", m.status)
                        put("replyToUid", m.replyToUid)
                        put("replyPreview", m.replyPreview)
                    })
                }
            }
            root.put("rooms", roomsArr)
            root.put("messages", msgsArr)

            val encrypted = CryptoHelper.encrypt(root.toString(), password)
            val dir = context.getExternalFilesDir(null) ?: context.filesDir
            val file = File(dir, BACKUP_FILE)
            file.writeText(encrypted, Charsets.UTF_8)
            file
        } catch (e: Exception) {
            ErrorLogger.logError("BackupExport", e)
            null
        }
    }

    // --- استرجاع نسخة احتياطية مشفّرة ---
    fun importEncrypted(context: Context, store: MessageStore, password: String): Int {
        return try {
            val dir = context.getExternalFilesDir(null) ?: context.filesDir
            val file = File(dir, BACKUP_FILE)
            if (!file.exists()) return -1
            val raw = file.readText(Charsets.UTF_8)
            val decrypted = CryptoHelper.decrypt(raw, password)
            if (decrypted.startsWith("🔒")) return -2

            val root = JSONObject(decrypted)
            val roomsArr = root.optJSONArray("rooms") ?: JSONArray()
            for (i in 0 until roomsArr.length()) {
                val r = roomsArr.getJSONObject(i)
                store.upsertRoom(r.optString("roomId"), r.optString("title"), r.optString("encKey"))
            }

            val msgsArr = root.optJSONArray("messages") ?: JSONArray()
            var count = 0
            for (i in 0 until msgsArr.length()) {
                val m = msgsArr.getJSONObject(i)
                val saved = store.saveMessage(
                    ChatMessage(
                        msgUid = m.optString("msgUid"),
                        roomId = m.optString("roomId"),
                        senderId = m.optString("senderId"),
                        senderName = m.optString("senderName"),
                        text = m.optString("text"),
                        msgType = m.optString("msgType", "text"),
                        isMine = m.optBoolean("isMine", false),
                        timestamp = m.optLong("timestamp", System.currentTimeMillis()),
                        status = m.optInt("status", 1),
                        replyToUid = m.optString("replyToUid", ""),
                        replyPreview = m.optString("replyPreview", "")
                    ),
                    incrementUnread = false
                )
                if (saved != -1L) count++
            }
            count
        } catch (e: Exception) {
            ErrorLogger.logError("BackupImport", e)
            -3
        }
    }
}
