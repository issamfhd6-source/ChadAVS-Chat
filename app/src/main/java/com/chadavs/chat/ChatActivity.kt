package com.chadavs.chat

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayOutputStream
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
    private lateinit var attachBtn: TextView
    private lateinit var pendingBar: LinearLayout
    private lateinit var pendingTextView: TextView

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

    // مرفق بانتظار الضغط على زر الإرسال
    private var pendingType = ""
    private var pendingLabel = ""
    private var pendingBase64 = ""

    private val timeFormat = SimpleDateFormat("hh:mm a", Locale("ar"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ErrorLogger.init(this)
        SecurityVault.applyScreenSecurity(this)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL

        val prefs = getSharedPreferences("chadavs_prefs", Context.MODE_PRIVATE)
        isDark = prefs.getBoolean("dark_theme", true)
        UiStyle.applySystemBars(this, isDark)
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
        renderMessages(animateLast = false)

        network = NetworkManager(
            context = applicationContext,
            myId = myId,
            myName = myName,
            onMessageReceived = { msg ->
                if (msg.roomId == roomId) {
                    store.saveMessage(msg, incrementUnread = false)
                    runOnUiThread {
                        ChadNotifier.playQuickFeedback(this)
                        renderMessages(animateLast = true)
                    }
                    network.sendAckPacket(roomId, msg.msgUid, 3, encKey)
                }
            },
            onStatusUpdate = { uid, st ->
                store.updateMessageStatus(uid, st)
                runOnUiThread { renderMessages(animateLast = false) }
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
                        AlertDialog.Builder(this)
                            .setTitle("مكالمة ${if (isVideo) "فيديو" else "صوتية"} واردة")
                            .setMessage("من: $caller")
                            .setPositiveButton("رد") { _, _ -> openCallScreen(callCode, isVideo, caller) }
                            .setNegativeButton("رفض", null).show()
                    }
                }
            },
            onConnectionState = { connected ->
                runOnUiThread { updateSubtitle(connected) }
            }
        )
        network.subscribeRoom(roomId, encKey)
    }

    override fun onResume() {
        super.onResume()
        activeRoomId = roomId
        store.markRoomRead(roomId)
    }

    override fun onPause() {
        super.onPause()
        if (activeRoomId == roomId) activeRoomId = null
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiStyle.backgroundDrawable(this@ChatActivity, isDark)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = UiStyle.headerGradient(isDark)
            setPadding(dp(10), dp(12), dp(10), dp(12))
            gravity = Gravity.CENTER_VERTICAL
        }

        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
            }
        }
        infoCol.addView(TextView(this).apply {
            text = roomTitle
            setTextColor(Color.WHITE)
            textSize = 16.5f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        })
        subtitleView = TextView(this).apply {
            setTextColor(Color.parseColor("#B8E6DC"))
            textSize = 11f
        }
        infoCol.addView(subtitleView)
        updateSubtitle()

        header.addView(UiStyle.iconPill(this, "‹", isDark, 36) { finish() })
        header.addView(infoCol)
        header.addView(UiStyle.iconPill(this, "✆", isDark, 36) { startCall(false) })
        header.addView(UiStyle.iconPill(this, "▷", isDark, 36) { startCall(true) })
        header.addView(UiStyle.iconPill(this, "⋮", isDark, 36) { showMenuDialog() })

        pinnedBar = TextView(this).apply {
            background = UiStyle.glassCard(this@ChatActivity, "#990E2532", "#3300E5B4", 0f, 1)
            setTextColor(Color.parseColor("#00F5C4"))
            textSize = 12f
            setPadding(dp(14), dp(7), dp(14), dp(7))
            maxLines = 1
            setOnClickListener {
                BackupManager.setPinnedText(this@ChatActivity, roomId, "")
                updatePinnedBar()
            }
        }
        updatePinnedBar()

        scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
        }
        messagesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(12))
        }
        scrollView.addView(messagesContainer)

        replyBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = UiStyle.glassCard(this@ChatActivity, "#CC0D2330", "#4400E5B4", 10f)
            setPadding(dp(12), dp(6), dp(8), dp(6))
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }
        replyTextView = TextView(this).apply {
            setTextColor(Color.parseColor("#00F5C4"))
            textSize = 12f; maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        replyBar.addView(replyTextView)
        replyBar.addView(UiStyle.iconPill(this, "×", isDark, 28) { clearReply() })

        // شريط معاينة المرفق قبل الضغط على إرسال
        pendingBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = UiStyle.glassCard(this@ChatActivity, "#CC0E2E2B", "#5500F5C4", 12f)
            setPadding(dp(12), dp(7), dp(8), dp(7))
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }
        pendingTextView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 12.5f; maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        pendingBar.addView(pendingTextView)
        pendingBar.addView(UiStyle.iconPill(this, "×", isDark, 28) { clearPending() })

        val inputBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor(if (isDark) "#E6061119" else "#F2FFFFFF"))
            setPadding(dp(8), dp(8), dp(8), dp(8))
            gravity = Gravity.CENTER_VERTICAL
        }

        messageInput = EditText(this).apply {
            hint = "اكتب رسالة..."
            setHintTextColor(Color.parseColor("#8CA1AC"))
            setTextColor(if (isDark) Color.WHITE else Color.parseColor("#11212A"))
            textSize = UiStyle.getFontSize(this@ChatActivity)
            maxLines = 4
            background = UiStyle.glassCard(
                this@ChatActivity,
                if (isDark) "#99112432" else "#EFF3F6",
                if (isDark) "#3300E5B4" else "#220F6B5B", 22f
            )
            setPadding(dp(14), dp(9), dp(14), dp(9))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(5), 0, dp(5), 0)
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

        attachBtn = UiStyle.iconPill(this, "⊕", isDark, 38) { showAttachMenu() }
        val sendBtn = TextView(this).apply {
            text = "↑"; textSize = 20f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#041B15"))
            background = UiStyle.gradientPill(this@ChatActivity, "#00F5C4", "#00C2A8", 22f)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginStart = dp(4) }
            setOnClickListener { handleSendClick() }
        }

        inputBar.addView(UiStyle.iconPill(this, "☺", isDark, 38) { showEmojiGrid() })
        inputBar.addView(messageInput)
        inputBar.addView(attachBtn)
        inputBar.addView(sendBtn)

        root.addView(header); root.addView(pinnedBar); root.addView(scrollView)
        root.addView(replyBar); root.addView(pendingBar); root.addView(inputBar)
        setContentView(root)
    }

    private fun renderMessages(animateLast: Boolean) {
        messagesContainer.removeAllViews()
        val list = store.getMessages(roomId, searchFilter)
        list.forEachIndexed { idx, msg ->
            val v = buildMessageRow(msg)
            messagesContainer.addView(v)
            if (animateLast && idx == list.lastIndex) UiStyle.animateIncoming(v)
        }
        scrollView.post { scrollView.fullScroll(View.FOCUS_DOWN) }
    }

    private fun buildMessageRow(msg: ChatMessage): View {
        val fontSize = UiStyle.getFontSize(this)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (msg.isMine) Gravity.START else Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(6), 0, dp(6)) }
        }

        // شفاف بالكامل — الكتابة فقط ظاهرة فوق الشعار
        val holder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiStyle.chatBubble(this@ChatActivity, msg.isMine, isDark)
            setPadding(dp(4), dp(2), dp(4), dp(2))
            setOnLongClickListener { showMessageActions(msg); true }
        }

        if (!msg.isMine) {
            val colors = arrayOf("#00F5C4", "#54A0FF", "#FF9F43", "#F368E0", "#48DBFB")
            val c = colors[(msg.senderId.hashCode() and 0x7FFFFFFF) % colors.size]
            holder.addView(TextView(this).apply {
                text = msg.senderName
                setTextColor(Color.parseColor(c))
                textSize = (fontSize - 3.5f).coerceAtLeast(11f)
                typeface = Typeface.DEFAULT_BOLD
                setShadowLayer(4f, 0f, 1f, Color.BLACK)
            })
        }

        if (msg.replyPreview.isNotBlank()) {
            holder.addView(TextView(this).apply {
                text = "│ ${msg.replyPreview}"
                setTextColor(Color.parseColor("#00F5C4"))
                textSize = (fontSize - 3.5f).coerceAtLeast(11f)
                setShadowLayer(3f, 0f, 1f, Color.BLACK)
                maxLines = 1
            })
        }

        when {
            msg.msgType == "voice" && msg.mediaBase64.isNotEmpty() -> {
                holder.addView(TextView(this).apply {
                    text = "▷ تشغيل مقطع صوتي"
                    textSize = (fontSize - 1f).coerceAtLeast(13f)
                    setTextColor(Color.parseColor("#00F5C4"))
                    setShadowLayer(4f, 0f, 1f, Color.BLACK)
                    setOnClickListener {
                        text = "⏸ جاري التشغيل..."
                        voiceRecorder.playBase64(msg.mediaBase64) {
                            runOnUiThread { text = "▷ تشغيل مقطع صوتي" }
                        }
                    }
                })
            }
            msg.msgType == "image" && msg.mediaBase64.isNotEmpty() -> {
                try {
                    val bytes = Base64.decode(msg.mediaBase64, Base64.NO_WRAP)
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    holder.addView(ImageView(this).apply {
                        setImageBitmap(bmp)
                        adjustViewBounds = true
                        maxWidth = (resources.displayMetrics.widthPixels * 0.65).toInt()
                        maxHeight = dp(240)
                        setOnClickListener {
    private fun buildMessageRow(msg: ChatMessage): View {
        val fontSize = UiStyle.getFontSize(this)
        val sideGap = dp(72) // مسافة فارغة من الجهة المقابلة لصنع شكل الدرج (أخذ ورد)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (msg.isMine) Gravity.START else Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(
                    if (msg.isMine) 0 else sideGap,
                    dp(5),
                    if (msg.isMine) sideGap else 0,
                    dp(5)
                )
            }
        }

        // خط عمودي رفيع على طرف المرسل ليظهر تسلسل الأخذ والرد بوضوح
        val rowInner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val accentBar = View(this).apply {
            setBackgroundColor(Color.parseColor(if (msg.isMine) "#00F5C4" else "#54A0FF"))
            layoutParams = LinearLayout.LayoutParams(dp(3), ViewGroup.LayoutParams.MATCH_PARENT).apply {
                if (msg.isMine) marginEnd = dp(8) else marginStart = dp(8)
            }
        }

        val holder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiStyle.chatBubble(this@ChatActivity, msg.isMine, isDark)
            setPadding(dp(2), dp(2), dp(2), dp(2))
            setOnLongClickListener { showMessageActions(msg); true }
        }

        if (!msg.isMine) {
            holder.addView(TextView(this).apply {
                text = msg.senderName
                setTextColor(Color.parseColor("#54A0FF"))
                textSize = (fontSize - 3.5f).coerceAtLeast(11f)
                typeface = Typeface.DEFAULT_BOLD
                setShadowLayer(4f, 0f, 1f, Color.BLACK)
            })
        }

        if (msg.replyPreview.isNotBlank()) {
            holder.addView(TextView(this).apply {
                text = "│ ${msg.replyPreview}"
                setTextColor(Color.parseColor("#00F5C4"))
                textSize = (fontSize - 3.5f).coerceAtLeast(11f)
                setShadowLayer(3f, 0f, 1f, Color.BLACK)
                maxLines = 1
            })
        }

        when {
            msg.msgType == "voice" && msg.mediaBase64.isNotEmpty() -> {
                holder.addView(TextView(this).apply {
                    text = "▷ تشغيل مقطع صوتي"
                    textSize = (fontSize - 1f).coerceAtLeast(13f)
                    setTextColor(Color.parseColor("#00F5C4"))
                    setShadowLayer(4f, 0f, 1f, Color.BLACK)
                    setOnClickListener {
                        text = "⏸ جاري التشغيل..."
                        voiceRecorder.playBase64(msg.mediaBase64) {
                            runOnUiThread { text = "▷ تشغيل مقطع صوتي" }
                        }
                    }
                })
            }
            msg.msgType == "image" && msg.mediaBase64.isNotEmpty() -> {
                try {
                    val bytes = Base64.decode(msg.mediaBase64, Base64.NO_WRAP)
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    holder.addView(ImageView(this).apply {
                        setImageBitmap(bmp); adjustViewBounds = true
                        maxWidth = (resources.displayMetrics.widthPixels * 0.60).toInt()
                        maxHeight = dp(240)
                        setOnClickListener {
                            val full = ImageView(this@ChatActivity).apply {
                                setImageBitmap(bmp); adjustViewBounds = true; setPadding(dp(8), dp(8), dp(8), dp(8))
                            }
                            AlertDialog.Builder(this@ChatActivity).setView(full).setPositiveButton("إغلاق", null).show()
                        }
                    })
                } catch (_: Exception) {}
                if (msg.text.isNotBlank() && msg.text != "صورة") holder.addView(messageTextView(msg.text, msg.isMine, fontSize))
            }
            msg.msgType == "file" -> holder.addView(messageTextView("ملف: ${msg.text}", msg.isMine, fontSize))
            else -> holder.addView(messageTextView(msg.text, msg.isMine, fontSize))
        }

        val star = if (BackupManager.isStarred(this, msg.msgUid)) "★ " else ""
        val tick = if (msg.isMine) (if (msg.status >= 2) " ✓✓" else " ✓") else ""
        holder.addView(TextView(this).apply {
            text = "$star${timeFormat.format(Date(msg.timestamp))}$tick"
            setTextColor(
                if (msg.isMine && msg.status == 3) Color.parseColor("#53BDEB")
                else Color.parseColor(if (isDark) "#B6CED8" else "#2E434D")
            )
            textSize = 10f
            gravity = if (msg.isMine) Gravity.START else Gravity.END
            setShadowLayer(3f, 0f, 1f, if (isDark) Color.BLACK else Color.WHITE)
        })

        if (msg.isMine) { rowInner.addView(accentBar); rowInner.addView(holder) }
        else { rowInner.addView(holder); rowInner.addView(accentBar) }
        row.addView(rowInner)
        return row
    }
    
    }

    private fun messageTextView(content: String, isMine: Boolean, fontSize: Float) = TextView(this).apply {
        text = content
        textSize = fontSize
        setTextColor(
            if (isMine) Color.parseColor(if (isDark) "#B8FFE9" else "#064D3E")
            else if (isDark) Color.WHITE else Color.parseColor("#0D1F28")
        )
        maxWidth = (resources.displayMetrics.widthPixels * 0.80).toInt()
        setShadowLayer(5f, 0f, 1.5f, if (isDark) Color.BLACK else Color.WHITE)
    }

    private fun handleSendClick() {
        val typed = messageInput.text.toString().trim()
        if (pendingType.isNotEmpty() && pendingBase64.isNotEmpty()) {
            val caption = typed.ifEmpty { pendingLabel }
            val msg = ChatMessage(
                msgUid = UUID.randomUUID().toString(), roomId = roomId, senderId = myId,
                senderName = myName, text = caption, msgType = pendingType, isMine = true,
                timestamp = System.currentTimeMillis(), status = 1,
                replyToUid = replyToUid, replyPreview = replyPreview, mediaBase64 = pendingBase64
            )
            clearPending(); messageInput.setText(""); clearReply()
            store.saveMessage(msg, incrementUnread = false); renderMessages(animateLast = true)
            network.sendChatMessage(msg, encKey) { ok ->
                if (!ok) runOnUiThread { Toast.makeText(this, "المرفق كبير على السيرفر المجاني", Toast.LENGTH_LONG).show() }
            }
            return
        }
        if (typed.isEmpty()) return
        val msg = ChatMessage(
            msgUid = UUID.randomUUID().toString(), roomId = roomId, senderId = myId,
            senderName = myName, text = typed, msgType = "text", isMine = true,
            timestamp = System.currentTimeMillis(), status = 1,
            replyToUid = replyToUid, replyPreview = replyPreview
        )
        messageInput.setText(""); clearReply()
        store.saveMessage(msg, incrementUnread = false); renderMessages(animateLast = true)
        network.sendChatMessage(msg, encKey) { ok ->
            if (!ok) runOnUiThread { Toast.makeText(this, "محفوظة — تحقق من الإنترنت", Toast.LENGTH_SHORT).show() }
        }
    }

    private fun showAttachMenu() {
        val labelVoice = if (voiceRecorder.isRecording) "إيقاف وتجهيز الصوت ■" else "تسجيل رسالة صوتية"
        val items = arrayOf("اختيار صورة", labelVoice, "اختيار ملف صغير", "ردود سريعة جاهزة")
        AlertDialog.Builder(this).setTitle("إرفاق").setItems(items) { _, i ->
            when (i) {
                0 -> startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }, REQ_IMAGE)
                1 -> toggleVoiceRecording()
                2 -> startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).apply { type = "*/*" }, REQ_FILE)
                3 -> {
                    val quick = BackupManager.getQuickReplies()
                    AlertDialog.Builder(this).setTitle("رد سريع").setItems(quick) { _, idx ->
                        messageInput.setText(quick[idx])
                    }.show()
                }
            }
        }.show()
    }

    private fun showEmojiGrid() {
        val emojis = arrayOf(
            "😀","😂","😍","🥰","😎","🤩","😢","😭","😡","🤔","🤗","🙏",
            "👍","👎","👏","🤝","💪","🔥","❤️","💚","💙","💔","⭐","✨",
            "🎉","🥳","🌹","☕","📱","🔒","🎤","📞","🎥","✅","❌","⚡"
        )
        val grid = GridLayout(this).apply { columnCount = 6; setPadding(dp(12), dp(12), dp(12), dp(12)) }
        val dialog = AlertDialog.Builder(this).setTitle("الإيموجي").setView(grid).create()
        emojis.forEach { e ->
            grid.addView(TextView(this).apply {
                text = e; textSize = 24f; gravity = Gravity.CENTER; setPadding(dp(8), dp(8), dp(8), dp(8))
                setOnClickListener { messageInput.append(e); dialog.dismiss() }
            })
        }
        dialog.show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        try {
            if (requestCode == REQ_IMAGE) {
                val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return
                val ratio = minOf(1f, 340f / maxOf(bmp.width, bmp.height))
                val scaled = Bitmap.createScaledBitmap(bmp, (bmp.width * ratio).toInt(), (bmp.height * ratio).toInt(), true)
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 50, out)
                stagePending("image", "صورة", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP), "صورة جاهزة للإرسال — اضغط ↑")
            } else if (requestCode == REQ_FILE) {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return
                if (bytes.size > 120_000) {
                    Toast.makeText(this, "الملف كبير جداً (الحد 120KB)", Toast.LENGTH_SHORT).show(); return
                }
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "file.bin"
                stagePending("file", name, Base64.encodeToString(bytes, Base64.NO_WRAP), "ملف جاهز: $name — اضغط ↑")
            }
        } catch (e: Exception) {
            ErrorLogger.logError("AttachResult", e)
        }
    }

    private fun toggleVoiceRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 101); return
        }
        if (!voiceRecorder.isRecording) {
            if (voiceRecorder.startRecording()) {
                attachBtn.text = "■"
                Toast.makeText(this, "جاري التسجيل... اضغط ■ لتجهيز المقطع", Toast.LENGTH_SHORT).show()
            }
        } else {
            attachBtn.text = "⊕"
            val encoded = voiceRecorder.stopAndEncodeBase64() ?: return
            stagePending("voice", "رسالة صوتية", encoded, "مقطع صوتي جاهز — اضغط ↑ للإرسال")
        }
    }

    private fun stagePending(type: String, label: String, base64: String, preview: String) {
        pendingType = type; pendingLabel = label; pendingBase64 = base64
        pendingTextView.text = preview
        pendingBar.visibility = View.VISIBLE
    }

    private fun clearPending() {
        pendingType = ""; pendingLabel = ""; pendingBase64 = ""
        pendingBar.visibility = View.GONE
    }

    private fun showMessageActions(msg: ChatMessage) {
        val starLabel = if (BackupManager.isStarred(this, msg.msgUid)) "إزالة النجمة" else "تمييز بنجمة ★"
        AlertDialog.Builder(this).setItems(arrayOf("رد ↩", starLabel, "تثبيت", "نسخ", "حذف")) { _, w ->
            when (w) {
                0 -> {
                    replyToUid = msg.msgUid; replyPreview = msg.text.take(40)
                    replyTextView.text = "رد على: $replyPreview"; replyBar.visibility = View.VISIBLE
                }
                1 -> { BackupManager.toggleStar(this, msg.msgUid); renderMessages(false) }
                2 -> { BackupManager.setPinnedText(this, roomId, msg.text); updatePinnedBar() }
                3 -> {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("chat", msg.text))
                }
                4 -> { store.deleteMessage(msg.msgUid); renderMessages(false) }
            }
        }.show()
    }

    private fun startCall(isVideo: Boolean) =
        openCallScreen(network.sendCallInvite(roomId, isVideo, encKey), isVideo, roomTitle)

    private fun openCallScreen(callCode: String, isVideo: Boolean, title: String) {
        startActivity(Intent(this, CallActivity::class.java).apply {
            putExtra("call_code", callCode); putExtra("is_video", isVideo); putExtra("caller_name", title)
        })
    }

    private fun showMenuDialog() {
        val opts = arrayOf("بحث بالرسائل", "الرسائل المؤقتة", "مفتاح التشفير", "مسح الرسائل")
        AlertDialog.Builder(this).setItems(opts) { _, w ->
            when (w) {
                0 -> {
                    val input = EditText(this).apply { setText(searchFilter) }
                    AlertDialog.Builder(this).setTitle("بحث").setView(input)
                        .setPositiveButton("بحث") { _, _ -> searchFilter = input.text.toString().trim(); renderMessages(false) }
                        .setNeutralButton("الكل") { _, _ -> searchFilter = ""; renderMessages(false) }.show()
                }
                1 -> {
                    val labels = arrayOf("معطّل", "ساعة", "24 ساعة", "أسبوع")
                    val values = longArrayOf(0L, 3600L, 86400L, 604800L)
                    AlertDialog.Builder(this).setTitle("الرسائل المؤقتة").setItems(labels) { _, i ->
                        BackupManager.setDisappearSeconds(this, roomId, values[i])
                        BackupManager.purgeExpiredMessages(this, store, roomId); renderMessages(false)
                    }.show()
                }
                2 -> {
                    val input = EditText(this).apply { setText(encKey) }
                    AlertDialog.Builder(this).setTitle("مفتاح التشفير").setView(input)
                        .setPositiveButton("حفظ") { _, _ ->
                            encKey = input.text.toString().trim()
                            store.upsertRoom(roomId, roomTitle, encKey)
                            network.updateRoomKey(roomId, encKey); updateSubtitle()
                        }.show()
                }
                3 -> { store.clearRoomMessages(roomId); renderMessages(false) }
            }
        }.show()
    }

    private fun updatePinnedBar() {
        val p = BackupManager.getPinnedText(this, roomId)
        if (p.isBlank()) pinnedBar.visibility = View.GONE
        else { pinnedBar.visibility = View.VISIBLE; pinnedBar.text = "مثبتة: $p (اضغط لإلغاء)" }
    }

    private fun updateSubtitle(connected: Boolean = true) {
        subtitleView.text = "${if (connected) "متصل" else "جاري الاتصال..."} • ${if (encKey.isNotBlank()) "AES-256" else "بدون مفتاح"}"
    }

    private fun clearReply() { replyToUid = ""; replyPreview = ""; replyBar.visibility = View.GONE }
    private fun dp(v: Int): Int = UiStyle.dp(this, v)

    override fun onDestroy() {
        super.onDestroy()
        if (activeRoomId == roomId) activeRoomId = null
        voiceRecorder.cancelRecording(); voiceRecorder.stopPlayback()
        network.stopAll(); store.close()
    }

    companion object {
        @Volatile var activeRoomId: String? = null
        private const val REQ_IMAGE = 301
        private const val REQ_FILE = 302
    }
}
