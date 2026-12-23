package com.chadavs.chat

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ErrorLogger {
    private const val FILE_NAME = "chadavs_errors.log"
    private const val MAX_SIZE_BYTES = 120_000L
    private var logFile: File? = null
    private var installed = false

    fun init(context: Context) {
        logFile = File(context.applicationContext.filesDir, FILE_NAME)
        if (!installed) {
            installed = true
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                logError("CRASH [${thread.name}]", throwable)
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    fun logMessage(tag: String, message: String) {
        val file = logFile ?: return
        try {
            if (file.exists() && file.length() > MAX_SIZE_BYTES) {
                file.writeText("")
            }
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            file.appendText("[$time] [$tag] $message\n")
        } catch (_: Exception) {
        }
    }

    fun logError(tag: String, throwable: Throwable) {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val shortTrace = sw.toString().lineSequence().take(12).joinToString("\n")
        logMessage(tag, shortTrace)
    }

    fun readLogs(): String {
        val file = logFile ?: return "لا يوجد سجل أخطاء بعد."
        return try {
            if (!file.exists()) "لا يوجد أخطاء مسجلة ✅"
            else file.readText().ifBlank { "لا يوجد أخطاء مسجلة ✅" }
        } catch (e: Exception) {
            "تعذر قراءة السجل: ${e.message}"
        }
    }

    fun clearLogs() {
        try {
            logFile?.writeText("")
        } catch (_: Exception) {
        }
    }
}
