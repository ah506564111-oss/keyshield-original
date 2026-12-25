package com.keyshield.otpkeyboard

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Dual-mode overlay designed for banking apps (like Soneri Bank) that refuse to open the keyboard:
 * - Compact Bubble: shows "OTP Pad" or "$source · $code". Tap to expand Mini OTP Keypad.
 * - Expanded Mini OTP Keypad: uses FLAG_NOT_FOCUSABLE so tapping digits does NOT steal window
 *   focus from the banking app underneath. Tapping "Fill Now" broadcasts ACTION_MANUAL_INJECT_OTP
 *   to OtpAccessibilityService to inject the code directly while the keyboard stays closed.
 */
class FloatingOtpBubbleService : Service() {

    private var windowManager: WindowManager? = null
    private var rootOverlay: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private val autoDismiss = Runnable { stopSelf() }

    private var currentCode: String = ""
    private var currentSource: String = "OTP Pad"
    private var isExpanded: Boolean = false
    private var typedBuffer: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val codeExtra = intent?.getStringExtra(EXTRA_CODE)
        val sourceExtra = intent?.getStringExtra(EXTRA_SOURCE)
        val ttlSec = (intent?.getIntExtra(EXTRA_TTL_SEC, 180) ?: 180).coerceIn(30, 300)
        val expandExtra = intent?.getBooleanExtra(EXTRA_EXPANDED, false) ?: false

        if (!codeExtra.isNullOrBlank()) {
            currentCode = codeExtra
            if (typedBuffer.isEmpty()) typedBuffer = codeExtra
        }
        if (!sourceExtra.isNullOrBlank()) {
            currentSource = sourceExtra
        }
        if (expandExtra) {
            isExpanded = true
        }

        renderOverlay()
        handler.removeCallbacks(autoDismiss)
        handler.postDelayed(autoDismiss, ttlSec * 1000L)
        return START_NOT_STICKY
    }

    private fun renderOverlay() {
        removeOverlay()
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val view = if (isExpanded) buildMiniKeypadView() else buildCompactBubbleView()
        val params = WindowManager.LayoutParams(
            if (isExpanded) dp(248) else WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = if (isExpanded) Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM else Gravity.END or Gravity.TOP
            x = if (isExpanded) 0 else 20
            y = if (isExpanded) dp(42) else dp(180)
        }

        rootOverlay = view
        wm.addView(view, params)
    }

    private fun buildCompactBubbleView(): View {
        val bg = GradientDrawable().apply {
            setColor(Color.parseColor("#0F172A"))
            cornerRadius = dp(24).toFloat()
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = bg
            setPadding(dp(14), dp(8), dp(10), dp(8))
        }

        val label = TextView(this).apply {
            text = if (currentCode.isNotBlank()) "$currentSource · $currentCode" else "OTP Pad"
            setTextColor(Color.WHITE)
            textSize = 13f
            setOnClickListener {
                if (currentCode.isNotBlank() && typedBuffer.isBlank()) {
                    typedBuffer = currentCode
                }
                isExpanded = true
                renderOverlay()
            }
        }

        val closeBtn = TextView(this).apply {
            text = "  ×"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 16f
            setOnClickListener { stopSelf() }
        }

        container.addView(label)
        container.addView(closeBtn)
        return container
    }

    private fun buildMiniKeypadView(): View {
        val cardBg = GradientDrawable().apply {
            setColor(Color.parseColor("#0F172A"))
            cornerRadius = dp(18).toFloat()
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            setPadding(dp(12), dp(10), dp(12), dp(12))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "KeyShield Floating Pad"
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val minBtn = TextView(this).apply {
            text = " − "
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 16f
            setPadding(dp(6), 0, dp(6), 0)
            setOnClickListener {
                isExpanded = false
                renderOverlay()
            }
        }
        val closeBtn = TextView(this).apply {
            text = " ×"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 16f
            setPadding(dp(4), 0, 0, 0)
            setOnClickListener { stopSelf() }
        }
        header.addView(title)
        header.addView(minBtn)
        header.addView(closeBtn)
        root.addView(header)

        val displayBg = GradientDrawable().apply {
            setColor(Color.parseColor("#1E293B"))
            cornerRadius = dp(10).toFloat()
        }
        val display = TextView(this).apply {
            text = typedBuffer.ifBlank { "Enter OTP" }
            setTextColor(if (typedBuffer.isNotBlank()) Color.WHITE else Color.parseColor("#64748B"))
            textSize = 18f
            gravity = Gravity.CENTER
            background = displayBg
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
                bottomMargin = dp(8)
            }
        }
        root.addView(display)

        fun refreshDisplay() {
            display.text = typedBuffer.ifBlank { "Enter OTP" }
            display.setTextColor(if (typedBuffer.isNotBlank()) Color.WHITE else Color.parseColor("#64748B"))
        }

        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("CLR", "0", "⌫")
        )
        rows.forEach { rowKeys ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            rowKeys.forEach { key ->
                val btn = Button(this).apply {
                    text = key
                    textSize = 13f
                    isAllCaps = false
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#334155"))
                        cornerRadius = dp(8).toFloat()
                    }
                    layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                        setMargins(dp(2), dp(2), dp(2), dp(2))
                    }
                    setOnClickListener {
                        when (key) {
                            "CLR" -> typedBuffer = ""
                            "⌫" -> if (typedBuffer.isNotEmpty()) typedBuffer = typedBuffer.dropLast(1)
                            else -> if (typedBuffer.length < 8) typedBuffer += key
                        }
                        refreshDisplay()
                    }
                }
                row.addView(btn)
            }
            root.addView(row)
        }

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }

        val pasteBtn = Button(this).apply {
            text = "Paste"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#475569"))
                cornerRadius = dp(8).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { rightMargin = dp(4) }
            setOnClickListener {
                val latest = OtpRepository.latestValidOtp()?.code ?: currentCode
                if (latest.isNotBlank()) {
                    typedBuffer = latest
                    refreshDisplay()
                }
            }
        }

        val fillBtn = Button(this).apply {
            text = "Fill Now"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0066CC"))
                cornerRadius = dp(8).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1.4f)
            setOnClickListener {
                val code = typedBuffer.trim()
                if (code.length < 4) {
                    Toast.makeText(this@FloatingOtpBubbleService, "Enter at least 4 digits", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                OtpFallbackHelper.copyOtpToClipboard(this@FloatingOtpBubbleService, code, true)
                val injectIntent = Intent(OtpRepository.ACTION_MANUAL_INJECT_OTP).apply {
                    setPackage(packageName)
                    putExtra(OtpRepository.EXTRA_INJECT_CODE, code)
                }
                sendBroadcast(injectIntent)
            }
        }

        actions.addView(pasteBtn)
        actions.addView(fillBtn)
        root.addView(actions)
        return root
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun removeOverlay() {
        rootOverlay?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: IllegalArgumentException) {
                // Already detached
            }
        }
        rootOverlay = null
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoDismiss)
        removeOverlay()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CODE = "extra_code"
        const val EXTRA_SOURCE = "extra_source"
        const val EXTRA_TTL_SEC = "extra_ttl_sec"
        const val EXTRA_EXPANDED = "extra_expanded"
    }
}
