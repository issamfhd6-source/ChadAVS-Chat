package com.chadavs.chat

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.text.InputType
import android.view.WindowManager
import android.widget.EditText
import android.widget.Toast
import java.io.File
import java.security.MessageDigest

object SecurityVault {
    private const val PREFS = "chadavs_prefs"
    private const val KEY_PIN_HASH = "vault_pin_hash"
    private const val KEY_LOCKED_ROOMS = "locked_rooms"
    private const val KEY_APP_LOCK = "app_lock_enabled"
    private const val KEY_SECURE_SCREEN = "secure_screen_enabled"
    private const val KEY_FAILED_ATTEMPTS = "failed_pin_attempts"
    const val MAX_FAILED_ATTEMPTS = 4

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun hashPin(pin: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest("CHADAVS_PIN::$pin".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun hasPin(context: Context): Boolean =
        !prefs(context).getString(KEY_PIN_HASH, null).isNullOrBlank()

    fun setPin(context: Context, pin: String) {
        prefs(context).edit()
            .putString(KEY_PIN_HASH, hashPin(pin))
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .apply()
    }

    fun verifyPin(context: Context, pin: String): Boolean {
        val saved = prefs(context).getString(KEY_PIN_HASH, null) ?: return false
        return saved == hashPin(pin)
    }

    fun getFailedAttempts(context: Context): Int =
        prefs(context).getInt(KEY_FAILED_ATTEMPTS, 0)

    fun resetFailedAttempts(context: Context) {
        prefs(context).edit().putInt(KEY_FAILED_ATTEMPTS, 0).apply()
    }

    // مسح نهائي كامل لكل المحادثات (العادية + المؤرشفة + الخزنة + النسخ الاحتياطية + السجلات)
    fun wipeEverything(context: Context, store: MessageStore? = null) {
        try {
            val s = store ?: MessageStore(context)
            s.getAllRooms().forEach { room -> s.deleteRoom(room.roomId) }
            if (store == null) s.close()
        } catch (_: Exception) {}

        try {
            val p = prefs(context)
            val allKeys = p.all.keys.toList()
            val editor = p.edit()
            allKeys.forEach { key ->
                if (key != KEY_PIN_HASH && key != "dark_theme") {
                    if (key == "locked_rooms" || key == "archived_rooms" ||
                        key == "pinned_rooms" || key == "muted_rooms" ||
                        key == "starred_msgs" || key.startsWith("pinned_msg_") ||
                        key.startsWith("ttl_")
                    ) {
                        editor.remove(key)
                    }
                }
            }
            editor.putInt(KEY_FAILED_ATTEMPTS, 0).apply()
        } catch (_: Exception) {}

        try {
            val dir = context.getExternalFilesDir(null) ?: context.filesDir
            File(dir, "chadavs_backup.enc").delete()
        } catch (_: Exception) {}

        try { ErrorLogger.clearLogs() } catch (_: Exception) {}
    }

    fun isRoomLocked(context: Context, roomId: String): Boolean =
        getLockedRooms(context).contains(roomId)

    fun getLockedRooms(context: Context): MutableSet<String> =
        prefs(context).getStringSet(KEY_LOCKED_ROOMS, emptySet())?.toMutableSet() ?: mutableSetOf()

    fun toggleRoomLocked(context: Context, roomId: String): Boolean {
        val set = getLockedRooms(context)
        val nowLocked = if (set.contains(roomId)) { set.remove(roomId); false } else { set.add(roomId); true }
        prefs(context).edit().putStringSet(KEY_LOCKED_ROOMS, set).apply()
        return nowLocked
    }

    fun isAppLockEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_APP_LOCK, false)

    fun setAppLockEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_APP_LOCK, enabled).apply()
    }

    fun isSecureScreenEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SECURE_SCREEN, false)

    fun setSecureScreenEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SECURE_SCREEN, enabled).apply()
    }

    fun applyScreenSecurity(activity: Activity) {
        if (isSecureScreenEnabled(activity)) {
            activity.window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    fun confirmSelfDestruct(activity: Activity, store: MessageStore, onWiped: () -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle("نسف ذاتي — تحذير نهائي")
            .setMessage("هل أنت متأكد؟ سيتم مسح جميع المحادثات العادية والمؤرشفة والموجودة في الخزنة والنسخة الاحتياطية نهائياً ولا يمكن استرجاعها.")
            .setPositiveButton("نسف الآن") { _, _ ->
                wipeEverything(activity, store)
                Toast.makeText(activity, "تم تنفيذ النسف الذاتي ومسح كل شيء", Toast.LENGTH_LONG).show()
                onWiped()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    fun promptSetPin(activity: Activity, onSaved: () -> Unit = {}) {
        val input = EditText(activity).apply {
            hint = "أدخل كلمة سر / PIN (4 أحرف أو أرقام فأكثر)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(activity)
            .setTitle("تعيين كلمة سر الدخول / الخزنة")
            .setView(input)
            .setPositiveButton("حفظ") { _, _ ->
                val pin = input.text.toString().trim()
                if (pin.length < 4) {
                    Toast.makeText(activity, "الرمز يجب أن يكون 4 خانات على الأقل", Toast.LENGTH_SHORT).show()
                } else {
                    setPin(activity, pin)
                    Toast.makeText(activity, "تم حفظ كلمة السر بنجاح", Toast.LENGTH_SHORT).show()
                    onSaved()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    fun promptUnlock(
        activity: Activity,
        title: String = "إدخال كلمة السر",
        onSuccess: () -> Unit,
        onCancel: () -> Unit = {},
        onWiped: () -> Unit = {}
    ) {
        if (!hasPin(activity)) {
            promptSetPin(activity, onSaved = onSuccess)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val prompt = BiometricPrompt.Builder(activity)
                    .setTitle(title)
                    .setSubtitle("البصمة أو كلمة السر (النسف بعد 4 محاولات خطأ)")
                    .setNegativeButton("كلمة السر", activity.mainExecutor) { _, _ ->
                        showPinDialog(activity, title, onSuccess, onCancel, onWiped)
                    }
                    .build()
                prompt.authenticate(
                    CancellationSignal(),
                    activity.mainExecutor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                            resetFailedAttempts(activity)
                            onSuccess()
                        }
                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                            if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED) {
                                showPinDialog(activity, title, onSuccess, onCancel, onWiped)
                            } else {
                                onCancel()
                            }
                        }
                    }
                )
                return
            } catch (_: Exception) {}
        }
        showPinDialog(activity, title, onSuccess, onCancel, onWiped)
    }

    private fun showPinDialog(
        activity: Activity,
        title: String,
        onSuccess: () -> Unit,
        onCancel: () -> Unit,
        onWiped: () -> Unit
    ) {
        val currentFails = getFailedAttempts(activity)
        val input = EditText(activity).apply {
            hint = "كلمة السر (متبقي ${MAX_FAILED_ATTEMPTS - currentFails} محاولات)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(activity)
            .setTitle(title)
            .setView(input)
            .setCancelable(false)
            .setPositiveButton("دخول") { _, _ ->
                if (verifyPin(activity, input.text.toString().trim())) {
                    resetFailedAttempts(activity)
                    onSuccess()
                } else {
                    val fails = currentFails + 1
                    if (fails >= MAX_FAILED_ATTEMPTS) {
                        wipeEverything(activity)
                        Toast.makeText(
                            activity,
                            "4 محاولات خاطئة! تم تنفيذ النسف الذاتي ومسح جميع المحادثات نهائياً",
                            Toast.LENGTH_LONG
                        ).show()
                        onWiped()
                    } else {
                        prefs(activity).edit().putInt(KEY_FAILED_ATTEMPTS, fails).apply()
                        Toast.makeText(
                            activity,
                            "كلمة سر خاطئة! المحاولة $fails من $MAX_FAILED_ATTEMPTS",
                            Toast.LENGTH_SHORT
                        ).show()
                        showPinDialog(activity, title, onSuccess, onCancel, onWiped)
                    }
                }
            }
            .setNegativeButton("إلغاء") { _, _ -> onCancel() }
            .show()
    }
}

