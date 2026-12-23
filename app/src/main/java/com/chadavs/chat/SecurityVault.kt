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
import java.security.MessageDigest

object SecurityVault {
    private const val PREFS = "chadavs_prefs"
    private const val KEY_PIN_HASH = "vault_pin_hash"
    private const val KEY_LOCKED_ROOMS = "locked_rooms"
    private const val KEY_APP_LOCK = "app_lock_enabled"
    private const val KEY_SECURE_SCREEN = "secure_screen_enabled"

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
        prefs(context).edit().putString(KEY_PIN_HASH, hashPin(pin)).apply()
    }

    fun verifyPin(context: Context, pin: String): Boolean {
        val saved = prefs(context).getString(KEY_PIN_HASH, null) ?: return false
        return saved == hashPin(pin)
    }

    fun isRoomLocked(context: Context, roomId: String): Boolean =
        getLockedRooms(context).contains(roomId)

    fun getLockedRooms(context: Context): MutableSet<String> =
        prefs(context).getStringSet(KEY_LOCKED_ROOMS, emptySet())?.toMutableSet() ?: mutableSetOf()

    fun toggleRoomLocked(context: Context, roomId: String): Boolean {
        val set = getLockedRooms(context)
        val nowLocked = if (set.contains(roomId)) {
            set.remove(roomId)
            false
        } else {
            set.add(roomId)
            true
        }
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

    fun promptSetPin(activity: Activity, onSaved: () -> Unit = {}) {
        val input = EditText(activity).apply {
            hint = "أدخل رمز PIN (4 أرقام أو أكثر)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        AlertDialog.Builder(activity)
            .setTitle("تعيين رمز الخزنة السرية 🔒")
            .setView(input)
            .setPositiveButton("حفظ") { _, _ ->
                val pin = input.text.toString().trim()
                if (pin.length < 4) {
                    Toast.makeText(activity, "الرمز يجب أن يكون 4 أرقام على الأقل", Toast.LENGTH_SHORT).show()
                } else {
                    setPin(activity, pin)
                    Toast.makeText(activity, "تم حفظ رمز الخزنة بنجاح", Toast.LENGTH_SHORT).show()
                    onSaved()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    fun promptUnlock(
        activity: Activity,
        title: String = "فتح الخزنة السرية 🔒",
        onSuccess: () -> Unit,
        onCancel: () -> Unit = {}
    ) {
        if (!hasPin(activity)) {
            promptSetPin(activity, onSaved = onSuccess)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val prompt = BiometricPrompt.Builder(activity)
                    .setTitle(title)
                    .setSubtitle("استخدم البصمة أو اضغط رمز PIN")
                    .setNegativeButton("استخدام PIN", activity.mainExecutor) { _, _ ->
                        showPinDialog(activity, title, onSuccess, onCancel)
                    }
                    .build()
                prompt.authenticate(
                    CancellationSignal(),
                    activity.mainExecutor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                            onSuccess()
                        }
                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                            if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED) {
                                showPinDialog(activity, title, onSuccess, onCancel)
                            } else {
                                onCancel()
                            }
                        }
                    }
                )
                return
            } catch (_: Exception) {
            }
        }
        showPinDialog(activity, title, onSuccess, onCancel)
    }

    private fun showPinDialog(
        activity: Activity,
        title: String,
        onSuccess: () -> Unit,
        onCancel: () -> Unit
    ) {
        val input = EditText(activity).apply {
            hint = "أدخل رمز PIN"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        AlertDialog.Builder(activity)
            .setTitle(title)
            .setView(input)
            .setCancelable(false)
            .setPositiveButton("دخول") { _, _ ->
                if (verifyPin(activity, input.text.toString().trim())) {
                    onSuccess()
                } else {
                    Toast.makeText(activity, "رمز PIN غير صحيح ❌", Toast.LENGTH_SHORT).show()
                    onCancel()
                }
            }
            .setNegativeButton("إلغاء") { _, _ -> onCancel() }
            .show()
    }
}
