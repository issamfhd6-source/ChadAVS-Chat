package com.chadavs.chat

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class ChatActivity : Activity() {

    private lateinit var store: MessageStore
    private lateinit var network: NetworkManager
    private lateinit var voiceRecorder: VoiceRecorder
    private lateinit var messagesContainer: LinearLayout
    private lateinit var scrollView: ScrollView
    private lateinit var subtitleView: TextView
    private lateinit var messageInput: EditText
    private lateinit var replyBar: LinearLayout
    private lateinit var replyTextView: TextView
    private lateinit var micBtn: Button

    private var roomId = "chadavs-general"
    private var roomTitle = "محادثة"
    private var encKey = ""
    private var myId = ""
    private var myName = ""
    private var isDark = true
    private var searchFilter = ""
    private var replyToUid = ""
    private var replyPreview = ""
    private var lastTypingSent = 0L

    private val timeFormat = SimpleDateFormat("hh:mm a", Locale("ar"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ErrorLogger.init(this)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL

        val prefs = getSharedPreferences("chadavs_prefs", Context.MODE_PRIVATE)
        isDark = prefs.getBoolean("dark_theme", true)
        myId = prefs.getString("user_id", "user") ?: "user"
        myName = prefs.getString("user_name", "مستخدم CHAD") ?: "مستخدم CHAD"

        roomId = intent.getStringExtra("room_id") ?: "chadavs-general"
        roomTitle = intent.getStringExtra("room_title") ?: roomId

        store = MessageStore(this)
        store.markRoomRead(roomId)
        encKey = store.getRoom(roomId)?.encryptionKey ?: ""
        voiceRecorder = VoiceRecorder(this)

        buildUi()
        renderMessages()

        network = NetworkManager(
            context = applicationContext,
            myId = myId,
            myName = myName,
            onMessageReceived = { msg ->
                if (msg.roomId == roomId) {
                    store.saveMessage(msg, incrementUnread = false)
                    runOnUiThread {
                        ChadNotifier.playQuickFeedback(this)
                        renderMessages()
                        scrollToBottom()
                    }
                    network.sendAckPacket(roomId, msg.msgUid, 3, encKey)
                }
            },
            onStatusUpdate = { msgUid, st ->
                store.updateMessageStatus(msgUid, st)
                runOnUiThread { renderMessages() }
            },
            onTyping = { rId, sender ->
                if (rId == roomId && sender.isNotEmpty()) {
                    runOnUiThread { subtitleView.text = "$sender يكتب الآن..." }
                    subtitleView.postDelayed({ updateSubtitle() }, 2500)
                }
            },
            onCallInvite = { rId, caller, isVideo, _ ->
                if (rId == roomId) {
                    runOnUiThread {
                        val kind = if (isVideo) "فيديو 🎥" else "صوتية 📞"
                        Toast.makeText(this, "دعوة مكالمة $kind من $caller", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onConnectionState = { connected ->
                runOnUiThread { updateSubtitle(connected) }
            }
        )
        network.subscribeRoom(roomId, encKey)
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ChadLogoBackground(isDark)
        }

        // الشريط العلوي
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor(if (isDark) "#DD0D1B24" else "#EE0F6B5B"))
            setPadding(dp(8), dp(10), dp(8), dp(10))
            gravity = Gravity.CENTER_VERTICAL
        }

        val backBtn = iconBtn("↩") { finish() }
        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(6)
            }
        }
        infoCol.addView(TextView(this).apply {
            text = roomTitle
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        })
        subtitleView = TextView(this).apply {
            setTextColor(Color.parseColor("#B8E6DC"))
            textSize = 11f
        }
        infoCol.addView(subtitleView)
        updateSubtitle()

        header.addView(backBtn)
        header.addView(infoCol)
        header.addView(iconBtn("📞") { startCallInvite(false) })
        header.addView(iconBtn("🎥") { startCallInvite(true) })
        header.addView(iconBtn("⋮") { showMenuDialog() })

        // منطقة الرسائل
        scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
        }
        messagesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        scrollView.addView(messagesContainer)

        // شريط معاينة الرد
        replyBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor(if (isDark) "#EE162A36" else "#EEF2F7F6"))
            setPadding(dp(12), dp(6), dp(10), dp(6))
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }
        replyTextView = TextView(this).apply {
            setTextColor(Color.parseColor("#00E5B4"))
            textSize = 12f
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        replyBar.addView(replyTextView)
        replyBar.addView(iconBtn("✕") { clearReply() })

        // شريط الإرسال
        val inputBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor(if (isDark) "#EE0D1B24" else "#FFFFFFFF"))
            setPadding(dp(6), dp(7), dp(6), dp(7))
            gravity = Gravity.CENTER_VERTICAL
        }

        val emojiBtn = iconBtn("😊") { showEmojiPicker() }
        messageInput = EditText(this).apply {
            hint = "اكتب رسالة..."
            setHintTextColor(Color.parseColor("#8CA1AC"))
            setTextColor(if (isDark) Color.WHITE else Color.parseColor("#11212A"))
            textSize = 15f
            maxLines = 4
            background = roundedBg(if (isDark) "#18303E" else "#EFF3F6", 20f)
            setPadding(dp(14), dp(9), dp(14), dp(9))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(4), 0, dp(4), 0)
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                    val now = System.currentTimeMillis()
                    if (!s.isNullOrEmpty() && now - lastTypingSent > 2500L) {
                        lastTypingSent = now
                        network.sendTyping(roomId, encKey)
                    }
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }

        micBtn = iconBtn("🎤") { toggleVoiceRecording() }
        val sendBtn = Button(this).apply {
            text = "➤"
            textSize = 16f
            setTextColor(Color.parseColor("#062019"))
            background = roundedBg("#00E5B4", 22f)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(4) }
            setOnClickListener { sendTextMessage() }
        }

        inputBar.addView(emojiBtn)
        inputBar.addView(messageInput)
        inputBar.addView(micBtn)
        inputBar.addView(sendBtn)

        root.addView(header)
        root.addView(scrollView)
        root.addView(replyBar)
        root.addView(inputBar)
        setContentView(root)
    }

    private fun renderMessages() {
        messagesContainer.removeAllViews()
        val list = store.getMessages(roomId, searchFilter)
        list.forEach { msg -> addBubble(msg) }
        scrollToBottom()
    }

    private fun addBubble(msg: ChatMessage) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (msg.isMine) Gravity.START else Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(3), 0, dp(3)) }
        }

        val bgHex = if (msg.isMine) {
            if (isDark) "#0E5245" else "#D9FDD3"
        } else {
            if (isDark) "#1A2E3A" else "#FFFFFF"
        }

        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(bgHex, 15f)
            setPadding(dp(12), dp(8), dp(12), dp(7))
            setOnLongClickListener {
                showMessageActions(msg)
                true
            }
        }

        if (!msg.isMine) {
            bubble.addView(TextView(this).apply {
                text = msg.senderName
                setTextColor(Color.parseColor("#00E5B4"))
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
            })
        }

        if (msg.replyPreview.isNotBlank()) {
            bubble.addView(TextView(this).apply {
                text = "↩ ${msg.replyPreview}"
                setTextColor(Color.parseColor(if (isDark) "#BFEFE4" else "#2B5B4E"))
                textSize = 11f
                background = roundedBg(if (isDark) "#33000000" else "#16000000", 8f)
                setPadding(dp(8), dp(4), dp(8), dp(4))
                maxLines = 1
            })
        }

        if (msg.msgType == "voice" && msg.mediaBase64.isNotEmpty()) {
            val playBtn = Button(this).apply {
                text = "▶ تشغيل رسالة صوتية"
                textSize = 13f
                setTextColor(Color.WHITE)
                background = roundedBg("#00A884", 12f)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener {
                    text = "⏸ جاري التشغيل..."
                    voiceRecorder.playBase64(msg.mediaBase64) {
                        runOnUiThread { text = "▶ تشغيل رسالة صوتية" }
                    }
                }
            }
            bubble.addView(playBtn)
        } else {
            bubble.addView(TextView(this).apply {
                text = msg.text
                setTextColor(if (isDark) Color.WHITE else Color.parseColor("#11212A"))
                textSize = 15f
                maxWidth = (resources.displayMetrics.widthPixels * 0.78).toInt()
            })
        }

        val tick = if (msg.isMine) {
            when (msg.status) {
                3 -> " ✓✓"
                2 -> " ✓✓"
                else -> " ✓"
            }
        } else ""

        bubble.addView(TextView(this).apply {
            text = "${timeFormat.format(Date(msg.timestamp))}$tick"
            setTextColor(
                if (msg.isMine && msg.status == 3) Color.parseColor("#53BDEB")
                else Color.parseColor(if (isDark) "#9CB4BE" else "#647680")
            )
            textSize = 10f
            gravity = Gravity.END
            setPadding(0, dp(2), 0, 0)
        })

        row.addView(bubble)
        messagesContainer.addView(row)
    }

    private fun sendTextMessage() {
        val text = messageInput.text.toString().trim()
        if (text.isEmpty()) return
        val msg = ChatMessage(
            msgUid = UUID.randomUUID().toString(),
            roomId = roomId,
            senderId = myId,
            senderName = myName,
            text = text,
            msgType = "text",
            isMine = true,
            timestamp = System.currentTimeMillis(),
            status = 1,
            replyToUid = replyToUid,
            replyPreview = replyPreview
        )
        messageInput.setText("")
        clearReply()
        store.saveMessage(msg, incrementUnread = false)
        renderMessages()
        network.sendChatMessage(msg, encKey) { ok ->
            if (!ok) runOnUiThread {
                Toast.makeText(this, "تم حفظ الرسالة — تأكد من الإنترنت", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun toggleVoiceRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            return
        }
        if (!voiceRecorder.isRecording) {
            if (voiceRecorder.startRecording()) {
                micBtn.text = "⏹"
                Toast.makeText(this, "جاري التسجيل... اضغط للإرسال", Toast.LENGTH_SHORT).show()
            }
        } else {
            micBtn.text = "🎤"
            val encoded = voiceRecorder.stopAndEncodeBase64()
            if (encoded.isNullOrEmpty()) return
            val msg = ChatMessage(
                msgUid = UUID.randomUUID().toString(),
                roomId = roomId,
                senderId = myId,
                senderName = myName,
                text = "رسالة صوتية",
                msgType = "voice",
                isMine = true,
                timestamp = System.currentTimeMillis(),
                status = 1,
                mediaBase64 = encoded
            )
            store.saveMessage(msg, incrementUnread = false)
            renderMessages()
            network.sendChatMessage(msg, encKey)
        }
    }

    private fun showMessageActions(msg: ChatMessage) {
        val actions = arrayOf("رد على الرسالة ↩", "نسخ النص 📋", "حذف الرسالة 🗑")
        AlertDialog.Builder(this)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> {
                        replyToUid = msg.msgUid
                        replyPreview = if (msg.msgType == "voice") "🎤 رسالة صوتية" else msg.text.take(40)
                        replyTextView.text = "رد على: $replyPreview"
                        replyBar.visibility = View.VISIBLE
                    }
                    1 -> {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("chat", msg.text))
                        Toast.makeText(this, "تم النسخ", Toast.LENGTH_SHORT).show()
                    }
                    2 -> {
                        store.deleteMessage(msg.msgUid)
                        renderMessages()
                    }
                }
            }
            .show()
    }

    private fun startCallInvite(isVideo: Boolean) {
        network.sendCallInvite(roomId, isVideo, encKey)
        val kind = if (isVideo) "الفيديو" else "الصوتية"
        Toast.makeText(this, "تم إرسال إشارة مكالمة $kind — سيتم ربط شاشة WebRTC بالخطوة القادمة", Toast.LENGTH_LONG).show()
    }

    private fun showEmojiPicker() {
        val emojis = arrayOf("😀", "😂", "❤️", "👍", "🔥", "🙏", "😍", "🎉", "🤝", "⚡")
        AlertDialog.Builder(this)
            .setTitle("إيموجي سريع")
            .setItems(emojis) { _, i -> messageInput.append(emojis[i]) }
            .show()
    }

    private fun showMenuDialog() {
        val opts = arrayOf("بحث داخل المحادثة", "تعديل مفتاح التشفير 🔒", "مسح الرسائل")
        AlertDialog.Builder(this)
            .setItems(opts) { _, which ->
                when (which) {
                    0 -> {
                        val input = EditText(this).apply { setText(searchFilter) }
                        AlertDialog.Builder(this).setTitle("بحث").setView(input)
                            .setPositiveButton("بحث") { _, _ ->
                                searchFilter = input.text.toString().trim()
                                renderMessages()
                            }
                            .setNeutralButton("الكل") { _, _ ->
                                searchFilter = ""
                                renderMessages()
                            }.show()
                    }
                    1 -> {
                        val input = EditText(this).apply { setText(encKey); hint = "مفتاح سري مشترك" }
                        AlertDialog.Builder(this).setTitle("مفتاح التشفير").setView(input)
                            .setPositiveButton("حفظ") { _, _ ->
                                encKey = input.text.toString().trim()
                                store.upsertRoom(roomId, roomTitle, encKey)
                                network.updateRoomKey(roomId, encKey)
                                updateSubtitle()
                            }.show()
                    }
                    2 -> {
                        store.clearRoomMessages(roomId)
                        renderMessages()
                    }
                }
            }.show()
    }

    private fun updateSubtitle(connected: Boolean = true) {
        val enc = if (encKey.isNotBlank()) "🔒 مشفّرة AES-256" else "بدون مفتاح سري"
        val st = if (connected) "متصل" else "جاري الاتصال..."
        subtitleView.text = "$st • $enc"
    }

    private fun clearReply() {
        replyToUid = ""
        replyPreview = ""
        replyBar.visibility = View.GONE
    }

    private fun scrollToBottom() {
        scrollView.post { scrollView.fullScroll(View.FOCUS_DOWN) }
    }

    private fun iconBtn(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 15f
        setTextColor(Color.WHITE)
        background = roundedBg("#254252", 14f)
        layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginStart = dp(4) }
        setOnClickListener { onClick() }
    }

    private fun roundedBg(hex: String, radiusDp: Float) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusDp * resources.displayMetrics.density
        setColor(Color.parseColor(hex))
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        super.onDestroy()
        voiceRecorder.cancelRecording()
        voiceRecorder.stopPlayback()
        network.stopAll()
        store.close()
    }
}
