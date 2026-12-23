package com.chadavs.chat

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
    private lateinit var pinnedBar: TextView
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
        SecurityVault.applyScreenSecurity(this)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL

        val prefs = getSharedPreferences("chadavs_prefs", Context.MODE_PRIVATE)
        isDark = prefs.getBoolean("dark_theme", true)
        myId = prefs.getString("user_id", "user") ?: "user"
        myName = prefs.getString("user_name", "مستخدم CHAD") ?: "مستخدم CHAD"

        roomId = intent.getStringExtra("room_id") ?: "chadavs-general"
        roomTitle = intent.getStringExtra("room_title") ?: roomId

        store = MessageStore(this)
        store.markRoomRead(roomId)
        BackupManager.purgeExpiredMessages(this, store, roomId)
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
                    }
                    network.sendAckPacket(roomId, msg.msgUid, 3, encKey)
                }
            },
            onStatusUpdate = { uid, st ->
                store.updateMessageStatus(uid, st)
                runOnUiThread { renderMessages() }
            },
            onTyping = { rId, sender ->
                if (rId == roomId && sender.isNotEmpty()) {
                    runOnUiThread { subtitleView.text = "$sender يكتب الآن..." }
                    subtitleView.postDelayed({ updateSubtitle() }, 2500)
                }
            },
            onCallInvite = { rId, caller, isVideo, callCode ->
                if (rId == roomId) {
                    runOnUiThread {
                        val kind = if (isVideo) "فيديو 🎥" else "صوتية 📞"
                        AlertDialog.Builder(this)
                            .setTitle("مكالمة $kind واردة")
                            .setMessage("من: $caller")
                            .setPositiveButton("رد") { _, _ -> openCallScreen(callCode, isVideo, caller) }
                            .setNegativeButton("رفض", null)
                            .show()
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

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor(if (isDark) "#DD0D1B24" else "#EE0F6B5B"))
            setPadding(dp(8), dp(10), dp(8), dp(10))
            gravity = Gravity.CENTER_VERTICAL
        }

        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(6)
            }
        }
        infoCol.addView(TextView(this).apply {
            text = roomTitle
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        })
        subtitleView = TextView(this).apply {
            setTextColor(Color.parseColor("#B8E6DC"))
            textSize = 11f
        }
        infoCol.addView(subtitleView)
        updateSubtitle()

        header.addView(iconBtn("↩") { finish() })
        header.addView(infoCol)
        header.addView(iconBtn("📞") { startCall(false) })
        header.addView(iconBtn("🎥") { startCall(true) })
        header.addView(iconBtn("⋮") { showMenuDialog() })

        pinnedBar = TextView(this).apply {
            setBackgroundColor(Color.parseColor(if (isDark) "#DD17303E" else "#E6D9F2EC"))
            setTextColor(Color.parseColor(if (isDark) "#00E5B4" else "#0F6B5B"))
            textSize = 12f
            setPadding(dp(12), dp(6), dp(12), dp(6))
            maxLines = 1
            setOnClickListener {
                BackupManager.setPinnedText(this@ChatActivity, roomId, "")
                updatePinnedBar()
                Toast.makeText(this@ChatActivity, "تم إلغاء التثبيت", Toast.LENGTH_SHORT).show()
            }
        }
        updatePinnedBar()

        scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
        }
        messagesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        scrollView.addView(messagesContainer)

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

        val inputBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor(if (isDark) "#EE0D1B24" else "#FFFFFFFF"))
            setPadding(dp(6), dp(7), dp(6), dp(7))
            gravity = Gravity.CENTER_VERTICAL
        }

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
            text = "➤"; textSize = 16f
            setTextColor(Color.parseColor("#062019"))
            background = roundedBg("#00E5B4", 22f)
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginStart = dp(4) }
            setOnClickListener { sendTextMessage(messageInput.text.toString().trim()) }
        }

        inputBar.addView(iconBtn("⚡") { showQuickToolsDialog() })
        inputBar.addView(messageInput)
        inputBar.addView(micBtn)
        inputBar.addView(sendBtn)

        root.addView(header)
        root.addView(pinnedBar)
        root.addView(scrollView)
        root.addView(replyBar)
        root.addView(inputBar)
        setContentView(root)
    }

    private fun renderMessages() {
        messagesContainer.removeAllViews()
        store.getMessages(roomId, searchFilter).forEach { addBubble(it) }
        scrollView.post { scrollView.fullScroll(View.FOCUS_DOWN) }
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
            setOnLongClickListener { showMessageActions(msg); true }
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
            bubble.addView(Button(this).apply {
                text = "▶ رسالة صوتية"
                textSize = 13f
                setTextColor(Color.WHITE)
                background = roundedBg("#00A884", 12f)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener {
                    text = "⏸ جاري التشغيل..."
                    voiceRecorder.playBase64(msg.mediaBase64) { runOnUiThread { text = "▶ رسالة صوتية" } }
                }
            })
        } else {
            bubble.addView(TextView(this).apply {
                text = msg.text
                setTextColor(if (isDark) Color.WHITE else Color.parseColor("#11212A"))
                textSize = 15f
                maxWidth = (resources.displayMetrics.widthPixels * 0.78).toInt()
            })
        }

        val star = if (BackupManager.isStarred(this, msg.msgUid)) "⭐ " else ""
        val tick = if (msg.isMine) (if (msg.status >= 2) " ✓✓" else " ✓") else ""
        bubble.addView(TextView(this).apply {
            text = "$star${timeFormat.format(Date(msg.timestamp))}$tick"
            setTextColor(
                if (msg.isMine && msg.status == 3) Color.parseColor("#53BDEB")
                else Color.parseColor(if (isDark) "#9CB4BE" else "#647680")
            )
            textSize = 10f
            gravity = Gravity.END
        })
        row.addView(bubble)
        messagesContainer.addView(row)
    }

    private fun sendTextMessage(text: String) {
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
            if (!ok) runOnUiThread { Toast.makeText(this, "محفوظة — تحقق من الإنترنت", Toast.LENGTH_SHORT).show() }
        }
    }

    private fun toggleVoiceRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            return
        }
        if (!voiceRecorder.isRecording) {
            if (voiceRecorder.startRecording()) micBtn.text = "⏹"
        } else {
            micBtn.text = "🎤"
            val encoded = voiceRecorder.stopAndEncodeBase64() ?: return
            val msg = ChatMessage(
                msgUid = UUID.randomUUID().toString(), roomId = roomId, senderId = myId,
                senderName = myName, text = "رسالة صوتية", msgType = "voice",
                isMine = true, timestamp = System.currentTimeMillis(), status = 1, mediaBase64 = encoded
            )
            store.saveMessage(msg, incrementUnread = false)
            renderMessages()
            network.sendChatMessage(msg, encKey)
        }
    }

    private fun showMessageActions(msg: ChatMessage) {
        val starLabel = if (BackupManager.isStarred(this, msg.msgUid)) "إزالة النجمة" else "تمييز بنجمة ⭐"
        val actions = arrayOf("رد ↩", starLabel, "تثبيت بأعلى المحادثة 📌", "نسخ 📋", "حذف 🗑")
        AlertDialog.Builder(this).setItems(actions) { _, which ->
            when (which) {
                0 -> {
                    replyToUid = msg.msgUid
                    replyPreview = if (msg.msgType == "voice") "🎤 رسالة صوتية" else msg.text.take(40)
                    replyTextView.text = "رد على: $replyPreview"
                    replyBar.visibility = View.VISIBLE
                }
                1 -> { BackupManager.toggleStar(this, msg.msgUid); renderMessages() }
                2 -> { BackupManager.setPinnedText(this, roomId, msg.text); updatePinnedBar() }
                3 -> {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("chat", msg.text))
                    Toast.makeText(this, "تم النسخ", Toast.LENGTH_SHORT).show()
                }
                4 -> { store.deleteMessage(msg.msgUid); renderMessages() }
            }
        }.show()
    }

    private fun showQuickToolsDialog() {
        val items = BackupManager.getQuickReplies() + arrayOf("😊😀 😂 ❤️ 🔥 👍 🙏 ⚡")
        AlertDialog.Builder(this).setTitle("ردود سريعة وإيموجي").setItems(items) { _, i ->
            if (i < BackupManager.getQuickReplies().size) sendTextMessage(items[i])
            else messageInput.append("🔥")
        }.show()
    }

    private fun startCall(isVideo: Boolean) {
        val code = network.sendCallInvite(roomId, isVideo, encKey)
        openCallScreen(code, isVideo, roomTitle)
    }

    private fun openCallScreen(callCode: String, isVideo: Boolean, title: String) {
        startActivity(Intent(this, CallActivity::class.java).apply {
            putExtra("call_code", callCode)
            putExtra("is_video", isVideo)
            putExtra("caller_name", title)
        })
    }

    private fun showMenuDialog() {
        val opts = arrayOf("بحث بالرسائل", "الرسائل المؤقتة (تدمير ذاتي)", "تعديل مفتاح التشفير 🔒", "مسح الرسائل")
        AlertDialog.Builder(this).setItems(opts) { _, which ->
            when (which) {
                0 -> {
                    val input = EditText(this).apply { setText(searchFilter) }
                    AlertDialog.Builder(this).setTitle("بحث").setView(input)
                        .setPositiveButton("بحث") { _, _ -> searchFilter = input.text.toString().trim(); renderMessages() }
                        .setNeutralButton("الكل") { _, _ -> searchFilter = ""; renderMessages() }.show()
                }
                1 -> {
                    val labels = arrayOf("معطّل", "بعد ساعة", "بعد 24 ساعة", "بعد أسبوع")
                    val values = longArrayOf(0L, 3600L, 86400L, 604800L)
                    AlertDialog.Builder(this).setTitle("الرسائل المؤقتة").setItems(labels) { _, i ->
                        BackupManager.setDisappearSeconds(this, roomId, values[i])
                        BackupManager.purgeExpiredMessages(this, store, roomId)
                        renderMessages()
                    }.show()
                }
                2 -> {
                    val input = EditText(this).apply { setText(encKey); hint = "مفتاح سري مشترك" }
                    AlertDialog.Builder(this).setTitle("مفتاح التشفير").setView(input)
                        .setPositiveButton("حفظ") { _, _ ->
                            encKey = input.text.toString().trim()
                            store.upsertRoom(roomId, roomTitle, encKey)
                            network.updateRoomKey(roomId, encKey)
                            updateSubtitle()
                        }.show()
                }
                3 -> { store.clearRoomMessages(roomId); renderMessages() }
            }
        }.show()
    }

    private fun updatePinnedBar() {
        val p = BackupManager.getPinnedText(this, roomId)
        if (p.isBlank()) pinnedBar.visibility = View.GONE
        else { pinnedBar.visibility = View.VISIBLE; pinnedBar.text = "📌 مثبتة: $p  (اضغط لإلغاء)" }
    }

    private fun updateSubtitle(connected: Boolean = true) {
        val enc = if (encKey.isNotBlank()) "🔒 AES-256" else "بدون مفتاح"
        subtitleView.text = "${if (connected) "متصل" else "جاري الاتصال..."} • $enc"
    }

    private fun clearReply() { replyToUid = ""; replyPreview = ""; replyBar.visibility = View.GONE }

    private fun iconBtn(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; textSize = 14f; setTextColor(Color.WHITE)
        background = roundedBg("#254252", 14f)
        layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginStart = dp(3) }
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
