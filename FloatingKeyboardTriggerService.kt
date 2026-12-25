package com.keyshield.otpkeyboard

import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button

class FloatingKeyboardTriggerService : Service() {

    private var windowManager: WindowManager? = null
    private var triggerButton: Button? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val button = Button(this).apply {
            text = "OTP"
            textSize = 11f
            alpha = 0.9f
            setOnClickListener {
                if (android.provider.Settings.canDrawOverlays(this@FloatingKeyboardTriggerService)) {
                    val latest = OtpRepository.latestValidOtp()
                    OtpFallbackHelper.showFloatingPad(
                        context = this@FloatingKeyboardTriggerService,
                        code = latest?.code.orEmpty(),
                        source = latest?.sourceLabel ?: "OTP Pad",
                        ttlSec = KeyboardPreferences(this@FloatingKeyboardTriggerService).otpTtlSeconds,
                        expanded = true
                    )
                } else {
                    val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                    @Suppress("DEPRECATION")
                    imm.toggleSoftInput(InputMethodManager.SHOW_FORCED, 0)
                }
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = 12
            y = 140
        }

        triggerButton = button
        windowManager?.addView(button, params)
    }

    override fun onDestroy() {
        triggerButton?.let { windowManager?.removeView(it) }
        super.onDestroy()
    }
}
