package com.chadavs.chat

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

object CloudStorage {
    private const val PREFS = "chadavs_prefs"
    private const val KEY_URL = "supabase_url"
    private const val KEY_ANON = "supabase_anon_key"
    private const val DEFAULT_BUCKET = "chadavs-media"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isConfigured(context: Context): Boolean {
        val url = prefs(context).getString(KEY_URL, "") ?: ""
        val key = prefs(context).getString(KEY_ANON, "") ?: ""
        return url.startsWith("http") && key.isNotBlank()
    }

    fun saveConfig(context: Context, projectUrl: String, anonKey: String) {
        prefs(context).edit()
            .putString(KEY_URL, projectUrl.trim().trimEnd('/'))
            .putString(KEY_ANON, anonKey.trim())
            .apply()
    }

    fun getUrl(context: Context): String = prefs(context).getString(KEY_URL, "") ?: ""
    fun getKey(context: Context): String = prefs(context).getString(KEY_ANON, "") ?: ""

    // يرفع النص المشفّر ويعيد رابط التحميل المباشر
    fun uploadEncrypted(context: Context, base64Media: String, encKey: String): String? {
        val baseUrl = getUrl(context)
        val anonKey = getKey(context)
        if (baseUrl.isBlank() || anonKey.isBlank()) return null

        return try {
            val encryptedBlob = CryptoHelper.encrypt(base64Media, encKey)
            val fileName = "msg_${UUID.randomUUID()}.enc"
            val endpoint = "$baseUrl/storage/v1/object/$DEFAULT_BUCKET/$fileName"

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 30000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $anonKey")
                setRequestProperty("apikey", anonKey)
                setRequestProperty("Content-Type", "text/plain; charset=utf-8")
                setRequestProperty("x-upsert", "true")
            }
            conn.outputStream.use { it.write(encryptedBlob.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            conn.disconnect()

            if (code in 200..299) {
                "$baseUrl/storage/v1/object/public/$DEFAULT_BUCKET/$fileName"
            } else {
                ErrorLogger.logMessage("CloudUpload", "HTTP $code")
                null
            }
        } catch (e: Exception) {
            ErrorLogger.logError("CloudUpload", e)
            null
        }
    }

    // ينزّل الملف المشفّر ويفكّ تشفيره ويرجّعه Base64 جاهز للعرض/التشغيل
    fun downloadDecrypted(mediaUrl: String, encKey: String): String? {
        return try {
            val conn = (URL(mediaUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 30000
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return null
            }
            val encryptedBlob = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()
            val decoded = CryptoHelper.decrypt(encryptedBlob, encKey)
            if (decoded.startsWith("🔒")) null else decoded
        } catch (e: Exception) {
            ErrorLogger.logError("CloudDownload", e)
            null
        }
    }
}

