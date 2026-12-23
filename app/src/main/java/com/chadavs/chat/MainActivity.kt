package com.chadavs.chat

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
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
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var store: MessageStore
    private lateinit var network: NetworkManager
    private lateinit var roomsContainer: LinearLayout
    private lateinit var statusView: TextView
    private lateinit var archiveBtn: Button
    private lateinit var vaultBtn: Button
    private lateinit var searchInput: EditText

    private var isDark = true
    private var viewMode = "normal" // normal | archived | vault
    private var searchQuery = ""
    private var appUnlocked = false
    private val timeFormat = SimpleDateFormat("hh:mm a", Locale("ar"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ErrorLogger.init(this)
        ChadNotifier.ensureChannel(this)
        SecurityVault.applyScreenSecurity(this)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL

        prefs = getSharedPreferences("chadavs_prefs", Context.MODE_PRIVATE)
        isDark = prefs.getBoolean("dark_theme", true)
        store = MessageStore(this)

        val myId = prefs.getString("user_id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("user_id", it).apply()
        }
        val myName = prefs.getString("user_name", null) ?: "CHAD_${(100..999).random()}".also {
            prefs.edit().putString("user_name", it).apply()
        }

        if (store.getAllRooms().isEmpty()) {
            store.upsertRoom("chadavs-general", "مجلس CHAD A.V.S العام", "")
        }

        buildUi()
        if (SecurityVault.isAppLockEnabled(this)) {
            SecurityVault.promptUnlock(
                this,
                title = "قفل تطبيق CHAD A.V.S 🔒",
                onSuccess = {
                    appUnlocked = true
                    renderRooms()
                },
                onCancel = { finish() }
            )
        } else {
            appUnlocked = true
        }

        network = NetworkManager(
            context = applicationContext,
            myId = myId,
            myName = myName,
            onMessageReceived = { msg ->
                val isMuted = getStringSet("muted_rooms").contains(msg.roomId)
                val isLocked = SecurityVault.isRoomLocked(this, msg.roomId)
                store.saveMessage(msg, incrementUnread = true)
                val roomTitle = if (isLocked) "محادثة مخفية" else (store.getRoom(msg.roomId)?.title ?: msg.roomId)
                val preview = if (isLocked) "🔒 رسالة جديدة مشفّرة" else if (msg.msgType == "voice") "🎤 رسالة صوتية" else msg.text
                if (!isMuted) {
                    ChadNotifier.showIncomingNotification(
                        this, msg.roomId, roomTitle,
                        if (isLocked) "CHAD Vault" else msg.senderName, preview
                    )
                    ChadNotifier.playQuickFeedback(this)
                }
                runOnUiThread { renderRooms() }
            },
            onStatusUpdate = { uid, st -> store.updateMessageStatus(uid, st) },
            onTyping = { _, _ -> },
            onCallInvite = { _, caller, isVideo, callCode ->
                runOnUiThread { showIncomingCallDialog(caller, isVideo, callCode) }
            },
            onConnectionState = { connected ->
                runOnUiThread {
                    statusView.text = if (connected) "● متصل • تشفير AES-256" else "○ جاري إعادة الاتصال..."
                    statusView.setTextColor(Color.parseColor(if (connected) "#00E5B4" else "#F5B041"))
                }
            }
        )
        network.startForRooms(store.getAllRooms())
    }

    override fun onResume() {
        super.onResume()
        SecurityVault.applyScreenSecurity(this)
        if (appUnlocked) renderRooms()
    }

    private fun buildUi() {
        val rootFrame = FrameLayout(this).apply { background = ChadLogoBackground(isDark) }
        val mainCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor(if (isDark) "#CC0D1B24" else "#EE0F6B5B"))
            setPadding(dp(12), dp(14), dp(12), dp(12))
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "CHAD A.V.S Chat"
            setTextColor(Color.WHITE)
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
        })
        statusView = TextView(this).apply {
            text = "○ جاري الاتصال..."
            setTextColor(Color.parseColor("#B8DCD5"))
            textSize = 11f
        }
        titleCol.addView(statusView)

        header.addView(titleCol)
        header.addView(headerBtn(if (isDark) "☀" else "🌙") {
            isDark = !isDark
            prefs.edit().putBoolean("dark_theme", isDark).apply()
            buildUi()
            renderRooms()
        })
        header.addView(headerBtn("⚙") { showSettingsDialog() })

        val toolsBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(10), dp(8), dp(10), dp(6))
            gravity = Gravity.CENTER_VERTICAL
        }

        searchInput = EditText(this).apply {
            hint = "بحث..."
            setHintTextColor(Color.parseColor(if (isDark) "#8FA3AD" else "#60737E"))
            setTextColor(if (isDark) Color.WHITE else Color.parseColor("#102029"))
            textSize = 14f
            background = roundedBg(if (isDark) "#AA132631" else "#DDFFFFFF", 18f)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setText(searchQuery)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                    searchQuery = s?.toString()?.trim() ?: ""
                    renderRooms()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }

        archiveBtn = smallChip("📦") {
            viewMode = if (viewMode == "archived") "normal" else "archived"
            renderRooms()
        }
        vaultBtn = smallChip("🔐") {
            if (viewMode == "vault") {
                viewMode = "normal"
                renderRooms()
            } else {
                SecurityVault.promptUnlock(this, "فتح الخزنة المخفية 🔐", onSuccess = {
                    viewMode = "vault"
                    renderRooms()
                })
            }
        }

        toolsBar.addView(searchInput)
        toolsBar.addView(archiveBtn)
        toolsBar.addView(vaultBtn)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        roomsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(84))
        }
        scroll.addView(roomsContainer)

        mainCol.addView(header)
        mainCol.addView(toolsBar)
        mainCol.addView(scroll)

        val fab = Button(this).apply {
            text = "+"
            textSize = 26f
            setTextColor(Color.parseColor("#062019"))
            background = roundedBg("#00E5B4", 30f)
            elevation = dp(6).toFloat()
            layoutParams = FrameLayout.LayoutParams(dp(56), dp(56)).apply {
                gravity = Gravity.BOTTOM or Gravity.END
                setMargins(dp(20), dp(20), dp(20), dp(22))
            }
            setOnClickListener { showAddRoomDialog() }
        }

        rootFrame.addView(mainCol)
        rootFrame.addView(fab)
        setContentView(rootFrame)
    }

    private fun renderRooms() {
        val archived = getStringSet("archived_rooms")
        val pinned = getStringSet("pinned_rooms")
        val muted = getStringSet("muted_rooms")
        val locked = SecurityVault.getLockedRooms(this)
        val allRooms = store.getAllRooms()

        archiveBtn.text = if (viewMode == "archived") "↩" else "📦${allRooms.count { archived.contains(it.roomId) && !locked.contains(it.roomId) }}"
        archiveBtn.background = roundedBg(if (viewMode == "archived") "#00A884" else "#203946", 14f)
        vaultBtn.text = if (viewMode == "vault") "🔓" else "🔐${allRooms.count { locked.contains(it.roomId) }}"
        vaultBtn.background = roundedBg(if (viewMode == "vault") "#00A884" else "#203946", 14f)

        val filtered = allRooms.filter { room ->
            val inBucket = when (viewMode) {
                "vault" -> locked.contains(room.roomId)
                "archived" -> archived.contains(room.roomId) && !locked.contains(room.roomId)
                else -> !archived.contains(room.roomId) && !locked.contains(room.roomId)
            }
            val matchSearch = searchQuery.isEmpty() ||
                room.title.contains(searchQuery, ignoreCase = true) ||
                room.roomId.contains(searchQuery, ignoreCase = true)
            inBucket && matchSearch
        }.sortedWith(compareByDescending<ChatRoom> { pinned.contains(it.roomId) }.thenByDescending { it.lastTimestamp })

        roomsContainer.removeAllViews()
        if (filtered.isEmpty()) {
            val emptyMsg = when (viewMode) {
                "vault" -> "الخزنة المخفية فارغة"
                "archived" -> "الأرشيف فارغ"
                else -> "لا توجد محادثات — اضغط + لبدء محادثة"
            }
            roomsContainer.addView(TextView(this).apply {
                text = emptyMsg
                setTextColor(Color.parseColor(if (isDark) "#B2C5CE" else "#425660"))
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(48), dp(20), dp(20))
            })
            return
        }

        filtered.forEach { room ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = roundedBg(if (isDark) "#B812232D" else "#E6FFFFFF", 16f)
                setPadding(dp(12), dp(11), dp(12), dp(11))
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, dp(4), 0, dp(4)) }
                setOnClickListener {
                    store.markRoomRead(room.roomId)
                    startActivity(Intent(this@MainActivity, ChatActivity::class.java).apply {
                        putExtra("room_id", room.roomId)
                        putExtra("room_title", room.title)
                    })
                }
                setOnLongClickListener {
                    showRoomActions(room)
                    true
                }
            }

            val avatar = TextView(this).apply {
                text = room.title.take(1).uppercase(Locale.getDefault())
                setTextColor(Color.parseColor("#062019"))
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                background = roundedBg(if (locked.contains(room.roomId)) "#F5B041" else "#00E5B4", 24f)
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(10) }
            }

            val mid = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val flags = buildString {
                if (pinned.contains(room.roomId)) append("📌 ")
                if (locked.contains(room.roomId)) append("🔐 ")
                if (room.encryptionKey.isNotBlank()) append("🔒 ")
                if (muted.contains(room.roomId)) append("🔇 ")
            }
            mid.addView(TextView(this).apply {
                text = "$flags${room.title}"
                setTextColor(if (isDark) Color.WHITE else Color.parseColor("#0E1D26"))
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
            })
            mid.addView(TextView(this).apply {
                text = room.lastMessage.ifBlank { "رمز الغرفة: ${room.roomId}" }
                setTextColor(Color.parseColor(if (isDark) "#A7BCC7" else "#50646E"))
                textSize = 12f
                maxLines = 1
            })

            val right = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
            }
            right.addView(TextView(this).apply {
                text = if (room.lastTimestamp > 0) timeFormat.format(Date(room.lastTimestamp)) else ""
                setTextColor(Color.parseColor(if (isDark) "#8DA3AE" else "#60737E"))
                textSize = 11f
            })
            if (room.unreadCount > 0) {
                right.addView(TextView(this).apply {
                    text = room.unreadCount.toString()
                    setTextColor(Color.parseColor("#062019"))
                    textSize = 11f
                    typeface = Typeface.DEFAULT_BOLD
                    background = roundedBg("#00E5B4", 12f)
                    setPadding(dp(7), dp(2), dp(7), dp(2))
                })
            }

            card.addView(avatar); card.addView(mid); card.addView(right)
            roomsContainer.addView(card)
        }
    }

    private fun showRoomActions(room: ChatRoom) {
        val archived = getStringSet("archived_rooms")
        val pinned = getStringSet("pinned_rooms")
        val muted = getStringSet("muted_rooms")
        val locked = SecurityVault.isRoomLocked(this, room.roomId)

        val options = arrayOf(
            if (pinned.contains(room.roomId)) "إلغاء التثبيت" else "تثبيت بالأعلى 📌",
            if (locked) "إخراج من الخزنة المخفية 🔓" else "قفل وإخفاء بالخزنة 🔐",
            if (archived.contains(room.roomId)) "استعادة من الأرشيف ↩" else "أرشفة 📦",
            if (muted.contains(room.roomId)) "إلغاء كتم الإشعارات 🔔" else "كتم الإشعارات 🔇",
            "حذف المحادثة 🗑"
        )
        AlertDialog.Builder(this).setTitle(room.title).setItems(options) { _, which ->
            when (which) {
                0 -> toggleInSet("pinned_rooms", room.roomId)
                1 -> {
                    if (!SecurityVault.hasPin(this)) {
                        SecurityVault.promptSetPin(this) {
                            SecurityVault.toggleRoomLocked(this, room.roomId)
                            renderRooms()
                        }
                        return@setItems
                    }
                    SecurityVault.toggleRoomLocked(this, room.roomId)
                }
                2 -> toggleInSet("archived_rooms", room.roomId)
                3 -> toggleInSet("muted_rooms", room.roomId)
                4 -> store.deleteRoom(room.roomId)
            }
            renderRooms()
        }.show()
    }

    private fun showSettingsDialog() {
        val lockTxt = if (SecurityVault.isAppLockEnabled(this)) "تعطيل قفل التطبيق" else "تفعيل قفل التطبيق 🔒"
        val secTxt = if (SecurityVault.isSecureScreenEnabled(this)) "السماح بلقطات الشاشة" else "منع لقطات الشاشة 🛡"
        val opts = arrayOf(
            "تغيير اسمي الظاهر", lockTxt, secTxt, "تغيير رمز الخزنة (PIN)",
            "تصدير نسخة احتياطية مشفّرة", "استرجاع نسخة احتياطية", "عرض سجل الأخطاء"
        )
        AlertDialog.Builder(this).setTitle("إعدادات CHAD A.V.S").setItems(opts) { _, which ->
            when (which) {
                0 -> promptText("تغيير اسمي", prefs.getString("user_name", "") ?: "") {
                    prefs.edit().putString("user_name", it).apply(); network.myName = it
                }
                1 -> {
                    val enable = !SecurityVault.isAppLockEnabled(this)
                    if (enable && !SecurityVault.hasPin(this)) SecurityVault.promptSetPin(this) {
                        SecurityVault.setAppLockEnabled(this, true)
                    } else SecurityVault.setAppLockEnabled(this, enable)
                }
                2 -> {
                    SecurityVault.setSecureScreenEnabled(this, !SecurityVault.isSecureScreenEnabled(this))
                    SecurityVault.applyScreenSecurity(this)
                }
                3 -> SecurityVault.promptSetPin(this)
                4 -> promptText("كلمة مرور النسخة الاحتياطية", "") { pass ->
                    val f = BackupManager.exportEncrypted(this, store, pass)
                    Toast.makeText(this, if (f != null) "تم الحفظ: ${f.name}" else "فشل التصدير", Toast.LENGTH_LONG).show()
                }
                5 -> promptText("كلمة مرور النسخة الاحتياطية", "") { pass ->
                    val res = BackupManager.importEncrypted(this, store, pass)
                    val msg = if (res >= 0) "تم استرجاع $res رسالة ✅" else "تعذر الاسترجاع (كلمة المرور أو الملف)"
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                    renderRooms()
                }
                6 -> AlertDialog.Builder(this).setTitle("سجل الأخطاء")
                    .setMessage(ErrorLogger.readLogs())
                    .setPositiveButton("إغلاق", null)
                    .setNeutralButton("مسح") { _, _ -> ErrorLogger.clearLogs() }.show()
            }
        }.show()
    }

    private fun showIncomingCallDialog(caller: String, isVideo: Boolean, callCode: String) {
        val kind = if (isVideo) "فيديو 🎥" else "صوتية 📞"
        AlertDialog.Builder(this)
            .setTitle("مكالمة $kind واردة")
            .setMessage("من: $caller")
            .setPositiveButton("رد") { _, _ ->
                startActivity(Intent(this, CallActivity::class.java).apply {
                    putExtra("call_code", callCode)
                    putExtra("is_video", isVideo)
                    putExtra("caller_name", caller)
                })
            }
            .setNegativeButton("رفض", null)
            .show()
    }

    private fun showAddRoomDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(4))
        }
        val nameIn = EditText(this).apply { hint = "اسم المحادثة" }
        val codeIn = EditText(this).apply { hint = "رمز الغرفة الفريد (مشترك بينكما)" }
        val keyIn = EditText(this).apply { hint = "مفتاح التشفير السري (اختياري AES-256)" }
        layout.addView(nameIn); layout.addView(codeIn); layout.addView(keyIn)

        AlertDialog.Builder(this).setTitle("إنشاء / انضمام لمحادثة").setView(layout)
            .setPositiveButton("فتح") { _, _ ->
                val code = codeIn.text.toString().trim()
                if (code.isEmpty()) return@setPositiveButton
                val title = nameIn.text.toString().trim().ifEmpty { code }
                val key = keyIn.text.toString().trim()
                store.upsertRoom(code, title, key)
                network.subscribeRoom(code, key)
                renderRooms()
            }.setNegativeButton("إلغاء", null).show()
    }

    private fun promptText(title: String, initial: String, onSave: (String) -> Unit) {
        val input = EditText(this).apply { setText(initial) }
        AlertDialog.Builder(this).setTitle(title).setView(input)
            .setPositiveButton("حفظ") { _, _ ->
                val v = input.text.toString().trim()
                if (v.isNotEmpty()) onSave(v)
            }.setNegativeButton("إلغاء", null).show()
    }

    private fun headerBtn(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; textSize = 15f; setTextColor(Color.WHITE)
        background = roundedBg("#254252", 14f)
        layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginStart = dp(5) }
        setOnClickListener { onClick() }
    }

    private fun smallChip(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; textSize = 12f; setTextColor(Color.WHITE)
        background = roundedBg("#203946", 14f)
        setPadding(dp(8), dp(6), dp(8), dp(6))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(6) }
        setOnClickListener { onClick() }
    }

    private fun getStringSet(key: String): MutableSet<String> =
        prefs.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf()

    private fun toggleInSet(key: String, value: String) {
        val set = getStringSet(key)
        if (!set.add(value)) set.remove(value)
        prefs.edit().putStringSet(key, set).apply()
    }

    private fun roundedBg(hex: String, radiusDp: Float) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusDp * resources.displayMetrics.density
        setColor(Color.parseColor(hex))
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        super.onDestroy()
        network.stopAll()
        store.close()
    }
}
