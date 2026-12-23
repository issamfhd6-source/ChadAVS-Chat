package com.chadavs.chat

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object CryptoHelper {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val SALT_LENGTH = 16
    private const val IV_LENGTH = 12
    private const val TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 60_000
    private const val KEY_BITS = 256
    private const val PREFIX_V1 = "ENC1:"
    private const val PREFIX_V2 = "ENC2:"

    private fun deriveKeyV2(passphrase: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }

    private fun deriveKeyV1(passphrase: String): SecretKeySpec {
        val digest = MessageDigest.getInstance("SHA-256")
        return SecretKeySpec(digest.digest(passphrase.toByteArray(Charsets.UTF_8)), "AES")
    }

    fun encrypt(plainText: String, passphrase: String): String {
        if (passphrase.isBlank()) return plainText
        return try {
            val random = SecureRandom()
            val salt = ByteArray(SALT_LENGTH).also { random.nextBytes(it) }
            val iv = ByteArray(IV_LENGTH).also { random.nextBytes(it) }

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                deriveKeyV2(passphrase, salt),
                GCMParameterSpec(TAG_BITS, iv)
            )
            val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))

            val combined = ByteArray(salt.size + iv.size + encrypted.size)
            System.arraycopy(salt, 0, combined, 0, salt.size)
            System.arraycopy(iv, 0, combined, salt.size, iv.size)
            System.arraycopy(encrypted, 0, combined, salt.size + iv.size, encrypted.size)
            PREFIX_V2 + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (e: Exception) {
            ErrorLogger.logError("CryptoEncryptV2", e)
            plainText
        }
    }

    fun decrypt(payload: String, passphrase: String): String {
        if (!isEncrypted(payload)) return payload
        if (passphrase.isBlank()) return "🔒 رسالة مشفّرة (أدخل مفتاح التشفير في الإعدادات)"
        return try {
            if (payload.startsWith(PREFIX_V2)) {
                val raw = Base64.decode(payload.removePrefix(PREFIX_V2), Base64.NO_WRAP)
                if (raw.size <= SALT_LENGTH + IV_LENGTH) return "🔒 رسالة مشفّرة غير صالحة"
                val salt = raw.copyOfRange(0, SALT_LENGTH)
                val iv = raw.copyOfRange(SALT_LENGTH, SALT_LENGTH + IV_LENGTH)
                val cipherBytes = raw.copyOfRange(SALT_LENGTH + IV_LENGTH, raw.size)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    deriveKeyV2(passphrase, salt),
                    GCMParameterSpec(TAG_BITS, iv)
                )
                String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
            } else {
                val raw = Base64.decode(payload.removePrefix(PREFIX_V1), Base64.NO_WRAP)
                if (raw.size <= IV_LENGTH) return "🔒 رسالة مشفّرة غير صالحة"
                val iv = raw.copyOfRange(0, IV_LENGTH)
                val cipherBytes = raw.copyOfRange(IV_LENGTH, raw.size)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    deriveKeyV1(passphrase),
                    GCMParameterSpec(TAG_BITS, iv)
                )
                String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
            }
        } catch (_: Exception) {
            "🔒 مفتاح التشفير غير مطابق لهذه الرسالة"
        }
    }

    fun isEncrypted(payload: String): Boolean =
        payload.startsWith(PREFIX_V2) || payload.startsWith(PREFIX_V1)
}
