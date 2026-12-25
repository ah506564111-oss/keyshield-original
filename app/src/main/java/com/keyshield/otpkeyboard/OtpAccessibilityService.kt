package com.keyshield.otpkeyboard

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.core.content.ContextCompat

/**
 * Background Auto-Filler for banking apps (Soneri Bank, Easypaisa, etc.) on non-PTA devices.
 *
 * Works EVEN WHEN THE KEYBOARD IS COMPLETELY CLOSED or blocked by the bank app:
 * 1. Auto-shows the FLAG_NOT_FOCUSABLE Floating Mini OTP Keypad on locked banking OTP screens
 *    so you can manually type a code (from a keypad phone) without stealing app focus.
 * 2. Listens for both incoming notifications (Gmail/WhatsApp/SMS) and manual injections from
 *    the Floating Mini OTP Keypad (ACTION_MANUAL_INJECT_OTP).
 * 3. Uses a 3-stage injection pipeline:
 *    - Stage 1: ACTION_SET_TEXT on split digit boxes or single EditText (no keyboard needed)
 *    - Stage 2: ACTION_PASTE via Clipboard (for Flutter/React Native/WebView OTP fields)
 *    - Stage 3: dispatchGesture tap-to-wake on the OTP box coordinate, then retry inject
 */
class OtpAccessibilityService : AccessibilityService() {

    private lateinit var prefs: KeyboardPreferences
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastAutoPadShowAt = 0L

    private val otpReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                OtpRepository.ACTION_OTP_UPDATED -> {
                    attemptAutofillCurrentWindow()
                }
                OtpRepository.ACTION_MANUAL_INJECT_OTP -> {
                    val code = intent.getStringExtra(OtpRepository.EXTRA_INJECT_CODE).orEmpty()
                    if (code.isNotBlank()) {
                        injectCodeIntoCurrentWindow(
                            code = code,
                            sourceLabel = "OTP Pad",
                            fromManualPad = true,
                            allowGestureRetry = true
                        )
                    }
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = KeyboardPreferences(this)
        val filter = IntentFilter().apply {
            addAction(OtpRepository.ACTION_OTP_UPDATED)
            addAction(OtpRepository.ACTION_MANUAL_INJECT_OTP)
        }
        ContextCompat.registerReceiver(
            this,
            otpReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        try {
            unregisterReceiver(otpReceiver)
        } catch (_: IllegalArgumentException) {
            // Receiver already unregistered
        }
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !prefs.enableAccessibilityAutofill) return
        val pkg = event.packageName?.toString().orEmpty()
        if (!isTargetAppOrOtpScreen(pkg)) return

        val root = rootInActiveWindow
        val boxes = if (root != null) collectEditableNodes(root) else emptyList()

        // If the bank app refuses to focus or open the soft keyboard, try waking it once
        if (prefs.autoOpenKeyboardOnOtpScreen && boxes.isNotEmpty() && boxes.none { it.isFocused }) {
            val first = boxes.first()
            first.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            first.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            @Suppress("DEPRECATION")
            imm?.toggleSoftInput(InputMethodManager.SHOW_FORCED, 0)
        }

        // Auto-show compact Floating OTP Pad bubble on locked bank OTP screens even before an OTP arrives
        if (prefs.autoShowFloatingPadOnLockedOtp && Settings.canDrawOverlays(this)) {
            val now = System.currentTimeMillis()
            val hasOtpHint = windowContainsOtpHint(root)
            if (hasOtpHint && (now - lastAutoPadShowAt > 12_000L)) {
                lastAutoPadShowAt = now
                val latest = OtpRepository.latestValidOtp()
                OtpFallbackHelper.showFloatingPad(
                    context = this,
                    code = latest?.code.orEmpty(),
                    source = latest?.sourceLabel ?: "OTP Pad",
                    ttlSec = prefs.otpTtlSeconds,
                    expanded = false
                )
            }
        }

        if (prefs.autoFillWithoutTap && (prefs.backgroundFillWhenKeyboardClosed || boxes.any { it.isFocused })) {
            attemptAutofillCurrentWindow()
        }
    }

