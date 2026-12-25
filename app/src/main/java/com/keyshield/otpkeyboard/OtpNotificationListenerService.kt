package com.keyshield.otpkeyboard

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Reads incoming notifications locally on-device for OTP codes from:
 * - Gmail (com.google.android.gm)
 * - WhatsApp / WhatsApp Business (com.whatsapp, com.whatsapp.w4b)
 * - SMS / Messages (Google Messages, Samsung Messages, default MMS)
 *
 * Ideal for non-PTA Android devices receiving bank OTPs over Wi-Fi.
 * No INTERNET permission is requested in AndroidManifest.xml.
 */
class OtpNotificationListenerService : NotificationListenerService() {

    private lateinit var prefs: KeyboardPreferences

    override fun onCreate() {
        super.onCreate()
        prefs = KeyboardPreferences(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName ?: return

        if (!isSourceEnabled(pkg)) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()

        val combinedBody = listOf(title, bigText.ifBlank { text }, subText)
            .filter { it.isNotBlank() }
            .joinToString(" ")

        val code = OtpExtractor.extract(
            text = combinedBody,
            minDigits = prefs.minDigits,
            maxDigits = prefs.maxDigits,
            stripHyphens = prefs.stripHyphens,
            customKeywords = prefs.customKeywords
        ) ?: return

        val sourceLabel = when (pkg) {
            "com.google.android.gm" -> "Gmail"
            "com.whatsapp", "com.whatsapp.w4b" -> "WhatsApp"
            else -> "Messages"
        }

        OtpRepository.publish(
            context = this,
            code = code,
            sourceLabel = sourceLabel,
            sender = title.ifBlank { sourceLabel },
            ttlSeconds = prefs.otpTtlSeconds
        )

        // Immediately prepare clipboard + floating OTP bubble fallback if enabled
        // so protected apps or closed keyboards always have the OTP ready in one tap.
        OtpRepository.latestValidOtp()?.let { entry ->
            if (prefs.autoCopyClipboardFallback || prefs.showFloatingOtpBubble) {
                OtpFallbackHelper.triggerFallback(this, entry, prefs)
            }
        }
    }

    private fun isSourceEnabled(packageName: String): Boolean {
        return when (packageName) {
            "com.google.android.gm" -> prefs.enableGmail
            "com.whatsapp" -> prefs.enableWhatsApp
            "com.whatsapp.w4b" -> prefs.enableWhatsAppBusiness
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.android.mms" -> prefs.enableSms
            else -> false
        }
    }

    companion object {
        val DEFAULT_MONITORED_PACKAGES = setOf(
            "com.google.android.gm",
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.android.mms"
        )
    }
}
