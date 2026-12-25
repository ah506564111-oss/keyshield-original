package com.keyshield.otpkeyboard

import android.content.Context

class KeyboardPreferences(context: Context) {

    private val prefs = context.getSharedPreferences("keyshield_prefs", Context.MODE_PRIVATE)

    var themeMode: String
        get() = prefs.getString("theme_mode", "light") ?: "light"
        set(value) = prefs.edit().putString("theme_mode", value).apply()

    var forceOpenDuringAutofetch: Boolean
        get() = prefs.getBoolean("force_open", true)
        set(value) = prefs.edit().putBoolean("force_open", value).apply()

    var autoFillWithoutTap: Boolean
        get() = prefs.getBoolean("auto_fill_no_tap", true)
        set(value) = prefs.edit().putBoolean("auto_fill_no_tap", value).apply()

    var digitByDigitEntry: Boolean
        get() = prefs.getBoolean("digit_by_digit", true)
        set(value) = prefs.edit().putBoolean("digit_by_digit", value).apply()

    var enableAccessibilityAutofill: Boolean
        get() = prefs.getBoolean("a11y_autofill", true)
        set(value) = prefs.edit().putBoolean("a11y_autofill", value).apply()

    var autoOpenKeyboardOnOtpScreen: Boolean
        get() = prefs.getBoolean("auto_open_otp", true)
        set(value) = prefs.edit().putBoolean("auto_open_otp", value).apply()

    var autoSubmitAfterAutofill: Boolean
        get() = prefs.getBoolean("auto_submit", false)
        set(value) = prefs.edit().putBoolean("auto_submit", value).apply()

    var backgroundFillWhenKeyboardClosed: Boolean
        get() = prefs.getBoolean("bg_fill_closed", true)
        set(value) = prefs.edit().putBoolean("bg_fill_closed", value).apply()

    var autoCopyClipboardFallback: Boolean
        get() = prefs.getBoolean("auto_copy_clipboard", true)
        set(value) = prefs.edit().putBoolean("auto_copy_clipboard", value).apply()

    var showFloatingOtpBubble: Boolean
        get() = prefs.getBoolean("floating_otp_bubble", true)
        set(value) = prefs.edit().putBoolean("floating_otp_bubble", value).apply()

    var autoShowFloatingPadOnLockedOtp: Boolean
        get() = prefs.getBoolean("auto_floating_pad_locked", true)
        set(value) = prefs.edit().putBoolean("auto_floating_pad_locked", value).apply()

    var sensitiveClipboardFlag: Boolean
        get() = prefs.getBoolean("sensitive_clipboard", true)
        set(value) = prefs.edit().putBoolean("sensitive_clipboard", value).apply()

    var autoSwitchNumericOnOtp: Boolean
        get() = prefs.getBoolean("auto_numeric", true)
        set(value) = prefs.edit().putBoolean("auto_numeric", value).apply()

    var showOtpSuggestionBar: Boolean
        get() = prefs.getBoolean("show_otp_bar", true)
        set(value) = prefs.edit().putBoolean("show_otp_bar", value).apply()

    var autoClearAfterInsert: Boolean
        get() = prefs.getBoolean("auto_clear", true)
        set(value) = prefs.edit().putBoolean("auto_clear", value).apply()

    var enableGmail: Boolean
        get() = prefs.getBoolean("enable_gmail", true)
        set(value) = prefs.edit().putBoolean("enable_gmail", value).apply()

    var enableWhatsApp: Boolean
        get() = prefs.getBoolean("enable_whatsapp", true)
        set(value) = prefs.edit().putBoolean("enable_whatsapp", value).apply()

    var enableWhatsAppBusiness: Boolean
        get() = prefs.getBoolean("enable_whatsapp_biz", true)
        set(value) = prefs.edit().putBoolean("enable_whatsapp_biz", value).apply()

    var enableSms: Boolean
        get() = prefs.getBoolean("enable_sms", true)
        set(value) = prefs.edit().putBoolean("enable_sms", value).apply()

    var otpTtlSeconds: Int
        get() = prefs.getInt("otp_ttl_sec", 180)
        set(value) = prefs.edit().putInt("otp_ttl_sec", value).apply()

    var hapticFeedback: Boolean
        get() = prefs.getBoolean("haptic", true)
        set(value) = prefs.edit().putBoolean("haptic", value).apply()

    var soundEffects: Boolean
        get() = prefs.getBoolean("sound", true)
        set(value) = prefs.edit().putBoolean("sound", value).apply()

    var minDigits: Int
        get() = prefs.getInt("min_digits", 4)
        set(value) = prefs.edit().putInt("min_digits", value).apply()

    var maxDigits: Int
        get() = prefs.getInt("max_digits", 8)
        set(value) = prefs.edit().putInt("max_digits", value).apply()

    var stripHyphens: Boolean
        get() = prefs.getBoolean("strip_hyphens", true)
        set(value) = prefs.edit().putBoolean("strip_hyphens", value).apply()

    var customKeywords: List<String>
        get() = (prefs.getString("keywords", "otp, code, passcode, verification, pin, tpin, mpin, 2fa, security, login, soneri, easypaisa, jazzcash, bank, raast, ibft") ?: "")
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        set(value) = prefs.edit().putString("keywords", value.joinToString(",")).apply()

    var targetBankPackages: List<String>
        get() = (prefs.getString("target_banks", "pk.com.soneribank.digital, pk.com.telenor.phoenix, com.techlogix.mobilinkcustomer, com.meezanbank.mb, com.hbl.android.hblmobilebanking, com.sadapay.app, com.nayapay.app") ?: "")
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        set(value) = prefs.edit().putString("target_banks", value.joinToString(",")).apply()

    companion object {
        val DEFAULT_TARGET_BANKS = listOf("pk.com.soneribank.digital", "pk.com.telenor.phoenix", "com.techlogix.mobilinkcustomer", "com.meezanbank.mb", "com.hbl.android.hblmobilebanking", "com.sadapay.app", "com.nayapay.app")
    }
}
