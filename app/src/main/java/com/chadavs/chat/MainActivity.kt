package com.chadavs.chat

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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
    private lateinit var chipsRow: LinearLayout
    private lateinit var searchInput: EditText

    private var isDark = true
    private var viewMode = "normal"
    private var searchQuery = ""
    private var appUnlocked = false
    private var lastBackPress = 0L
    private val timeFormat = SimpleDateFormat("hh:mm a", Locale("ar"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ErrorLogger.init(this)
        ChadNotifier.ensureChannel(this)
        SecurityVault.applyScreenSecurity(this)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL

        prefs = getSharedPreferences("chadavs_prefs", Context.MODE_PRIVATE)
        isDark = prefs.getBoolean("dark_theme", true)
        UiStyle.applySystemBars(this, isDark)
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
        promptAppGate()

        network = NetworkManager(
            context = applicationContext,
            myId = myId,
            myName = myName,
            onMessageReceived = { msg ->
                val isCurrentRoom = ChatActivity.activeRoomId == msg.roomId
                val isMuted = getStringSet("muted_rooms").contains(msg.roomId)
                val isLocked = SecurityVault.isRoomLocked(this, msg.roomId)
                store.saveMessage(msg, incrementUnread = !isCurrentRoom)
                if (!isCurrentRoom && !isMuted && appUnlocked) {
                    val roomTitle = if (isLocked) "محادثة مخفية" else (store.getRoom(msg.roomId)?.title ?: msg.roomId)
                    val preview = when {
                        isLocked -> "رسالة جديدة مشفّرة"
                        msg.msgType == "voice" -> "رسالة صوتية"
                        msg.msgType == "image" -> "صورة"
                        msg.msgType == "file" -> "ملف: ${msg.text}"
                        else -> msg.text
                    }
                    ChadNotifier.showIncomingNotification(
                        this, msg.roomId, roomTitle,
                        if (isLocked) "CHAD Vault" else msg.senderName, preview
                    )
                    ChadNotifier.playQuickFeedback(this)
                }
                runOnUiThread { if (appUnlocked) renderRooms() }
            },
            onStatusUpdate = { uid, st -> store.updateMessageStatus(uid, st) },
            onTyping = { _, _ -> },
            onCallInvite = { _, caller, isVideo, callCode ->
                runOnUiThread { if (appUnlocked) showIncomingCallDialog(caller, isVideo, callCode) }
            },
            onConnectionState = { connected ->
                runOnUiThread {
                    statusView.text = if (connected) "● متصل • تشفير AES-256" else "○ جاري الاتصال..."
                    statusView.setTextColor(Color.parseColor(if (connected) "#00F5C4" else "#F5B041"))
                }
            }
        )
        network.startForRooms(store.getAllRooms())
    }

    private fun promptAppGate() {
        if (!SecurityVault.hasPin(this)) {
            SecurityVault.promptSetPin(this) {
                SecurityVault.setAppLockEnabled(this, true)
                appUnlocked = true
                renderRooms()
            }
        } else {
            SecurityVault.promptUnlock(
                this,
                title = "الدخول إلى CHAD A.V.S",
                onSuccess = { appUnlocked = true; renderRooms() },
                onCancel = { finishAffinity() },
                onWiped = {
                    prefs.edit().remove("vault_pin_hash").apply()
                    store.upsertRoom("chadavs-general", "مجلس CHAD A.V.S العام", "")
                    appUnlocked = false
                    renderRooms()
                    promptAppGate()
                }
            )
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (viewMode != "normal") {
            viewMode = "normal"; renderRooms(); return
        }
        val now = System.currentTimeMillis()
        if (now - lastBackPress < 2200L) confirmExitDialog()
        else {
            lastBackPress = now
            Toast.makeText(this, "اضغط رجوع مرة ثانية لتسجيل الخروج", Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmExitDialog() {
        AlertDialog.Builder(this)
            .setTitle("تسجيل الخروج")
            .setMessage("هل تريد تسجيل الخروج وإغلاق التطبيق؟")
            .setPositiveButton("إغلاق") { _, _ -> finishAffinity() }
            .setNegativeButton("بقاء", null).show()
    }

    override fun onResume() {
        super.onResume()
        SecurityVault.applyScreenSecurity(this)
        UiStyle.applySystemBars(this, isDark)
        if (appUnlocked) { buildUi(); renderRooms() }
    }

    private fun buildUi() {
        val rootFrame = FrameLayout(this).apply { background = UiStyle.backgroundDrawable(this@MainActivity, isDark) }
        val mainCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = UiStyle.headerGradient(isDark)
            setPadding(dp(16), dp(14), dp(12), dp(14)); gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "CHAD A.V.S"; setTextColor(Color.WHITE); textSize = 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); letterSpacing = 0.06f
        })
        statusView = TextView(this).apply {
            text = "○ جاري الاتصال..."; setTextColor(Color.parseColor("#B8DCD5")); textSize = 11f
        }
        titleCol.addView(statusView)

        header.addView(titleCol)
        header.addView(UiStyle.iconPill(this, "◐", isDark, 36) {
            isDark = !isDark; prefs.edit().putBoolean("dark_theme", isDark).apply()
            UiStyle.applySystemBars(this, isDark); buildUi(); renderRooms()
        })
        header.addView(UiStyle.iconPill(this, "≡", isDark, 36) { showSettingsDialog() })
        header.addView(UiStyle.iconPill(this, "×", isDark, 36, "#55C0392B") { confirmExitDialog() })

        val searchBox = LinearLayout(this).apply { setPadding(dp(14), dp(10), dp(14), dp(6)) }
        searchInput = EditText(this).apply {
            hint = "بحث في المحادثات..."
            setHintTextColor(Color.parseColor(if (isDark) "#8DA6B2" else "#5D7480"))
            setTextColor(if (isDark) Color.WHITE else Color.parseColor("#0D1F28"))
            textSize = 14f
            background = UiStyle.glassCard(
                this@MainActivity,
                if (isDark) "#8810212C" else "#DDFFFFFF",
                if (isDark) "#3300E5B4" else "#260F6B5B", 22f
            )
            setPadding(dp(16), dp(10), dp(16), dp(10)); setText(searchQuery)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                    searchQuery = s?.toString()?.trim() ?: ""; renderRooms()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        searchBox.addView(searchInput)

        chipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(dp(14), dp(4), dp(14), dp(8)); gravity = Gravity.CENTER_VERTICAL
        }
        val scroll = ScrollView(this).apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f) }
        roomsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(2), dp(12), dp(90)) }
        scroll.addView(roomsContainer)

        mainCol.addView(header); mainCol.addView(searchBox); mainCol.addView(chipsRow); mainCol.addView(scroll)

        val fab = TextView(this).apply {
            text = "＋"; textSize = 26f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#041B15"))
            background = UiStyle.gradientPill(this@MainActivity, "#00F5C4", "#00C2A8", 30f)
            elevation = dp(8).toFloat()
            layoutParams = FrameLayout.LayoutParams(dp(56), dp(56)).apply {
                gravity = Gravity.BOTTOM or Gravity.END; setMargins(dp(20), dp(20), dp(20), dp(22))
            }
            setOnClickListener { showAddRoomDialog() }
        }
        rootFrame.addView(mainCol); rootFrame.addView(fab)
        setContentView(rootFrame)
    }

    private fun renderRooms() {
        val archived = getStringSet("archived_rooms")
        val pinned = getStringSet("pinned_rooms")
        val muted = getStringSet("muted_rooms")
        val locked = SecurityVault.getLockedRooms(this)
        val allRooms = store.getAllRooms()

        chipsRow.removeAllViews()
        chipsRow.addView(UiStyle.chipText(this, "الكل (${allRooms.count { !archived.contains(it.roomId) && !locked.contains(it.roomId) }})", viewMode == "normal", isDark) {
            viewMode = "normal"; renderRooms()
        })
        chipsRow.addView(UiStyle.chipText(this, "الأرشيف (${allRooms.count { archived.contains(it.roomId) && !locked.contains(it.roomId) }})", viewMode == "archived", isDark) {
            viewMode = "archived"; renderRooms()
        })
        chipsRow.addView(UiStyle.chipText(this, "الخزنة (${allRooms.count { locked.contains(it.roomId) }})", viewMode == "vault", isDark) {
            SecurityVault.promptUnlock(this, "فتح الخزنة المخفية", onSuccess = {
                viewMode = "vault"; renderRooms()
            }, onWiped = { prefs.edit().remove("vault_pin_hash").apply(); promptAppGate() })
        })

        val filtered = allRooms.filter { room ->
            val inBucket = when (viewMode) {
                "vault" -> locked.contains(room.roomId)
                "archived" -> archived.contains(room.roomId) && !locked.contains(room.roomId)
                else -> !archived.contains(room.roomId) && !locked.contains(room.roomId)
            }
            inBucket && (searchQuery.isEmpty() || room.title.contains(searchQuery, true) || room.roomId.contains(searchQuery, true))
        }.sortedWith(compareByDescending<ChatRoom> { pinned.contains(it.roomId) }.thenByDescending { it.lastTimestamp })

        roomsContainer.removeAllViews()
        if (filtered.isEmpty()) {
            roomsContainer.addView(TextView(this).apply {
                text = when (viewMode) {
                    "vault" -> "الخزنة المخفية فارغة"
                    "archived" -> "لا توجد محادثات مؤرشفة"
                    else -> "اضغط ＋ لبدء محادثة جديدة"
                }
                setTextColor(Color.parseColor(if (isDark) "#B2C5CE" else "#425660"))
                gravity = Gravity.CENTER; textSize = 14f; setPadding(dp(20), dp(48), dp(20), dp(20))
            })
            return
        }

        val palette = arrayOf(
            Pair("#00F5C4", "#00B894"), Pair("#54A0FF", "#2E86DE"),
            Pair("#FF9F43", "#EE5253"), Pair("#A29BFE", "#6C5CE7")
        )
        filtered.forEach { room ->
            val pair = palette[(room.roomId.hashCode() and 0x7FFFFFFF) % palette.size]
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = UiStyle.glassCard(
                    this@MainActivity,
                    if (isDark) "#8810222E" else "#E6FFFFFF",
                    if (isDark) "#3300E5B4" else "#1F0F6B5B", 18f
                )
                setPadding(dp(12), dp(12), dp(12), dp(12)); gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { setMargins(0, dp(4), 0, dp(4)) }
                setOnClickListener {
                    store.markRoomRead(room.roomId)
                    startActivity(Intent(this@MainActivity, ChatActivity::class.java).apply {
                        putExtra("room_id", room.roomId); putExtra("room_title", room.title)
                    })
                }
                setOnLongClickListener { showRoomActions(room); true }
            }
            val avatar = TextView(this).apply {
                text = room.title.take(1).uppercase(Locale.getDefault())
                setTextColor(Color.WHITE); textSize = 18f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                background = UiStyle.gradientPill(this@MainActivity, pair.first, pair.second, 24f, "#55FFFFFF")
                layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginEnd = dp(12) }
            }
            val mid = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val flags = buildString {
                if (pinned.contains(room.roomId)) append("★ ")
                if (locked.contains(room.roomId)) append("• ")
                if (muted.contains(room.roomId)) append("× ")
            }
            mid.addView(TextView(this).apply {
                text = "$flags${room.title}"
                setTextColor(if (isDark) Color.WHITE else Color.parseColor("#0E1D26"))
                textSize = 15.5f; typeface = Typeface.DEFAULT_BOLD
            })
            mid.addView(TextView(this).apply {
                text = room.lastMessage.ifBlank { "رمز الغرفة: ${room.roomId}" }
                setTextColor(Color.parseColor(if (isDark) "#9EB7C4" else "#4D6470"))
                textSize = 12.5f; maxLines = 1
            })
            val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
            right.addView(TextView(this).apply {
                text = if (room.lastTimestamp > 0) timeFormat.format(Date(room.lastTimestamp)) else ""
                setTextColor(Color.parseColor(if (isDark) "#86A3B0" else "#5D7480")); textSize = 11f
            })
            if (room.unreadCount > 0) {
                right.addView(TextView(this).apply {
                    text = room.unreadCount.toString()
                    setTextColor(Color.parseColor("#041B15")); textSize = 11f; typeface = Typeface.DEFAULT_BOLD
                    background = UiStyle.gradientPill(this@MainActivity, "#00F5C4", "#00C2A8", 12f)
                    setPadding(dp(8), dp(2), dp(8), dp(2))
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
            if (pinned.contains(room.roomId)) "إلغاء التثبيت" else "تثبيت بالأعلى",
            if (locked) "إخراج من الخزنة" else "قفل وإخفاء بالخزنة",
            if (archived.contains(room.roomId)) "استعادة من الأرشيف" else "أرشفة",
            if (muted.contains(room.roomId)) "إلغاء الكتم" else "كتم الإشعارات",
            "حذف المحادثة"
        )
        AlertDialog.Builder(this).setTitle(room.title).setItems(options) { _, w ->
            when (w) {
                0 -> toggleInSet("pinned_rooms", room.roomId)
                1 -> SecurityVault.toggleRoomLocked(this, room.roomId)
                2 -> toggleInSet("archived_rooms", room.roomId)
                3 -> toggleInSet("muted_rooms", room.roomId)
                4 -> store.deleteRoom(room.roomId)
            }
            renderRooms()
        }.show()
    }

    private fun showSettingsDialog() {
        val secTxt = if (SecurityVault.isSecureScreenEnabled(this)) "السماح بلقطات الشاشة" else "منع لقطات الشاشة"
        val opts = arrayOf(
            "تغيير اسمي الظاهر",
            "تغيير حجم الخط",
            "تغيير لون الخلفية",
            secTxt,
            "تغيير كلمة المرور",
            "عرض سجل الأخطاء",
            "نسف ذاتي (حذف نهائي لكل شيء)",
            "إعدادات السحابة (Supabase)"
        )
        AlertDialog.Builder(this).setTitle("إعدادات CHAD A.V.S").setItems(opts) { _, w ->
            when (w) {
                0 -> promptText("تغيير اسمي", prefs.getString("user_name", "") ?: "") {
                    prefs.edit().putString("user_name", it).apply(); network.myName = it
                }
                1 -> AlertDialog.Builder(this).setTitle("حجم خط الرسائل")
                    .setItems(arrayOf("صغير", "عادي", "كبير", "كبير جداً")) { _, i ->
                        UiStyle.setFontSize(this, floatArrayOf(14f, 16f, 19f, 22f)[i])
                        Toast.makeText(this, "تم تغيير حجم الخط", Toast.LENGTH_SHORT).show()
                    }.show()
                2 -> AlertDialog.Builder(this).setTitle("لون الخلفية")
                    .setItems(arrayOf("شعار CHAD A.V.S", "أخضر زمردي داكن", "بنفسجي ليلي", "أسود ملكي")) { _, i ->
                        UiStyle.setBgTheme(this, i); buildUi(); renderRooms()
                    }.show()
                3 -> {
                    SecurityVault.setSecureScreenEnabled(this, !SecurityVault.isSecureScreenEnabled(this))
                    SecurityVault.applyScreenSecurity(this)
                }
                4 -> SecurityVault.promptSetPin(this)
                5 -> AlertDialog.Builder(this).setTitle("سجل الأخطاء").setMessage(ErrorLogger.readLogs())
                    .setPositiveButton("إغلاق", null).setNeutralButton("مسح") { _, _ -> ErrorLogger.clearLogs() }.show()
                6 -> SecurityVault.confirmSelfDestruct(this, store) {
                    prefs.edit().remove("vault_pin_hash").apply()
                    store.upsertRoom("chadavs-general", "مجلس CHAD A.V.S العام", "")
                    renderRooms(); promptAppGate()
                }
                7 -> showCloudDialog()
            }
        }.show()
    }

    private fun showCloudDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(12), dp(18), dp(4))
        }
        val urlIn = EditText(this).apply {
            hint = "Project URL (https://xxx.supabase.co)"
            setText(CloudStorage.getUrl(this@MainActivity))
        }
        val keyIn = EditText(this).apply {
            hint = "anon public key"
            setText(CloudStorage.getKey(this@MainActivity))
        }
        layout.addView(urlIn); layout.addView(keyIn)
        AlertDialog.Builder(this).setTitle("إعدادات السحابة (Supabase)").setView(layout)
            .setPositiveButton("حفظ") { _, _ ->
                CloudStorage.saveConfig(this, urlIn.text.toString(), keyIn.text.toString())
                Toast.makeText(this, "تم حفظ إعدادات السحابة", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("إلغاء", null).show()
    }

    private fun showIncomingCallDialog(caller: String, isVideo: Boolean, callCode: String) {
        AlertDialog.Builder(this)
            .setTitle("مكالمة ${if (isVideo) "فيديو" else "صوتية"} واردة")
            .setMessage("من: $caller")
            .setPositiveButton("رد") { _, _ ->
                startActivity(Intent(this, CallActivity::class.java).apply {
                    putExtra("call_code", callCode); putExtra("is_video", isVideo); putExtra("caller_name", caller)
                })
            }.setNegativeButton("رفض", null).show()
    }

    private fun showAddRoomDialog() {
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(12), dp(18), dp(4)) }
        val nameIn = EditText(this).apply { hint = "اسم الشخص أو المحادثة" }
        val codeIn = EditText(this).apply { hint = "رمز الغرفة الفريد" }
        val keyIn = EditText(this).apply { hint = "مفتاح التشفير السري (اختياري)" }
        layout.addView(nameIn); layout.addView(codeIn); layout.addView(keyIn)
        AlertDialog.Builder(this).setTitle("محادثة جديدة").setView(layout)
            .setPositiveButton("فتح") { _, _ ->
                val code = codeIn.text.toString().trim(); if (code.isEmpty()) return@setPositiveButton
                store.upsertRoom(code, nameIn.text.toString().trim().ifEmpty { code }, keyIn.text.toString().trim())
                network.subscribeRoom(code, keyIn.text.toString().trim()); renderRooms()
            }.setNegativeButton("إلغاء", null).show()
    }

    private fun promptText(title: String, initial: String, onSave: (String) -> Unit) {
        val input = EditText(this).apply { setText(initial) }
        AlertDialog.Builder(this).setTitle(title).setView(input)
            .setPositiveButton("حفظ") { _, _ -> input.text.toString().trim().takeIf { it.isNotEmpty() }?.let(onSave) }
            .setNegativeButton("إلغاء", null).show()
    }

    private fun getStringSet(key: String): MutableSet<String> =
        prefs.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf()

    private fun toggleInSet(key: String, value: String) {
        val set = getStringSet(key); if (!set.add(value)) set.remove(value)
        prefs.edit().putStringSet(key, set).apply()
    }

    private fun dp(v: Int): Int = UiStyle.dp(this, v)

    override fun onDestroy() { super.onDestroy(); network.stopAll(); store.close() }
}