    override fun onInterrupt() {
        // Nothing to release
    }

    private fun isTargetAppOrOtpScreen(packageName: String): Boolean {
        if (packageName.isBlank() || packageName == this.packageName) return false
        val targets = prefs.targetBankPackages
        return targets.any { packageName.contains(it, ignoreCase = true) } ||
            windowContainsOtpHint(rootInActiveWindow)
    }

    private fun attemptAutofillCurrentWindow() {
        if (!prefs.enableAccessibilityAutofill || !prefs.autoFillWithoutTap) return
        val otp = OtpRepository.latestValidOtp() ?: return
        val injected = injectCodeIntoCurrentWindow(
            code = otp.code,
            sourceLabel = otp.sourceLabel,
            fromManualPad = false,
            allowGestureRetry = true
        )
        if (injected && prefs.autoClearAfterInsert) {
            OtpRepository.markUsed(otp.id)
        }
    }

    private fun injectCodeIntoCurrentWindow(
        code: String,
        sourceLabel: String,
        fromManualPad: Boolean,
        allowGestureRetry: Boolean
    ): Boolean {
        val root = rootInActiveWindow
        val pkg = root?.packageName?.toString().orEmpty()
        val otpEntry = OtpEntry(
            id = "inject-${System.currentTimeMillis()}",
            code = code,
            sourceLabel = sourceLabel,
            sender = sourceLabel,
            receivedAt = System.currentTimeMillis(),
            expiresAt = System.currentTimeMillis() + (prefs.otpTtlSeconds * 1000L)
        )

        if (root == null || (!fromManualPad && !isTargetAppOrOtpScreen(pkg))) {
            if (!fromManualPad) {
                OtpFallbackHelper.triggerFallback(this, otpEntry, prefs)
            }
            return false
        }

        val editBoxes = collectEditableNodes(root)
        if (editBoxes.isEmpty()) {
            // Bank app hides EditText nodes (e.g. locked screen / custom view) — keep clipboard + floating OTP Pad ready
            OtpFallbackHelper.copyOtpToClipboard(this, code, prefs.sensitiveClipboardFlag)
            if (prefs.showFloatingOtpBubble && Settings.canDrawOverlays(this)) {
                OtpFallbackHelper.showFloatingPad(this, code, sourceLabel, prefs.otpTtlSeconds, expanded = fromManualPad)
            }
            if (fromManualPad) {
                Toast.makeText(this, "OTP $code copied — bank blocked direct fill", Toast.LENGTH_SHORT).show()
            }
            return false
        }

        // Stage 1: ACTION_SET_TEXT (works even when the keyboard is completely closed)
        var filled = trySetText(editBoxes, code)

        // Stage 2: ACTION_PASTE via Clipboard (helps Flutter / React Native / WebView boxes)
        if (!filled) {
            OtpFallbackHelper.copyOtpToClipboard(this, code, prefs.sensitiveClipboardFlag)
            filled = tryPasteText(editBoxes, code)
        }

        if (filled) {
            if (prefs.autoSubmitAfterAutofill) {
                clickVerifyButton(root)
            }
            if (fromManualPad) {
                Toast.makeText(this, "Filled $code (keyboard closed)", Toast.LENGTH_SHORT).show()
            }
            return true
        }

        // Stage 3: Tap first OTP box coordinate with dispatchGesture to wake suppressed focus, then retry once
        if (allowGestureRetry && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val rect = Rect()
            editBoxes.first().getBoundsInScreen(rect)
            if (!rect.isEmpty) {
                tapScreenPoint(rect.exactCenterX(), rect.exactCenterY()) {
                    mainHandler.postDelayed({
                        val retried = injectCodeIntoCurrentWindow(
                            code = code,
                            sourceLabel = sourceLabel,
                            fromManualPad = fromManualPad,
                            allowGestureRetry = false
                        )
                        if (!retried && !fromManualPad) {
                            OtpFallbackHelper.triggerFallback(this, otpEntry, prefs)
                        }
                    }, 180L)
                }
                return false
            }
        }

        OtpFallbackHelper.copyOtpToClipboard(this, code, prefs.sensitiveClipboardFlag)
        if (prefs.showFloatingOtpBubble && Settings.canDrawOverlays(this)) {
            OtpFallbackHelper.showFloatingPad(this, code, sourceLabel, prefs.otpTtlSeconds, expanded = false)
        }
        if (fromManualPad) {
            Toast.makeText(this, "OTP $code copied — long-press field to paste", Toast.LENGTH_SHORT).show()
        }
        return false
    }

