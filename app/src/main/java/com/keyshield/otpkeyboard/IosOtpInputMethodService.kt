package com.keyshield.otpkeyboard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat

/**
 * KeyShield OTP Keyboard — Custom Android IME modeled on the iOS keyboard.
 *
 * Designed for non-PTA Wi-Fi devices receiving banking OTPs on Gmail or WhatsApp:
 * 1. Forces the keyboard to stay open on OTP/passcode screens (Soneri Bank, Easypaisa, etc.).
 * 2. When Auto-Fill Without Tap is ON, commits incoming Gmail/WhatsApp OTP digits immediately.
 * 3. Supports digit-by-digit insertion so split 4-box / 6-box OTP fields advance cleanly.
 * 4. Always keeps the manual numeric pad and QWERTY layout ready as fallback.
 */
class IosOtpInputMethodService : InputMethodService() {

    private lateinit var prefs: KeyboardPreferences
    private var rootView: View? = null
    private var suggestionBar: View? = null
    private var numericContainer: View? = null
    private var qwertyContainer: View? = null
    private var suggestionSourceText: TextView? = null
    private var suggestionCodeText: TextView? = null
    private var suggestionActionBtn: Button? = null
    private var modeLabel: TextView? = null

    private var currentEditorInfo: EditorInfo? = null
    private var activeOtp: OtpEntry? = null
    private var isNumericMode = true
    private var isShifted = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val expiryTicker = object : Runnable {
        override fun run() {
            refreshSuggestionBar()
            mainHandler.postDelayed(this, 1000L)
        }
    }

