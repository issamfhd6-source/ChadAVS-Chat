package com.chadavs.chat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class ChatRoom(
    val roomId: String,
    val title: String,
    val encryptionKey: String = "",
    val lastMessage: String = "",
    val lastTimestamp: Long = 0L,
    val unreadCount: Int = 0
)

data class ChatMessage(
    val id: Long = 0L,
    val msgUid: String,
    val roomId: String,
    val senderId: String,
    val senderName: String,
    val text: String,
    val msgType: String = "text", // text | voice
    val isMine: Boolean,
    val timestamp: Long,
    val status: Int = 1, // 0=إرسال, 1=✓, 2=✓✓, 3=✓✓ مقروءة
    val replyToUid: String = "",
    val replyPreview: String = "",
    val mediaBase64: String = ""
)

class MessageStore(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_ROOMS (
                room_id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                enc_key TEXT DEFAULT '',
                last_message TEXT DEFAULT '',
                last_timestamp INTEGER DEFAULT 0,
                unread_count INTEGER DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_MESSAGES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                msg_uid TEXT UNIQUE,
                room_id TEXT NOT NULL,
                sender_id TEXT NOT NULL,
                sender_name TEXT NOT NULL,
                text TEXT NOT NULL,
                msg_type TEXT DEFAULT 'text',
                is_mine INTEGER NOT NULL,
                timestamp INTEGER NOT NULL,
                status INTEGER DEFAULT 1,
                reply_to_uid TEXT DEFAULT '',
                reply_preview TEXT DEFAULT '',
                media_base64 TEXT DEFAULT ''
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_MESSAGES")
        db.execSQL("DROP TABLE IF EXISTS $TABLE_ROOMS")
        onCreate(db)
    }

    fun upsertRoom(roomId: String, title: String, encKey: String? = null) {
        val existing = getRoom(roomId)
        val cv = ContentValues().apply {
            put("room_id", roomId)
            put("title", title)
            put("enc_key", encKey ?: existing?.encryptionKey ?: "")
            put("last_message", existing?.lastMessage ?: "")
            put("last_timestamp", existing?.lastTimestamp ?: System.currentTimeMillis())
            put("unread_count", existing?.unreadCount ?: 0)
        }
        writableDatabase.insertWithOnConflict(TABLE_ROOMS, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getRoom(roomId: String): ChatRoom? {
        readableDatabase.query(
            TABLE_ROOMS, null, "room_id=?", arrayOf(roomId), null, null, null
        ).use { c ->
            if (c.moveToFirst()) {
                return ChatRoom(
                    roomId = c.getString(c.getColumnIndexOrThrow("room_id")),
                    title = c.getString(c.getColumnIndexOrThrow("title")),
                    encryptionKey = c.getString(c.getColumnIndexOrThrow("enc_key")) ?: "",
                    lastMessage = c.getString(c.getColumnIndexOrThrow("last_message")) ?: "",
                    lastTimestamp = c.getLong(c.getColumnIndexOrThrow("last_timestamp")),
                    unreadCount = c.getInt(c.getColumnIndexOrThrow("unread_count"))
                )
            }
        }
        return null
    }

    fun getAllRooms(): List<ChatRoom> {
        val list = mutableListOf<ChatRoom>()
        readableDatabase.query(
            TABLE_ROOMS, null, null, null, null, null, "last_timestamp DESC"
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    ChatRoom(
                        roomId = c.getString(c.getColumnIndexOrThrow("room_id")),
                        title = c.getString(c.getColumnIndexOrThrow("title")),
                        encryptionKey = c.getString(c.getColumnIndexOrThrow("enc_key")) ?: "",
                        lastMessage = c.getString(c.getColumnIndexOrThrow("last_message")) ?: "",
                        lastTimestamp = c.getLong(c.getColumnIndexOrThrow("last_timestamp")),
                        unreadCount = c.getInt(c.getColumnIndexOrThrow("unread_count"))
                    )
                )
            }
        }
        return list
    }

    fun deleteRoom(roomId: String) {
        writableDatabase.delete(TABLE_MESSAGES, "room_id=?", arrayOf(roomId))
        writableDatabase.delete(TABLE_ROOMS, "room_id=?", arrayOf(roomId))
    }

    fun markRoomRead(roomId: String) {
        val cv = ContentValues().apply { put("unread_count", 0) }
        writableDatabase.update(TABLE_ROOMS, cv, "room_id=?", arrayOf(roomId))
    }

    fun saveMessage(msg: ChatMessage, incrementUnread: Boolean = false): Long {
        val cv = ContentValues().apply {
            put("msg_uid", msg.msgUid)
            put("room_id", msg.roomId)
            put("sender_id", msg.senderId)
            put("sender_name", msg.senderName)
            put("text", msg.text)
            put("msg_type", msg.msgType)
            put("is_mine", if (msg.isMine) 1 else 0)
            put("timestamp", msg.timestamp)
            put("status", msg.status)
            put("reply_to_uid", msg.replyToUid)
            put("reply_preview", msg.replyPreview)
            put("media_base64", msg.mediaBase64)
        }
        val rowId = writableDatabase.insertWithOnConflict(
            TABLE_MESSAGES, null, cv, SQLiteDatabase.CONFLICT_IGNORE
        )
        if (rowId != -1L) {
            val preview = if (msg.msgType == "voice") "🎤 رسالة صوتية" else msg.text
            val room = getRoom(msg.roomId)
            val newUnread = if (incrementUnread) (room?.unreadCount ?: 0) + 1 else (room?.unreadCount ?: 0)
            val rcv = ContentValues().apply {
                put("room_id", msg.roomId)
                put("title", room?.title ?: msg.roomId)
                put("enc_key", room?.encryptionKey ?: "")
                put("last_message", preview)
                put("last_timestamp", msg.timestamp)
                put("unread_count", newUnread)
            }
            writableDatabase.insertWithOnConflict(TABLE_ROOMS, null, rcv, SQLiteDatabase.CONFLICT_REPLACE)
        }
        return rowId
    }

    fun updateMessageStatus(msgUid: String, status: Int) {
        val cv = ContentValues().apply { put("status", status) }
        writableDatabase.update(TABLE_MESSAGES, cv, "msg_uid=?", arrayOf(msgUid))
    }

    fun deleteMessage(msgUid: String) {
        writableDatabase.delete(TABLE_MESSAGES, "msg_uid=?", arrayOf(msgUid))
    }

    fun getMessages(roomId: String, search: String = ""): List<ChatMessage> {
        val list = mutableListOf<ChatMessage>()
        val selection = if (search.isBlank()) "room_id=?" else "room_id=? AND text LIKE ?"
        val args = if (search.isBlank()) arrayOf(roomId) else arrayOf(roomId, "%$search%")
        readableDatabase.query(
            TABLE_MESSAGES, null, selection, args, null, null, "timestamp ASC, id ASC"
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    ChatMessage(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        msgUid = c.getString(c.getColumnIndexOrThrow("msg_uid")),
                        roomId = c.getString(c.getColumnIndexOrThrow("room_id")),
                        senderId = c.getString(c.getColumnIndexOrThrow("sender_id")),
                        senderName = c.getString(c.getColumnIndexOrThrow("sender_name")),
                        text = c.getString(c.getColumnIndexOrThrow("text")),
                        msgType = c.getString(c.getColumnIndexOrThrow("msg_type")) ?: "text",
                        isMine = c.getInt(c.getColumnIndexOrThrow("is_mine")) == 1,
                        timestamp = c.getLong(c.getColumnIndexOrThrow("timestamp")),
                        status = c.getInt(c.getColumnIndexOrThrow("status")),
                        replyToUid = c.getString(c.getColumnIndexOrThrow("reply_to_uid")) ?: "",
                        replyPreview = c.getString(c.getColumnIndexOrThrow("reply_preview")) ?: "",
                        mediaBase64 = c.getString(c.getColumnIndexOrThrow("media_base64")) ?: ""
                    )
                )
            }
        }
        return list
    }

    fun clearRoomMessages(roomId: String) {
        writableDatabase.delete(TABLE_MESSAGES, "room_id=?", arrayOf(roomId))
        val cv = ContentValues().apply {
            put("last_message", "")
            put("unread_count", 0)
        }
        writableDatabase.update(TABLE_ROOMS, cv, "room_id=?", arrayOf(roomId))
    }

    companion object {
        private const val DB_NAME = "chadavs_chat.db"
        private const val DB_VERSION = 1
        private const val TABLE_ROOMS = "rooms"
        private const val TABLE_MESSAGES = "messages"
    }
}
