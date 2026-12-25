package com.keyshield.otpkeyboard

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: KeyboardPreferences
    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = KeyboardPreferences(this)

        statusText = findViewById(R.id.setup_status_text)

        findViewById<Button>(R.id.btn_enable_ime).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }

        findViewById<Button>(R.id.btn_select_ime).setOnClickListener {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        findViewById<Button>(R.id.btn_notification_access).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        findViewById<Button>(R.id.btn_accessibility_access).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btn_overlay_permission).setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        val testOtpBtn = findViewById<Button>(R.id.btn_simulate_otp)
        val testField = findViewById<EditText>(R.id.test_otp_input)
        testOtpBtn.setOnClickListener {
            val sampleCode = (100000..999999).random().toString()
            testField.requestFocus()
            OtpRepository.publish(
                context = this,
                code = sampleCode,
                sourceLabel = "WhatsApp",
                sender = "Easypaisa / Soneri Bank Test",
                ttlSeconds = prefs.otpTtlSeconds
            )
        }

        wireSwitches()
    }

    override fun onResume() {
        super.onResume()
        updatePermissionSummary()
    }

    private fun wireSwitches() {
        findViewById<Switch>(R.id.switch_force_open).apply {
            isChecked = prefs.forceOpenDuringAutofetch
            setOnCheckedChangeListener { _, checked -> prefs.forceOpenDuringAutofetch = checked }
        }
        findViewById<Switch>(R.id.switch_instant_autofill).apply {
            isChecked = prefs.autoFillWithoutTap
            setOnCheckedChangeListener { _, checked -> prefs.autoFillWithoutTap = checked }
        }
        findViewById<Switch>(R.id.switch_gmail).apply {
            isChecked = prefs.enableGmail
            setOnCheckedChangeListener { _, checked -> prefs.enableGmail = checked }
        }
        findViewById<Switch>(R.id.switch_whatsapp).apply {
            isChecked = prefs.enableWhatsApp
            setOnCheckedChangeListener { _, checked ->
                prefs.enableWhatsApp = checked
                prefs.enableWhatsAppBusiness = checked
            }
        }
        findViewById<Switch>(R.id.switch_sms).apply {
            isChecked = prefs.enableSms
            setOnCheckedChangeListener { _, checked -> prefs.enableSms = checked }
        }
    }

    private fun updatePermissionSummary() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val imeEnabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val defaultIme = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
        val imeSelected = defaultIme.contains(packageName)
        val notifEnabled = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        val a11ySetting = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        val a11yEnabled = a11ySetting.contains(packageName)
        val overlayEnabled = Settings.canDrawOverlays(this)

        statusText.text = buildString {
            appendLine("1. Keyboard Enabled: ${if (imeEnabled) "Ready" else "Pending"}")
            appendLine("2. Default Keyboard Active: ${if (imeSelected) "Ready" else "Pending"}")
            appendLine("3. Notification Access (Gmail/WhatsApp): ${if (notifEnabled) "Granted" else "Pending"}")
            appendLine("4. Background Auto-Fill (Accessibility): ${if (a11yEnabled) "Ready" else "Recommended"}")
            append("5. Floating OTP Bubble Overlay: ${if (overlayEnabled) "Allowed" else "Optional"}")
        }
    }
}