    private val otpReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == OtpRepository.ACTION_OTP_UPDATED) {
                refreshSuggestionBar()
                if (prefs.forceOpenDuringAutofetch && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    requestShowSelf(0)
                }
                val entry = OtpRepository.latestValidOtp()
                if (entry != null && prefs.autoFillWithoutTap) {
                    tryInstantAutoFill(entry)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = KeyboardPreferences(this)
        val filter = IntentFilter(OtpRepository.ACTION_OTP_UPDATED)
        ContextCompat.registerReceiver(
            this,
            otpReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        mainHandler.post(expiryTicker)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(expiryTicker)
        try {
            unregisterReceiver(otpReceiver)
        } catch (_: IllegalArgumentException) {
            // Receiver was already unregistered
        }
        super.onDestroy()
    }

    /**
     * Prevents Android from collapsing the soft keyboard while a bank app waits for SMS auto-fetch.
     */
    override fun onEvaluateInputViewShown(): Boolean {
        val superResult = super.onEvaluateInputViewShown()
        return if (prefs.forceOpenDuringAutofetch) true else superResult
    }

    override fun onEvaluateFullscreenMode(): Boolean {
        return false
    }

    override fun onCreateInputView(): View {
        val themedContext = applyKeyboardTheme(this)
        val view = layoutInflater.cloneInContext(themedContext)
            .inflate(R.layout.keyboard_view, null)
        rootView = view

        suggestionBar = view.findViewById(R.id.otp_suggestion_bar)
        suggestionSourceText = view.findViewById(R.id.otp_source_label)
        suggestionCodeText = view.findViewById(R.id.otp_code_value)
        suggestionActionBtn = view.findViewById(R.id.otp_insert_button)
        modeLabel = view.findViewById(R.id.mode_indicator_label)
        numericContainer = view.findViewById(R.id.numeric_keypad_container)
        qwertyContainer = view.findViewById(R.id.qwerty_keypad_container)

        wireNumericKeypad(view)
        wireQwertyKeypad(view)
        wireSuggestionBar(view)
        applyLayoutMode()
        refreshSuggestionBar()

        return view
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        currentEditorInfo = info
        val isOtpOrNumber = info?.let { isOtpField(it) } ?: false
        isNumericMode = prefs.autoSwitchNumericOnOtp && isOtpOrNumber
        applyLayoutMode()
        refreshSuggestionBar()

        // If a fresh Gmail or WhatsApp OTP already arrived before the field opened, auto-fill it now.
        if (prefs.autoFillWithoutTap && isOtpOrNumber) {
            OtpRepository.latestValidOtp()?.let { entry ->
                mainHandler.postDelayed({ tryInstantAutoFill(entry) }, 160L)
            }
        }
    }

    private fun isOtpField(info: EditorInfo): Boolean {
        val inputClass = info.inputType and InputType.TYPE_MASK_CLASS
        if (inputClass == InputType.TYPE_CLASS_NUMBER || inputClass == InputType.TYPE_CLASS_PHONE) {
            return true
        }
        val hint = (info.hintText ?: "").toString().lowercase()
        val label = (info.label ?: "").toString().lowercase()
        val pkgName = (info.packageName ?: "").lowercase()
        val keywords = listOf("otp", "code", "pin", "passcode", "verify", "2fa", "token", "mpin", "tpin")
        if (keywords.any { hint.contains(it) || label.contains(it) }) return true

        val targets = prefs.targetBankPackages
        return targets.any { pkgName.contains(it.lowercase()) } &&
            (inputClass == InputType.TYPE_CLASS_NUMBER || inputClass == InputType.TYPE_CLASS_TEXT)
    }

    /**
     * Zero-tap insertion: automatically commits OTP digits into the active input connection
     * when a Gmail or WhatsApp notification arrives.
     */
    private fun tryInstantAutoFill(entry: OtpEntry) {
        if (entry.used) return
        val info = currentEditorInfo ?: return
        if (!isOtpField(info)) return
        val ic = currentInputConnection ?: return

        insertCodeSmart(entry.code, ic)
        if (prefs.autoClearAfterInsert) {
            OtpRepository.markUsed(entry.id)
            refreshSuggestionBar()
        }
    }

    private fun insertCodeSmart(code: String, ic: android.view.inputmethod.InputConnection) {
        if (!prefs.digitByDigitEntry) {
            ic.commitText(code, 1)
            return
        }
        // Send digits sequentially so split 4-box / 6-box OTP widgets (Easypaisa, Soneri Bank)
        // advance focus cleanly from box 1 -> box 2 -> box 3 -> box 4...
        code.forEachIndexed { index, ch ->
            mainHandler.postDelayed({
                currentInputConnection?.commitText(ch.toString(), 1)
            }, index * 45L)
        }
    }

    private fun wireSuggestionBar(view: View) {
        val onInsert = View.OnClickListener { v ->
            val otp = activeOtp ?: return@OnClickListener
            triggerFeedback(v, isInsert = true)
            currentInputConnection?.let { insertCodeSmart(otp.code, it) }
            if (prefs.autoClearAfterInsert) {
                OtpRepository.markUsed(otp.id)
                refreshSuggestionBar()
            }
        }
        suggestionActionBtn?.setOnClickListener(onInsert)
        suggestionCodeText?.setOnClickListener(onInsert)

        view.findViewById<View>(R.id.otp_dismiss_button)?.setOnClickListener {
            activeOtp?.let { OtpRepository.dismiss(it.id) }
            refreshSuggestionBar()
        }

        view.findViewById<View>(R.id.btn_toggle_mode)?.setOnClickListener { v ->
            triggerFeedback(v)
            isNumericMode = !isNumericMode
            applyLayoutMode()
        }
    }

    private fun wireNumericKeypad(view: View) {
        val digitIds = mapOf(
            R.id.key_0 to "0", R.id.key_1 to "1", R.id.key_2 to "2",
            R.id.key_3 to "3", R.id.key_4 to "4", R.id.key_5 to "5",
            R.id.key_6 to "6", R.id.key_7 to "7", R.id.key_8 to "8",
            R.id.key_9 to "9"
        )
        digitIds.forEach { (id, digit) ->
            view.findViewById<View>(id)?.setOnClickListener { v ->
                triggerFeedback(v)
                commitCharacter(digit)
            }
        }

        view.findViewById<View>(R.id.key_backspace_num)?.setOnClickListener { v ->
            triggerFeedback(v)
            deleteBackward()
        }

        view.findViewById<View>(R.id.key_done_num)?.setOnClickListener { v ->
            triggerFeedback(v)
            sendDefaultEditorAction(true)
        }

        view.findViewById<View>(R.id.key_to_abc)?.setOnClickListener { v ->
            triggerFeedback(v)
            isNumericMode = false
            applyLayoutMode()
        }
    }

    private fun wireQwertyKeypad(view: View) {
        val container = view.findViewById<LinearLayout>(R.id.qwerty_keypad_container) ?: return
        val letterTags = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        letterTags.forEach { row ->
            row.forEach { ch ->
                val btn = container.findViewWithTag<Button>(ch.toString())
                btn?.setOnClickListener { v ->
                    triggerFeedback(v)
                    val out = if (isShifted) ch.uppercaseChar().toString() else ch.toString()
                    commitCharacter(out)
                    if (isShifted) {
                        isShifted = false
                        updateShiftLabels(container)
                    }
                }
            }
        }

        view.findViewById<View>(R.id.key_shift)?.setOnClickListener { v ->
            triggerFeedback(v)
            isShifted = !isShifted
            updateShiftLabels(container)
        }

        view.findViewById<View>(R.id.key_space)?.setOnClickListener { v ->
            triggerFeedback(v)
            commitCharacter(" ")
        }

        view.findViewById<View>(R.id.key_backspace_alpha)?.setOnClickListener { v ->
            triggerFeedback(v)
            deleteBackward()
        }

        view.findViewById<View>(R.id.key_return_alpha)?.setOnClickListener { v ->
            triggerFeedback(v)
            sendDefaultEditorAction(true)
        }

        view.findViewById<View>(R.id.key_to_123)?.setOnClickListener { v ->
            triggerFeedback(v)
            isNumericMode = true
            applyLayoutMode()
        }
    }

    private fun updateShiftLabels(container: LinearLayout) {
        val letters = "qwertyuiopasdfghjklzxcvbnm"
        letters.forEach { ch ->
            val btn = container.findViewWithTag<Button>(ch.toString())
            btn?.text = if (isShifted) ch.uppercase() else ch.toString()
        }
    }

    private fun commitCharacter(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    private fun deleteBackward() {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            ic.deleteSurroundingText(1, 0)
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        }
    }

    private fun applyLayoutMode() {
        numericContainer?.visibility = if (isNumericMode) View.VISIBLE else View.GONE
        qwertyContainer?.visibility = if (isNumericMode) View.GONE else View.VISIBLE
        modeLabel?.text = if (isNumericMode) "123" else "ABC"
    }

    private fun refreshSuggestionBar() {
        val bar = suggestionBar ?: return
        if (!prefs.showOtpSuggestionBar) {
            bar.visibility = View.GONE
            return
        }
        val entry = OtpRepository.latestValidOtp()
        activeOtp = entry
        bar.visibility = View.VISIBLE
        if (entry != null) {
            val remainingSec = ((entry.expiresAt - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
            suggestionSourceText?.text = "From ${entry.sourceLabel} · ${remainingSec}s"
            suggestionCodeText?.text = entry.code
            suggestionActionBtn?.visibility = View.VISIBLE
            suggestionActionBtn?.text = "Fill"
        } else {
            suggestionSourceText?.text = if (prefs.autoFillWithoutTap) {
                "Auto-fill ON · Gmail / WhatsApp ready"
            } else {
                "Manual entry ready · Auto-fetch stays open"
            }
            suggestionCodeText?.text = ""
            suggestionActionBtn?.visibility = View.GONE
        }
    }

    private fun triggerFeedback(view: View, isInsert: Boolean = false) {
        if (prefs.hapticFeedback) {
            view.performHapticFeedback(
                HapticFeedbackConstants.KEYBOARD_TAP,
                HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
            )
        }
        if (prefs.soundEffects) {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val fx = if (isInsert) AudioManager.FX_KEYPRESS_RETURN else AudioManager.FX_KEY_CLICK
            am?.playSoundEffect(fx, -1f)
        }
    }

    private fun applyKeyboardTheme(context: Context): Context {
        val nightMode = when (prefs.themeMode) {
            "dark" -> android.content.res.Configuration.UI_MODE_NIGHT_YES
            "light" -> android.content.res.Configuration.UI_MODE_NIGHT_NO
            else -> context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        }
        val conf = android.content.res.Configuration(context.resources.configuration)
        conf.uiMode = (conf.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
        return context.createConfigurationContext(conf)
    }
}
