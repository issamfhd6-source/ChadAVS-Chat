package com.chadavs.chat

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class CallActivity : Activity() {

    private var webView: WebView? = null
    private var audioManager: AudioManager? = null
    private var callCode: String = "CHADAVSCALL"
    private var isVideo: Boolean = false
    private var callerName: String = "CHAD A.V.S"
    private var currentCallUrl: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SecurityVault.applyScreenSecurity(this)
        UiStyle.applySystemBars(this, true)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        callCode = intent.getStringExtra("call_code") ?: "CHADAVSCALL"
        isVideo = intent.getBooleanExtra("is_video", false)
        callerName = intent.getStringExtra("caller_name") ?: "CHAD A.V.S"

        buildUi()
        ensurePermissionsAndLoad()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#060E14"))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = UiStyle.headerGradient(true)
            setPadding(UiStyle.dp(this@CallActivity, 12), UiStyle.dp(this@CallActivity, 12), UiStyle.dp(this@CallActivity, 12), UiStyle.dp(this@CallActivity, 12))
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = if (isVideo) "🎥 مكالمة فيديو • $callerName" else "📞 مكالمة صوتية • $callerName"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val browserBtn = TextView(this).apply {
            text = "متصفح 🌐"
            textSize = 12f
            setTextColor(Color.WHITE)
            background = UiStyle.glassCard(this@CallActivity, "#33284A5E", "#4400E5B4", 14f)
            setPadding(UiStyle.dp(this@CallActivity, 10), UiStyle.dp(this@CallActivity, 7), UiStyle.dp(this@CallActivity, 10), UiStyle.dp(this@CallActivity, 7))
            setOnClickListener {
                if (currentCallUrl.isNotEmpty()) {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentCallUrl)))
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = UiStyle.dp(this@CallActivity, 6) }
        }

        val endBtn = TextView(this).apply {
            text = "إنهاء ✖"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = UiStyle.gradientPill(this@CallActivity, "#E74C3C", "#B02A2A", 14f)
            setPadding(UiStyle.dp(this@CallActivity, 12), UiStyle.dp(this@CallActivity, 7), UiStyle.dp(this@CallActivity, 12), UiStyle.dp(this@CallActivity, 7))
            setOnClickListener { finish() }
        }

        header.addView(title)
        header.addView(browserBtn)
        header.addView(endBtn)

        webView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            setBackgroundColor(Color.parseColor("#060E14"))
        }

        root.addView(header)
        root.addView(webView)
        setContentView(root)
    }

    private fun ensurePermissionsAndLoad() {
        val needed = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (isVideo && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.CAMERA)
        }
        if (needed.isNotEmpty()) {
            requestPermissions(needed.toTypedArray(), 202)
        } else {
            loadCallRoom()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 202) loadCallRoom()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun loadCallRoom() {
        try {
            audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            audioManager?.isSpeakerphoneOn = true
        } catch (_: Exception) {
        }

        val safeRoom = callCode.replace(Regex("[^A-Za-z0-9]"), "").take(24)
        currentCallUrl = if (isVideo) {
            "https://vdo.ninja/?room=$safeRoom&autostart&cleanoutput&quality=1"
        } else {
            "https://vdo.ninja/?room=$safeRoom&autostart&cleanoutput&novideo&ad=1"
        }

        webView?.apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.userAgentString = settings.userAgentString.replace("; wv", "")
            webViewClient = WebViewClient()
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest?) {
                    runOnUiThread { request?.grant(request.resources) }
                }
            }
            loadUrl(currentCallUrl)
        }
        Toast.makeText(this, "جاري الاتصال... لو ما اشتغل الصوت اضغط (متصفح)", Toast.LENGTH_LONG).show()
    }

    override fun onDestroy() {
        try {
            audioManager?.mode = AudioManager.MODE_NORMAL
        } catch (_: Exception) {
        }
        webView?.apply {
            loadUrl("about:blank")
            stopLoading()
            destroy()
        }
        webView = null
        super.onDestroy()
    }
}

