package com.chadavs.chat

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class CallActivity : Activity() {

    private var webView: WebView? = null
    private var callCode: String = "CHADAVS-CALL"
    private var isVideo: Boolean = false
    private var callerName: String = "CHAD A.V.S"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SecurityVault.applyScreenSecurity(this)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL

        callCode = intent.getStringExtra("call_code") ?: "CHADAVS-CALL"
        isVideo = intent.getBooleanExtra("is_video", false)
        callerName = intent.getStringExtra("caller_name") ?: "CHAD A.V.S"

        buildUi()
        ensurePermissionsAndLoad()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0A131A"))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#0D1B24"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = if (isVideo) "🎥 مكالمة فيديو • $callerName" else "📞 مكالمة صوتية • $callerName"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val endBtn = Button(this).apply {
            text = "إنهاء ✖"
            textSize = 13f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 14f * resources.displayMetrics.density
                setColor(Color.parseColor("#D63031"))
            }
            setPadding(dp(14), dp(6), dp(14), dp(6))
            setOnClickListener { finish() }
        }

        header.addView(title)
        header.addView(endBtn)

        webView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            setBackgroundColor(Color.parseColor("#0A131A"))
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
        if (requestCode == 202) {
            loadCallRoom()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun loadCallRoom() {
        val safeRoom = callCode.replace(Regex("[^A-Za-z0-9_-]"), "")
        val url = if (isVideo) {
            "https://meet.jit.si/$safeRoom#config.prejoinPageEnabled=false"
        } else {
            "https://meet.jit.si/$safeRoom#config.prejoinPageEnabled=false&config.startWithVideoMuted=true"
        }

        webView?.apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            webViewClient = WebViewClient()
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest?) {
                    runOnUiThread {
                        request?.grant(request.resources)
                    }
                }
            }
            loadUrl(url)
        }
        Toast.makeText(this, "جاري الاتصال بالغرفة المشفّرة...", Toast.LENGTH_SHORT).show()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        webView?.apply {
            loadUrl("about:blank")
            stopLoading()
            destroy()
        }
        webView = null
        super.onDestroy()
    }
}
