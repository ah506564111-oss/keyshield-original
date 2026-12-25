package com.keyshield.otpkeyboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.provider.Settings

object OtpFallbackHelper {

    fun triggerFallback(context: Context, entry: OtpEntry, prefs: KeyboardPreferences) {
        if (prefs.autoCopyClipboardFallback) {
            copyOtpToClipboard(context, entry.code, prefs.sensitiveClipboardFlag)
        }
        if (prefs.showFloatingOtpBubble && Settings.canDrawOverlays(context)) {
            showFloatingPad(context, entry.code, entry.sourceLabel, prefs.otpTtlSeconds, expanded = false)
        }
    }

    fun showFloatingPad(
        context: Context,
        code: String,
        source: String,
        ttlSec: Int,
        expanded: Boolean
    ) {
        if (!Settings.canDrawOverlays(context)) return
        val intent = Intent(context, FloatingOtpBubbleService::class.java).apply {
            putExtra(FloatingOtpBubbleService.EXTRA_CODE, code)
            putExtra(FloatingOtpBubbleService.EXTRA_SOURCE, source)
            putExtra(FloatingOtpBubbleService.EXTRA_TTL_SEC, ttlSec)
            putExtra(FloatingOtpBubbleService.EXTRA_EXPANDED, expanded)
        }
        context.startService(intent)
    }

    fun copyOtpToClipboard(context: Context, code: String, markSensitive: Boolean) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = ClipData.newPlainText("OTP Code", code)
        if (markSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        cm.setPrimaryClip(clip)
    }
}