    private fun trySetText(editBoxes: List<AccessibilityNodeInfo>, code: String): Boolean {
        if (editBoxes.size >= code.length && editBoxes.size <= 8) {
            var anySuccess = false
            code.forEachIndexed { idx, digit ->
                val node = editBoxes[idx]
                node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                val args = Bundle().apply {
                    putCharSequence(
                        AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                        digit.toString()
                    )
                }
                if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                    anySuccess = true
                }
            }
            return anySuccess
        }
        val target = editBoxes.firstOrNull { it.isFocused } ?: editBoxes.first()
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                code
            )
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun tryPasteText(editBoxes: List<AccessibilityNodeInfo>, code: String): Boolean {
        if (editBoxes.size >= code.length && editBoxes.size <= 8) {
            var anySuccess = false
            code.forEachIndexed { idx, digit ->
                OtpFallbackHelper.copyOtpToClipboard(this, digit.toString(), prefs.sensitiveClipboardFlag)
                val node = editBoxes[idx]
                node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                if (node.performAction(AccessibilityNodeInfo.ACTION_PASTE)) {
                    anySuccess = true
                }
            }
            OtpFallbackHelper.copyOtpToClipboard(this, code, prefs.sensitiveClipboardFlag)
            return anySuccess
        }
        val target = editBoxes.firstOrNull { it.isFocused } ?: editBoxes.first()
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        return target.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    private fun tapScreenPoint(x: Float, y: Float, onComplete: () -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            onComplete()
            return
        }
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                onComplete()
            }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                onComplete()
            }
        }, null)
    }

    private fun clickVerifyButton(root: AccessibilityNodeInfo) {
        val labels = listOf("verify", "continue", "submit", "next", "proceed", "confirm")
        labels.forEach { keyword ->
            val matches = root.findAccessibilityNodeInfosByText(keyword)
            val btn = matches?.firstOrNull { it.isClickable && it.isEnabled }
            if (btn != null) {
                btn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                return
            }
        }
    }

    private fun collectEditableNodes(
        node: AccessibilityNodeInfo?,
        out: MutableList<AccessibilityNodeInfo> = mutableListOf(),
        depth: Int = 0
    ): List<AccessibilityNodeInfo> {
        if (node == null || depth > 18) return out
        val className = node.className?.toString().orEmpty()
        val isLikelyInput = node.isEditable ||
            className.contains("EditText", ignoreCase = true) ||
            className.contains("TextInputEditText", ignoreCase = true)
        if (isLikelyInput && node.isVisibleToUser) {
            out.add(node)
        }
        for (i in 0 until node.childCount) {
            collectEditableNodes(node.getChild(i), out, depth + 1)
        }
        return out
    }

    private fun windowContainsOtpHint(root: AccessibilityNodeInfo?, depth: Int = 0): Boolean {
        if (root == null || depth > 14) return false
        val text = buildString {
            append(root.text ?: "")
            append(" ")
            append(root.contentDescription ?: "")
            append(" ")
            append(root.hintText ?: "")
        }.lowercase()
        val hints = listOf("otp", "one-time", "passcode", "verification code", "enter code", "easypaisa", "soneri")
        if (hints.any { text.contains(it) }) return true
        for (i in 0 until root.childCount) {
            if (windowContainsOtpHint(root.getChild(i), depth + 1)) return true
        }
        return false
    }
}
